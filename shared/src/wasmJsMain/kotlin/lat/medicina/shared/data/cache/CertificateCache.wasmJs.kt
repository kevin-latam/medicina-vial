package lat.medicina.shared.data.cache

import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.repository.CertificateCache

private const val CACHE_KEY_PREFIX = "medicina_cert_cache_"

class WasmLocalStorageCertificateCache : CertificateCache {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun getCached(userId: String): CertificateEntitlement? {
        val raw = localStorage.getItem("$CACHE_KEY_PREFIX$userId") ?: return null
        return runCatching { json.decodeFromString<CertificateEntitlement>(raw) }.getOrNull()
    }

    override suspend fun save(userId: String, entitlement: CertificateEntitlement) {
        localStorage.setItem("$CACHE_KEY_PREFIX$userId", json.encodeToString(entitlement))
    }

    override suspend fun clear(userId: String) {
        localStorage.removeItem("$CACHE_KEY_PREFIX$userId")
    }
}

actual fun createPlatformCertificateCache(): CertificateCache = WasmLocalStorageCertificateCache()
