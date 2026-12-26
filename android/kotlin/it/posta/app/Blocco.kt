package it.posta.app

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
internal object Blocco {
    const val PAUSA = 60_000L
    /** Vale finché vive il processo: riavviata l'app, si parte chiusi. */
    @Volatile private var aperto = false
    @Volatile private var uscita = 0L
    @Volatile private var chiesto = 0L
    @Volatile private var rifiuto = -PAUSA
    private var inCorso: CancellationSignal? = null

    /** Senza un blocco schermo non c'è niente con cui verificare. Per toglierlo serve il PIN, quindi non è una scappatoia. */
    fun possibile(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure
    fun chiuso(c: Context): Boolean {
        if (!Dati.blocco(c) || !possibile(c)) return false
        if (aperto && uscita > 0 && SystemClock.elapsedRealtime() - uscita > PAUSA) aperto = false
        return !aperto
    }
    /** Una schermata dell'app è davanti e aperta: il conto dell'assenza riparte da quando la si lascia. */
    fun dentro() { if (aperto) uscita = 0 }
    fun fuori() { if (aperto) uscita = SystemClock.elapsedRealtime() }
    /** La richiesta del sistema è aperta. Se non risponde per un minuto si considera persa. */
    fun inAttesa() = inCorso != null && SystemClock.elapsedRealtime() - chiesto < PAUSA
    /** Dopo un rifiuto non si richiede subito da soli: resta il pulsante. */
    fun daSolo() = !inAttesa() && SystemClock.elapsedRealtime() - rifiuto > 2000

    /** Mai il contenuto della posta fra le app recenti. */
    fun nascondi(a: Activity) {
        val si = Dati.blocco(a)
        if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(!si)
        else if (si) a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    @Suppress("DEPRECATION")
    fun chiedi(a: Activity, titolo: String, si: () -> Unit, no: () -> Unit) {
        inCorso?.cancel()
        val s = CancellationSignal()
        inCorso = s
        chiesto = SystemClock.elapsedRealtime()
        val b = BiometricPrompt.Builder(a).setTitle(titolo).setConfirmationRequired(false)
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) else b.setDeviceCredentialAllowed(true)
        b.build().authenticate(s, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                // Una richiesta già sostituita da un'altra non conta.
                if (inCorso !== s) return
                inCorso = null; aperto = true; uscita = 0
                if (!a.isDestroyed) si()
            }
            override fun onAuthenticationError(codice: Int, m: CharSequence?) {
                if (inCorso !== s) return
                inCorso = null; rifiuto = SystemClock.elapsedRealtime()
                if (!a.isDestroyed) no()
            }
        })
    }
}
