package it.mail.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.*
import android.view.WindowManager

/**
 * Il blocco dell'app: impronta, volto o PIN del telefono all'apertura e dopo un minuto che non la si usa.
 * Protegge dalla mano di chi ha il telefono già sbloccato; i dati li protegge la cifratura del telefono.
 */
internal object Lock {
    const val PAUSE = 60_000L
    /** Vale finché vive il processo: riavviata l'app, si parte chiusi. */
    @Volatile private var isOpen = false
    @Volatile private var outbox = 0L
    @Volatile private var askedFor = 0L
    @Volatile private var refusal = -PAUSE
    private var inRunning: CancellationSignal? = null

    /** Senza un blocco schermo non c'è niente con cui verificare. Per toglierlo serve il PIN, quindi non è una scappatoia. */
    fun possibile(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure
    fun closed(c: Context): Boolean {
        if (!Store.lock(c) || !possibile(c)) return false
        if (isOpen && outbox > 0 && SystemClock.elapsedRealtime() - outbox > PAUSE) isOpen = false
        return !isOpen
    }
    /** Una schermata dell'app è davanti e aperta: il conto dell'assenza riparte da quando la si lascia. */
    fun dentro() { if (isOpen) outbox = 0 }
    fun outside() { if (isOpen) outbox = SystemClock.elapsedRealtime() }
    /** La richiesta del sistema è aperta. Se non risponde per un minuto si considera persa. */
    fun inWaiting() = inRunning != null && SystemClock.elapsedRealtime() - askedFor < PAUSE
    /** Dopo un rifiuto non si richiede subito da soli: resta il pulsante. */
    fun byItself() = !inWaiting() && SystemClock.elapsedRealtime() - refusal > 2000

    /** Mai il contenuto della posta fra le app recenti. */
    fun hideAway(a: Activity) {
        val yes = Store.lock(a)
        if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(!yes)
        else if (yes) a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    @Suppress("DEPRECATION")
    fun ask(a: Activity, heading: String, yes: () -> Unit, no: () -> Unit) {
        inRunning?.cancel()
        val s = CancellationSignal()
        inRunning = s
        askedFor = SystemClock.elapsedRealtime()
        val b = BiometricPrompt.Builder(a).setTitle(heading).setConfirmationRequired(false)
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) else b.setDeviceCredentialAllowed(true)
        b.build().authenticate(s, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                // Una richiesta già sostituita da un'altra non conta.
                if (inRunning !== s) return
                inRunning = null; isOpen = true; outbox = 0
                if (!a.isDestroyed) yes()
            }
            override fun onAuthenticationError(codeOf: Int, m: CharSequence?) {
                if (inRunning !== s) return
                inRunning = null; refusal = SystemClock.elapsedRealtime()
                if (!a.isDestroyed) no()
            }
        })
    }
}
