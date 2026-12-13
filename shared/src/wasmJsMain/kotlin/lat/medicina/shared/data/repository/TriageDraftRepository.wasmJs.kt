package lat.medicina.shared.data.repository

import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.repository.TriageDraftRepository

private const val DRAFT_KEY_PREFIX = "medicina_triage_draft_"

/**
 * Keeps the in-progress questionnaire in the browser's local storage.
 *
 * Local storage survives a reload and a tab close, which is what makes the questionnaire resumable
 * on the web build. A payload that cannot be decoded is treated as absent rather than fatal: the
 * holder loses the draft but keeps a working app.
 */
class WasmLocalStorageTriageDraftRepository : TriageDraftRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun load(userId: String): TriageDraft? {
        val raw = localStorage.getItem(keyFor(userId)) ?: return null
        return runCatching { json.decodeFromString<TriageDraft>(raw) }.getOrNull()
    }

    override suspend fun save(userId: String, draft: TriageDraft) {
        localStorage.setItem(keyFor(userId), json.encodeToString(draft))
    }

    override suspend fun clear(userId: String) {
        localStorage.removeItem(keyFor(userId))
    }

    private fun keyFor(userId: String): String = "$DRAFT_KEY_PREFIX$userId"
}

actual fun createPlatformTriageDraftRepository(): TriageDraftRepository =
    WasmLocalStorageTriageDraftRepository()
