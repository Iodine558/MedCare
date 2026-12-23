package com.example.medcare.data

import android.content.Context
import android.content.SharedPreferences

class AuthSessionManager(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun create(
        account: AuthenticatedAccount,
        accessToken: String? = null,
        isDemo: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        prefs.edit()
            .putLong(KEY_ACCOUNT_ID, account.accountId)
            .putString(KEY_ROLE_CODE, account.role.code)
            .putString(KEY_ACCESS_TOKEN, accessToken.orEmpty())
            .putBoolean(KEY_IS_DEMO, isDemo)
            .putLong(KEY_EXPIRES_AT, nowMillis + SESSION_DURATION_MILLIS)
            .apply()
    }

    fun restore(nowMillis: Long = System.currentTimeMillis()): AuthenticatedAccount? {
        val accountId = prefs.getLong(KEY_ACCOUNT_ID, -1L)
        val roleCode = prefs.getString(KEY_ROLE_CODE, null) ?: return null
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)

        if (accountId <= 0L || nowMillis >= expiresAt) {
            revoke()
            return null
        }

        val role = UserRole.entries.firstOrNull { it.code == roleCode } ?: run {
            revoke()
            return null
        }

        return AuthenticatedAccount(accountId = accountId, role = role)
    }

    fun getAccessToken(nowMillis: Long = System.currentTimeMillis()): String? {
        if (restore(nowMillis) == null) return null
        return prefs.getString(KEY_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() }
    }

    /** Phiên chỉ hết hạn sau 30 phút không thao tác, không ngắt giữa lúc đang dùng. */
    fun extend(nowMillis: Long = System.currentTimeMillis()) {
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (nowMillis >= expiresAt || expiresAt - nowMillis > SESSION_DURATION_MILLIS - 30_000L) return
        prefs.edit().putLong(KEY_EXPIRES_AT, nowMillis + SESSION_DURATION_MILLIS).apply()
    }

    fun isDemoSession(): Boolean = prefs.getBoolean(KEY_IS_DEMO, false)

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

    companion object {
        private const val PREFS_NAME = "medcare_auth_session"
        private const val KEY_ACCOUNT_ID = "account_id"
        private const val KEY_ROLE_CODE = "role_code"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_IS_DEMO = "is_demo_session"
        private const val KEY_EXPIRES_AT = "expires_at"

        const val SESSION_DURATION_MILLIS = 30 * 60 * 1000L // 30 phút
        private const val LOCK_DURATION_MILLIS = 5 * 60 * 1000L // Khóa 5 phút
        private const val MAX_FAILED_ATTEMPTS = 5
    }
}