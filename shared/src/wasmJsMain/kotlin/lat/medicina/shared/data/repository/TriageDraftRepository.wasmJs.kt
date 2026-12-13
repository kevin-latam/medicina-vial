package lat.medicina.shared.data.repository

import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.security.ENCRYPTED_PAYLOAD_PREFIX
import lat.medicina.shared.data.security.decryptLocalPayload
import lat.medicina.shared.data.security.encryptLocalPayload
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.repository.TriageDraftRepository

private const val DRAFT_KEY_PREFIX = "medicina_triage_draft_"
private const val DRAFT_AAD_PREFIX = "medicina:triage_draft:"

/**
 * Keeps the in-progress questionnaire encrypted in the browser's local storage via WebCrypto
 * AES-256-GCM (with a non-extractable key stored in IndexedDB and per-user AAD).
 *
 * Legacy plaintext JSON payloads are migrated to ciphertext on read (or removed if invalid), and if
 * WebCrypto is unavailable in the browser context, drafts stay in memory only and never touch
 * localStorage in plaintext.
 */
class WasmLocalStorageTriageDraftRepository : TriageDraftRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val memoryFallback = mutableMapOf<String, TriageDraft>()

    override suspend fun load(userId: String): TriageDraft? {
        val storageKey = keyFor(userId)
        val raw = localStorage.getItem(storageKey) ?: return memoryFallback[userId]
        val decrypted = if (raw.startsWith(ENCRYPTED_PAYLOAD_PREFIX)) {
            decryptLocalPayload(raw, aadFor(userId))
        } else {
            migrateLegacyPlaintext(userId, storageKey, raw)
        }
        return decrypted?.let { decoded ->
            runCatching { json.decodeFromString<TriageDraft>(decoded) }.getOrNull()
        } ?: memoryFallback[userId]
    }

    override suspend fun save(userId: String, draft: TriageDraft) {
        val storageKey = keyFor(userId)
        val serialized = json.encodeToString(draft)
        val encrypted = encryptLocalPayload(serialized, aadFor(userId))
        if (encrypted != null) {
            memoryFallback.remove(userId)
            localStorage.setItem(storageKey, encrypted)
        } else {
            localStorage.removeItem(storageKey)
            memoryFallback[userId] = draft
        }
    }

    override suspend fun clear(userId: String) {
        memoryFallback.remove(userId)
        localStorage.removeItem(keyFor(userId))
    }

    private suspend fun migrateLegacyPlaintext(
        userId: String,
        storageKey: String,
        rawPlaintext: String,
    ): String? {
        val parsed = runCatching { json.decodeFromString<TriageDraft>(rawPlaintext) }.getOrNull()
        localStorage.removeItem(storageKey)
        if (parsed != null) {
            save(userId, parsed)
        }
        return parsed?.let { json.encodeToString(it) }
    }

    private fun keyFor(userId: String): String = "$DRAFT_KEY_PREFIX$userId"

    private fun aadFor(userId: String): String = "$DRAFT_AAD_PREFIX$userId"
}

actual fun createPlatformTriageDraftRepository(): TriageDraftRepository =
    WasmLocalStorageTriageDraftRepository()
