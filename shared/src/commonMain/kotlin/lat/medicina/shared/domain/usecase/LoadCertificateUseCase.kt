package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.repository.CertificateCache
import lat.medicina.shared.domain.repository.CertificateRepository

data class LoadedCertificate(
    val entitlement: CertificateEntitlement?,
    val isFromOfflineCache: Boolean,
)

class LoadCertificateUseCase(
    private val repository: CertificateRepository,
    private val cache: CertificateCache,
) {
    suspend operator fun invoke(
        userId: String,
        accessToken: String?,
    ): Result<LoadedCertificate> {
        val cached = cache.getCached(userId)
        if (accessToken.isNullOrBlank()) {
            return Result.success(
                LoadedCertificate(
                    entitlement = cached,
                    isFromOfflineCache = cached != null,
                ),
            )
        }

        val remoteResult = repository.findActiveForCurrentUser(accessToken)
        return remoteResult.fold(
            onSuccess = { remote ->
                if (remote != null &&
                    (remote.status == CertificateStatus.ACTIVE_TEMP ||
                        remote.status == CertificateStatus.PHYSICAL_CLAIMED)
                ) {
                    cache.save(userId, remote)
                } else if (remote == null) {
                    cache.clear(userId)
                }
                Result.success(LoadedCertificate(entitlement = remote, isFromOfflineCache = false))
            },
            onFailure = { error ->
                if (cached != null) {
                    Result.success(LoadedCertificate(entitlement = cached, isFromOfflineCache = true))
                } else {
                    Result.failure(error)
                }
            },
        )
    }

    suspend fun loadAll(
        userId: String,
        accessToken: String?,
    ): Result<List<CertificateEntitlement>> {
        val cached = cache.getCached(userId)
        return if (accessToken.isNullOrBlank()) {
            Result.success(listOfNotNull(cached))
        } else {
            repository.findAllForCurrentUser(accessToken).fold(
                onSuccess = { list ->
                    list.firstOrNull()?.let { cache.save(userId, it) }
                    Result.success(list)
                },
                onFailure = { error ->
                    if (cached != null) Result.success(listOf(cached)) else Result.failure(error)
                },
            )
        }
    }
}
