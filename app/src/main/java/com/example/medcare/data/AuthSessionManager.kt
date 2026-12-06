package com.example.medcare.data

import android.content.Context
import java.security.MessageDigest

class AuthSessionManager(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun create(account: AuthenticatedAccount, nowMillis: Long = System.currentTimeMillis()) {
        preferences.edit()
            .putLong(KEY_ACCOUNT_ID, account.accountId)
            .putString(KEY_ROLE, account.role.code)
            .putLong(KEY_EXPIRES_AT, nowMillis + SESSION_DURATION_MILLIS)
            .apply()
    }

    fun restore(nowMillis: Long = System.currentTimeMillis()): AuthenticatedAccount? {
        val accountId = preferences.getLong(KEY_ACCOUNT_ID, -1L)
        val roleCode = preferences.getString(KEY_ROLE, null)
        val expiresAt = preferences.getLong(KEY_EXPIRES_AT, 0L)
        if (accountId < 0L || expiresAt <= nowMillis) {
            revoke()
            return null
        }
        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: return null
        return AuthenticatedAccount(accountId, role)
    }

    fun revoke() {
        preferences.edit()
            .remove(KEY_ACCOUNT_ID)
            .remove(KEY_ROLE)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    fun isLocked(identifier: String, nowMillis: Long = System.currentTimeMillis()): Long? {
        val key = hashIdentifier(identifier)
        val lockUntil = preferences.getLong("${KEY_LOCK_PREFIX}$key", 0L)
        return if (lockUntil > nowMillis) lockUntil else null
    }

    fun registerFailedAttempt(identifier: String, nowMillis: Long = System.currentTimeMillis()) {
        val key = hashIdentifier(identifier)
        val attemptsKey = "${KEY_ATTEMPTS_PREFIX}$key"
        val attempts = preferences.getInt(attemptsKey, 0) + 1
        preferences.edit().apply {
            putInt(attemptsKey, attempts)
            if (attempts >= MAX_FAILED_ATTEMPTS) {
                putLong("${KEY_LOCK_PREFIX}$key", nowMillis + LOCK_DURATION_MILLIS)
                remove(attemptsKey)
            }
        }.apply()
    }

    fun clearFailedAttempts(identifier: String) {
        val key = hashIdentifier(identifier)
        preferences.edit()
            .remove("${KEY_ATTEMPTS_PREFIX}$key")
            .remove("${KEY_LOCK_PREFIX}$key")
            .apply()
    }

    private fun hashIdentifier(identifier: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(identifier.trim().lowercase().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val SESSION_DURATION_MILLIS = 30 * 60 * 1000L
        const val LOCK_DURATION_MILLIS = 15 * 60 * 1000L
        const val MAX_FAILED_ATTEMPTS = 5

        private const val PREFERENCES_NAME = "medcare_auth"
        private const val KEY_ACCOUNT_ID = "account_id"
        private const val KEY_ROLE = "role"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_ATTEMPTS_PREFIX = "failed_attempts:"
        private const val KEY_LOCK_PREFIX = "locked_until:"
    }
}
