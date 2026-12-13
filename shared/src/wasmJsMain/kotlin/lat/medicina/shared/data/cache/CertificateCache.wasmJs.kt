package lat.medicina.shared.data.cache

import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.security.ENCRYPTED_PAYLOAD_PREFIX
import lat.medicina.shared.data.security.decryptLocalPayload
import lat.medicina.shared.data.security.encryptLocalPayload
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.repository.CertificateCache

private const val CACHE_KEY_PREFIX = "medicina_cert_cache_"
private const val CACHE_AAD_PREFIX = "medicina:cert_cache:"

class WasmLocalStorageCertificateCache : CertificateCache {
    private val json = Json { ignoreUnknownKeys = true }
    private val memoryFallback = mutableMapOf<String, CertificateEntitlement>()

    override suspend fun getCached(userId: String): CertificateEntitlement? {
        val storageKey = keyFor(userId)
        val raw = localStorage.getItem(storageKey) ?: return memoryFallback[userId]
        val decrypted = if (raw.startsWith(ENCRYPTED_PAYLOAD_PREFIX)) {
            decryptLocalPayload(raw, aadFor(userId))
        } else {
            migrateLegacyPlaintext(userId, storageKey, raw)
        }
        return decrypted?.let { decoded ->
            runCatching { json.decodeFromString<CertificateEntitlement>(decoded) }.getOrNull()
        } ?: memoryFallback[userId]
    }

    override suspend fun save(userId: String, entitlement: CertificateEntitlement) {
        val storageKey = keyFor(userId)
        val serialized = json.encodeToString(entitlement)
        val encrypted = encryptLocalPayload(serialized, aadFor(userId))
        if (encrypted != null) {
            memoryFallback.remove(userId)
            localStorage.setItem(storageKey, encrypted)
        } else {
            localStorage.removeItem(storageKey)
            memoryFallback[userId] = entitlement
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
        val parsed = runCatching {
            json.decodeFromString<CertificateEntitlement>(rawPlaintext)
        }.getOrNull()
        localStorage.removeItem(storageKey)
        if (parsed != null) {
            save(userId, parsed)
        }
        return parsed?.let { json.encodeToString(it) }
    }

    private fun keyFor(userId: String): String = "$CACHE_KEY_PREFIX$userId"

    private fun aadFor(userId: String): String = "$CACHE_AAD_PREFIX$userId"
}

actual fun createPlatformCertificateCache(): CertificateCache = WasmLocalStorageCertificateCache()
