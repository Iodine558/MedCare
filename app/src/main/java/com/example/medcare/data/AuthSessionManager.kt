package com.example.medcare.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AuthSessionManager(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun create(
        account: AuthenticatedAccount,
        accessToken: String? = null,
        isDemo: Boolean = false
    ) {
        prefs.edit()
            .putLong(KEY_ACCOUNT_ID, account.accountId)
            .putString(KEY_ROLE_CODE, account.role.code)
            .putString(KEY_ACCESS_TOKEN, accessToken.orEmpty())
            .putBoolean(KEY_IS_DEMO, isDemo)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    fun restore(): AuthenticatedAccount? {
        val accountId = prefs.getLong(KEY_ACCOUNT_ID, -1L)
        val roleCode = prefs.getString(KEY_ROLE_CODE, null) ?: return null

        if (accountId <= 0L) {
            revoke()
            return null
        }

        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: run {
            revoke()
            return null
        }

        return AuthenticatedAccount(accountId = accountId, role = role)
    }

    fun getAccessToken(): String? {
        if (restore() == null) return null
        return prefs.getString(KEY_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() }
    }

    fun isDemoSession(): Boolean = prefs.getBoolean(KEY_IS_DEMO, false)

    fun saveRememberedLogin(identifier: String, password: String, role: UserRole) {
        val payload = JSONObject()
            .put("identifier", identifier)
            .put("password", password)
            .put("role", role.code)
            .toString()
            .toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getRememberedLoginKey())
        val encrypted = cipher.iv + cipher.doFinal(payload)
        prefs.edit()
            .putString(KEY_REMEMBERED_LOGIN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun restoreRememberedLogin(): RememberedLogin? {
        val stored = prefs.getString(KEY_REMEMBERED_LOGIN, null) ?: return null
        return try {
            val encrypted = Base64.decode(stored, Base64.NO_WRAP)
            require(encrypted.size > GCM_IV_SIZE) { "Saved login data is incomplete." }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getRememberedLoginKey(),
                GCMParameterSpec(GCM_TAG_SIZE_BITS, encrypted.copyOfRange(0, GCM_IV_SIZE))
            )
            val payload = JSONObject(
                cipher.doFinal(encrypted.copyOfRange(GCM_IV_SIZE, encrypted.size))
                    .toString(StandardCharsets.UTF_8)
            )
            val identifier = payload.getString("identifier")
            val password = payload.getString("password")
            val role = UserRole.entries.firstOrNull { it.code == payload.getString("role") }
                ?: throw IllegalArgumentException("Saved login role is invalid.")
            require(identifier.isNotBlank() && password.isNotBlank()) {
                "Saved login credentials are incomplete."
            }
            RememberedLogin(identifier, password, role)
        } catch (exception: Exception) {
            Log.e(TAG, "Could not restore saved login; clearing the invalid saved data.", exception)
            clearRememberedLogin()
            null
        }
    }

    fun clearRememberedLogin() {
        prefs.edit().remove(KEY_REMEMBERED_LOGIN).apply()
    }

    fun revoke() {
        prefs.edit()
            .remove(KEY_ACCOUNT_ID)
            .remove(KEY_ROLE_CODE)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_IS_DEMO)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    fun isLocked(identifier: String, nowMillis: Long = System.currentTimeMillis()): Long? {
        val key = identifier.trim().lowercase()
        val lockedUntil = prefs.getLong(lockUntilKey(key), 0L)
        return if (lockedUntil > nowMillis) {
            lockedUntil
        } else {
            if (lockedUntil > 0L) clearFailedAttempts(identifier)
            null
        }
    }

    fun registerFailedAttempt(identifier: String, nowMillis: Long = System.currentTimeMillis()) {
        val key = identifier.trim().lowercase()
        val attempts = prefs.getInt(attemptsKey(key), 0) + 1
        val editor = prefs.edit().putInt(attemptsKey(key), attempts)
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            editor.putLong(lockUntilKey(key), nowMillis + LOCK_DURATION_MILLIS)
        }
        editor.apply()
    }

    fun clearFailedAttempts(identifier: String) {
        val key = identifier.trim().lowercase()
        prefs.edit()
            .remove(attemptsKey(key))
            .remove(lockUntilKey(key))
            .apply()
    }

    private fun attemptsKey(id: String) = "login_attempts_$id"
    private fun lockUntilKey(id: String) = "login_locked_until_$id"

    private fun getRememberedLoginKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_REMEMBERED_LOGIN_KEY, null) as? SecretKey)?.let { return it }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_REMEMBERED_LOGIN_KEY,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    companion object {
        private const val TAG = "AuthSessionManager"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "medcare_auth_session"
        private const val KEY_ACCOUNT_ID = "account_id"
        private const val KEY_ROLE_CODE = "role_code"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_IS_DEMO = "is_demo_session"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_REMEMBERED_LOGIN = "remembered_login"
        private const val KEY_REMEMBERED_LOGIN_KEY = "medcare_remembered_login_key"
        private const val GCM_IV_SIZE = 12
        private const val GCM_TAG_SIZE_BITS = 128

        private const val LOCK_DURATION_MILLIS = 5 * 60 * 1000L // Khóa 5 phút
        private const val MAX_FAILED_ATTEMPTS = 5
    }
}