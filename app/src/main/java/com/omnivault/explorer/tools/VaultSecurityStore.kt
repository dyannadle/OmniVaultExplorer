package com.omnivault.explorer.tools

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VaultSecurityState(
    val hasPin: Boolean = false,
    val biometricEnabled: Boolean = false,
    val flagSecureEnabled: Boolean = false,
    val autoLockOnLeave: Boolean = true,
    val keystoreReady: Boolean = false,
    val failedAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L,
    val isUnlocked: Boolean = false
) {
    val isLockActive: Boolean get() = hasPin || biometricEnabled
    fun isLockedOut(nowMs: Long = System.currentTimeMillis()): Boolean = lockoutUntilMs > nowMs
    fun remainingLockSec(nowMs: Long = System.currentTimeMillis()): Long =
        VaultCrypto.AttemptState(failedAttempts, lockoutUntilMs).remainingLockSeconds(nowMs)
}

/**
 * Manages Phase 6 Vault lock settings:
 * - Salted PBKDF2-HMAC-SHA256 PIN hash (never stores plaintext PIN!)
 * - Biometric unlock preference
 * - FLAG_SECURE screen privacy toggle
 * - Failed-attempt rate limiting / lockout persistence
 */
class VaultSecurityStore(context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_vault_security", Context.MODE_PRIVATE)
    private val keystoreOk = AndroidKeystoreVault.isKeystoreReady()

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<VaultSecurityState> = _state.asStateFlow()

    private fun loadInitial(): VaultSecurityState {
        val rawHash = prefs.getString(KEY_PIN_HASH, null)
        val hasPin = !rawHash.isNullOrBlank()
        val bio = prefs.getBoolean(KEY_BIOMETRIC, false)
        val secure = prefs.getBoolean(KEY_FLAG_SECURE, false)
        val autoLock = prefs.getBoolean(KEY_AUTO_LOCK, true)
        val fails = prefs.getInt(KEY_FAILED, 0)
        val lockUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        return VaultSecurityState(
            hasPin = hasPin,
            biometricEnabled = bio,
            flagSecureEnabled = secure,
            autoLockOnLeave = autoLock,
            keystoreReady = keystoreOk,
            failedAttempts = fails,
            lockoutUntilMs = lockUntil,
            isUnlocked = !(hasPin || bio)
        )
    }

    private fun readStoredPinHash(): String? {
        val sealed = prefs.getString(KEY_PIN_HASH_SEALED, null)
        if (!sealed.isNullOrBlank() && keystoreOk) {
            val unsealed = AndroidKeystoreVault.unsealBytes(sealed).getOrNull()
            if (unsealed != null) return String(unsealed, Charsets.UTF_8)
        }
        return prefs.getString(KEY_PIN_HASH, null)
    }

    fun setPin(pin: String): Result<Unit> = runCatching {
        val hash = VaultCrypto.hashPin(pin)
        val edit = prefs.edit()
        if (keystoreOk) {
            val sealed = AndroidKeystoreVault.sealBytes(hash.toByteArray(Charsets.UTF_8)).getOrNull()
            if (sealed != null) {
                edit.putString(KEY_PIN_HASH_SEALED, sealed)
            }
        }
        edit.putString(KEY_PIN_HASH, hash)
            .putInt(KEY_FAILED, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
        _state.value = _state.value.copy(
            hasPin = true,
            failedAttempts = 0,
            lockoutUntilMs = 0L,
            isUnlocked = true
        )
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_HASH_SEALED)
            .putInt(KEY_FAILED, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
        val bioOn = _state.value.biometricEnabled
        _state.value = _state.value.copy(
            hasPin = false,
            failedAttempts = 0,
            lockoutUntilMs = 0L,
            isUnlocked = !bioOn
        )
    }

    /** Verifies PIN with constant-time compare and updates failed-attempt rate limit. */
    fun unlockWithPin(pin: String, nowMs: Long = System.currentTimeMillis()): Result<Unit> {
        val cur = _state.value
        val attempt = VaultCrypto.AttemptState(cur.failedAttempts, cur.lockoutUntilMs)
        if (attempt.isLockedOut(nowMs)) {
            return Result.failure(IllegalStateException("Too many attempts. Wait ${attempt.remainingLockSeconds(nowMs)}s."))
        }
        val ok = VaultCrypto.verifyPin(pin, readStoredPinHash())
        return if (ok) {
            val next = VaultCrypto.AttemptLimiter.recordSuccess()
            prefs.edit().putInt(KEY_FAILED, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
            _state.value = cur.copy(failedAttempts = next.failedAttempts, lockoutUntilMs = next.lockoutUntilMs, isUnlocked = true)
            Result.success(Unit)
        } else {
            val next = VaultCrypto.AttemptLimiter.recordFailure(attempt, nowMs)
            prefs.edit().putInt(KEY_FAILED, next.failedAttempts).putLong(KEY_LOCKOUT_UNTIL, next.lockoutUntilMs).apply()
            _state.value = cur.copy(failedAttempts = next.failedAttempts, lockoutUntilMs = next.lockoutUntilMs, isUnlocked = false)
            val msg = if (next.isLockedOut(nowMs)) {
                "Locked for ${next.remainingLockSeconds(nowMs)}s after ${next.failedAttempts} failed attempts."
            } else {
                "Incorrect PIN (${next.failedAttempts}/5 before cooldown)."
            }
            Result.failure(IllegalArgumentException(msg))
        }
    }

    fun markUnlockedByBiometric() {
        prefs.edit().putInt(KEY_FAILED, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
        _state.value = _state.value.copy(failedAttempts = 0, lockoutUntilMs = 0L, isUnlocked = true)
    }

    fun lockNow() {
        if (_state.value.isLockActive) {
            _state.value = _state.value.copy(isUnlocked = false)
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC, enabled).apply()
        val hasPin = _state.value.hasPin
        _state.value = _state.value.copy(
            biometricEnabled = enabled,
            isUnlocked = if (!enabled && !hasPin) true else _state.value.isUnlocked
        )
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
        _state.value = _state.value.copy(flagSecureEnabled = enabled)
    }

    fun setAutoLockOnLeave(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOCK, enabled).apply()
        _state.value = _state.value.copy(autoLockOnLeave = enabled)
    }

    companion object {
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_HASH_SEALED = "pin_hash_sealed"
        private const val KEY_BIOMETRIC = "biometric_enabled"
        private const val KEY_FLAG_SECURE = "flag_secure"
        private const val KEY_AUTO_LOCK = "auto_lock"
        private const val KEY_FAILED = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_ms"
    }
}
