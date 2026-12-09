package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.CertificateEntitlement

interface CertificateCache {
    suspend fun getCached(userId: String): CertificateEntitlement?
    suspend fun save(userId: String, entitlement: CertificateEntitlement)
    suspend fun clear(userId: String)
}
