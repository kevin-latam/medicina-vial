package lat.medicina.shared.data.cache

import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.repository.CertificateCache

class InMemoryCertificateCache : CertificateCache {
    private val store = mutableMapOf<String, CertificateEntitlement>()

    override suspend fun getCached(userId: String): CertificateEntitlement? = store[userId]

    override suspend fun save(userId: String, entitlement: CertificateEntitlement) {
        store[userId] = entitlement
    }

    override suspend fun clear(userId: String) {
        store.remove(userId)
    }
}

expect fun createPlatformCertificateCache(): CertificateCache
