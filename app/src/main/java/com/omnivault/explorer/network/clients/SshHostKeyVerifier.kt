package com.omnivault.explorer.network.clients

import android.content.Context
import java.security.MessageDigest
import java.util.Base64

enum class PinDecision {
    TRUST_FIRST_USE,
    MATCHED,
    CHANGED_REJECTED
}

/**
 * Pure-Kotlin TOFU (Trust-On-First-Use) SSH host-key pinning helper (zero Android deps).
 */
object SshPinLogic {
    fun sha256Fingerprint(rawHostKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawHostKey)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    fun evaluate(knownFingerprint: String?, presentedFingerprint: String): PinDecision {
        return when {
            knownFingerprint.isNullOrBlank() -> PinDecision.TRUST_FIRST_USE
            knownFingerprint == presentedFingerprint -> PinDecision.MATCHED
            else -> PinDecision.CHANGED_REJECTED
        }
    }

    fun hostPortKey(host: String, port: Int): String = "${host.trim().lowercase()}:$port"
}

/**
 * Android SharedPreferences store persisting TOFU-pinned SSH SHA-256 host-key fingerprints.
 */
class SshHostKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("omnivault_ssh_pins", Context.MODE_PRIVATE)

    fun getPinnedFingerprint(host: String, port: Int): String? =
        prefs.getString(SshPinLogic.hostPortKey(host, port), null)

    fun pinFingerprint(host: String, port: Int, fingerprint: String) {
        prefs.edit().putString(SshPinLogic.hostPortKey(host, port), fingerprint).apply()
    }

    fun resetPin(host: String, port: Int) {
        prefs.edit().remove(SshPinLogic.hostPortKey(host, port)).apply()
    }

    fun hasPin(host: String, port: Int): Boolean = !getPinnedFingerprint(host, port).isNullOrBlank()

    fun checkAndPin(host: String, port: Int, rawKey: ByteArray): Pair<PinDecision, String> {
        val fp = SshPinLogic.sha256Fingerprint(rawKey)
        val existing = getPinnedFingerprint(host, port)
        val decision = SshPinLogic.evaluate(existing, fp)
        if (decision == PinDecision.TRUST_FIRST_USE) {
            pinFingerprint(host, port, fp)
        }
        return decision to fp
    }
}
