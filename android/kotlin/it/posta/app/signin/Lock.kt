package it.posta.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.*
import android.view.WindowManager

/**
 * The app's lock: fingerprint, face or phone PIN on opening and after a minute of not using it. It protects from the
 * hand of whoever has the phone already unlocked; the data is protected by the phone's encryption.
 */
internal object Lock {
    const val PAUSE = 60_000L
    /** Valid while the process lives: once the app restarts, it starts locked. */
    @Volatile private var isOpen = false
    @Volatile private var outbox = 0L
    @Volatile private var askedFor = 0L
    @Volatile private var refusal = -PAUSE
    private var inRunning: CancellationSignal? = null

    /** Without a screen lock there is nothing to verify with. Removing that takes the PIN, so it isn't a way around. */
    fun possible(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun closed(c: Context): Boolean {
        if (!Store.lock(c) || !possible(c)) return false
        if (isOpen && outbox > 0 && SystemClock.elapsedRealtime() - outbox > PAUSE) isOpen = false
        return !isOpen
    }

    /** One of the app's screens is in front and open: the count of the absence starts again from when it is left. */
    fun inner() {
        if (isOpen) outbox = 0
    }

    fun outside() {
        if (isOpen) outbox = SystemClock.elapsedRealtime()
    }

    /** The system's request is open. If it doesn't answer for a minute it is considered lost. */
    fun inWaiting() = inRunning != null && SystemClock.elapsedRealtime() - askedFor < PAUSE

    /** After a refusal it doesn't ask again by itself right away: the button stays. */
    fun byItself() = !inWaiting() && SystemClock.elapsedRealtime() - refusal > 2000

    /** Never the mail's content among the recent apps. */
    fun hideAway(a: Activity) {
        val yes = Store.lock(a)
        if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(!yes)
        else if (yes) a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Suppress("DEPRECATION")
    fun ask(a: Activity, heading: String, yes: () -> Unit, no: () -> Unit) {
        inRunning?.cancel()
        val s = CancellationSignal()
        inRunning = s
        askedFor = SystemClock.elapsedRealtime()
        val b = BiometricPrompt.Builder(a).setTitle(heading).setConfirmationRequired(false)
        if (Build.VERSION.SDK_INT >= 30)
            b.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        else b.setDeviceCredentialAllowed(true)
        b.build()
            .authenticate(
                s,
                a.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                        // A request already replaced by another one doesn't count.
                        if (inRunning !== s) return
                        inRunning = null
                        isOpen = true
                        outbox = 0
                        if (!a.isDestroyed) yes()
                    }

                    override fun onAuthenticationError(codeOf: Int, m: CharSequence?) {
                        if (inRunning !== s) return
                        inRunning = null
                        refusal = SystemClock.elapsedRealtime()
                        if (!a.isDestroyed) no()
                    }
                },
            )
    }
}
