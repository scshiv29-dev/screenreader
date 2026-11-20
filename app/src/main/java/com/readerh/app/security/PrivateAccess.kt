package com.readerh.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class PrivateAccess(private val context: Context, namespace: String = "private_access", private val keyPrefix: String = "reader") {
    private val preferences = context.getSharedPreferences(namespace, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(false)
    val unlocked = state.asStateFlow()
    val configured get() = preferences.contains("pinCipher")
    val biometricEnabled get() = preferences.contains("bioCipher")
    val biometricAvailable get() = BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    private val random = SecureRandom()
    private val authenticationMonitor = Any()
    private var authenticationGeneration = 0L

    fun lock() { synchronized(authenticationMonitor) { authenticationGeneration++; state.value = false } }
    fun isUnlocked() = state.value

    private fun beginAuthentication(): Long = synchronized(authenticationMonitor) { ++authenticationGeneration }
    private fun grantUnlock(generation: Long): Boolean = synchronized(authenticationMonitor) {
        if (generation != authenticationGeneration) false else { state.value = true; true }
    }
    private fun isCurrent(generation: Long): Boolean = synchronized(authenticationMonitor) { generation == authenticationGeneration }

    suspend fun setPin(pin: String) {
        val generation = beginAuthentication()
        withContext(Dispatchers.IO) {
            require(pin.length in 4..8 && pin.all(Char::isDigit)) { "Use a PIN of 4 to 8 digits." }
            val salt = ByteArray(24).also(random::nextBytes)
            val verifier = derive(pin, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key("$keyPrefix.pin", false)) }
            check(preferences.edit().putString("salt", encode(salt)).putString("pinCipher", encode(cipher.doFinal(verifier)))
                .putString("pinIv", encode(cipher.iv)).putInt("failures", 0).putLong("blockedUntil", 0).commit())
            check(grantUnlock(generation)) { "Unlock was interrupted. Please try again." }
        }
    }

    suspend fun verify(pin: String): String? {
        val generation = beginAuthentication()
        return withContext(Dispatchers.IO) {
            val remaining = preferences.getLong("blockedUntil", 0) - System.currentTimeMillis()
            if (remaining > 0) return@withContext "Try again in ${(remaining / 1000) + 1} seconds."
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(Cipher.DECRYPT_MODE, key("$keyPrefix.pin", false), GCMParameterSpec(128, decode(preferences.getString("pinIv", "")!!)))
                }
                val expected = cipher.doFinal(decode(preferences.getString("pinCipher", "")!!))
                val actual = derive(pin, decode(preferences.getString("salt", "")!!))
                if (MessageDigest.isEqual(expected, actual)) {
                    preferences.edit().putInt("failures", 0).putLong("blockedUntil", 0).apply()
                    if (grantUnlock(generation)) null else "Unlock was interrupted. Please try again."
                } else {
                    val failures = preferences.getInt("failures", 0) + 1
                    preferences.edit().putInt("failures", failures)
                        .putLong("blockedUntil", if (failures >= 5) System.currentTimeMillis() + (30_000L * (failures - 4)).coerceAtMost(300_000L) else 0).apply()
                    "That PIN is incorrect."
                }
            } catch (_: Exception) { "The PIN could not be verified on this device." }
        }
    }

    fun disableBiometrics() { preferences.edit().remove("bioCipher").remove("bioIv").apply() }

    fun authenticateBiometric(activity: FragmentActivity, enroll: Boolean = false, result: (String?) -> Unit) {
        if (!biometricAvailable || (!enroll && !biometricEnabled)) { result("Set up fingerprint or face unlock in Android settings first."); return }
        if (enroll && !isUnlocked()) { result("Unlock your private library first."); return }
        val generation = beginAuthentication()
        try {
            if (enroll) {
                val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (store.containsAlias("$keyPrefix.biometric")) store.deleteEntry("$keyPrefix.biometric")
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                if (enroll) init(Cipher.ENCRYPT_MODE, key("$keyPrefix.biometric", true))
                else init(Cipher.DECRYPT_MODE, key("$keyPrefix.biometric", true), GCMParameterSpec(128, decode(preferences.getString("bioIv", "")!!)))
            }
            val marker = "reader-private-unlock-v1".toByteArray()
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(authentication: BiometricPrompt.AuthenticationResult) {
                    try {
                        if (!isCurrent(generation)) { result("Unlock was interrupted. Please try again."); return }
                        val verifiedCipher = authentication.cryptoObject?.cipher ?: error("Missing authentication cipher")
                        if (enroll) {
                            preferences.edit().putString("bioCipher", encode(verifiedCipher.doFinal(marker))).putString("bioIv", encode(verifiedCipher.iv)).apply()
                        } else {
                            val plaintext = verifiedCipher.doFinal(decode(preferences.getString("bioCipher", "")!!))
                            check(MessageDigest.isEqual(plaintext, marker))
                            check(grantUnlock(generation))
                        }
                        result(null)
                    } catch (_: Exception) { result("Biometric access needs to be set up again. Use your PIN.") }
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode !in setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED)) result(errString.toString())
                    else result(null)
                }
            })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(if (enroll) "Enable biometric unlock" else "Unlock private library")
                .setSubtitle("Authenticate on this device").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText(if (enroll) "Cancel" else "Use PIN").build(), BiometricPrompt.CryptoObject(cipher))
        } catch (_: Exception) {
            disableBiometrics()
            result("Biometric access needs to be set up again. Use your PIN.")
        }
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val specification = PBEKeySpec(pin.toCharArray(), salt, 210_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(specification).encoded } finally { specification.clearPassword() }
    }

    private fun key(alias: String, biometric: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val specification = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        if (biometric) specification.setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG).setInvalidatedByBiometricEnrollment(true)
        generator.init(specification.build())
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)
}
