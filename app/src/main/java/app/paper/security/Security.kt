package app.paper.security

import android.content.Context
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN is stored only as a salted PBKDF2 hash. Note: locking gates access and hides content in lists/widgets;
 * the note data itself is not encrypted on disk.
 */
object SecurityStore {
    private fun p(c: Context) = c.getSharedPreferences("security", Context.MODE_PRIVATE)
    private var failures = 0
    private var lockedUntil = 0L
    var lastUnlock = 0L

    fun hasPin(c: Context) = p(c).contains("hash")
    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 60_000, 256)).encoded

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP)).apply()
    }
    fun clear(c: Context) { p(c).edit().clear().apply() }

    /** Returns 0 if correct, otherwise seconds to wait (>0 when throttled) or -1 for a plain wrong PIN. */
    fun verify(c: Context, pin: String): Int {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) return ((lockedUntil - now) / 1000).toInt() + 1
        val salt = Base64.decode(p(c).getString("salt", "") ?: "", Base64.NO_WRAP)
        val ok = Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP) == p(c).getString("hash", null)
        if (ok) { failures = 0; lastUnlock = now; return 0 }
        failures++
        if (failures >= 5) { lockedUntil = now + 30_000; failures = 0 }
        return -1
    }

    var biometric: (Context) -> Boolean = { c -> p(c).getBoolean("bio", false) }
    fun setBiometric(c: Context, v: Boolean) { p(c).edit().putBoolean("bio", v).apply() }
    fun biometricAvailable(c: Context) = BiometricManager.from(c).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    fun recentlyUnlocked() = System.currentTimeMillis() - lastUnlock < 60_000
}

fun promptBiometric(activity: FragmentActivity, onOk: () -> Unit) {
    val bp = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { SecurityStore.lastUnlock = System.currentTimeMillis(); onOk() }
    })
    bp.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Разблокировать Paper").setNegativeButtonText("Отмена")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build())
}

/** Runs the given action after the user unlocks (PIN or fingerprint). Provided by the navigation. */
val LocalRequireUnlock = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }
