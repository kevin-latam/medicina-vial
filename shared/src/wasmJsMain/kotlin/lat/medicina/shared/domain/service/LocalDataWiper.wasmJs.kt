package lat.medicina.shared.domain.service

import kotlinx.browser.localStorage
import kotlinx.browser.sessionStorage
import lat.medicina.shared.data.security.wipeLocalCryptoKeys

private val SENSITIVE_PREFIXES = listOf(
    "medicina_triage_draft_",
    "medicina_cert_cache_",
)

private val SENSITIVE_EXACT_KEYS = setOf(
    "medicina_saved_accounts",
    "sb_access_token",
)

actual suspend fun clearAllPlatformLocalData(userId: String?) {
    val keysToRemove = mutableListOf<String>()
    for (index in 0 until localStorage.length) {
        val key = localStorage.key(index) ?: continue
        val matchesPrefix = SENSITIVE_PREFIXES.any { prefix -> key.startsWith(prefix) }
        val matchesUser = !userId.isNullOrBlank() && key.endsWith(userId)
        if (matchesPrefix || matchesUser || key in SENSITIVE_EXACT_KEYS) {
            keysToRemove.add(key)
        }
    }
    keysToRemove.forEach { key -> localStorage.removeItem(key) }
    sessionStorage.removeItem("sb_pkce_code_verifier")
    wipeLocalCryptoKeys()
}
