package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.repository.CertificateCache
import lat.medicina.shared.domain.repository.CertificateRepository
import lat.medicina.shared.domain.repository.TriageDraftRepository
import lat.medicina.shared.domain.service.clearAllPlatformLocalData

class DeleteUserDataUseCase(
    private val repository: CertificateRepository,
    private val cache: CertificateCache,
    private val triageDraftRepository: TriageDraftRepository,
) {
    suspend fun deleteCertificate(
        userId: String,
        accessToken: String,
        certId: String,
    ): Result<Boolean> =
        repository.deleteUserCertificate(accessToken = accessToken, certId = certId)
            .onSuccess { deleted ->
                if (deleted && cache.getCached(userId)?.certId == certId) {
                    cache.clear(userId)
                }
            }

    suspend fun deleteAllData(
        userId: String?,
        accessToken: String?,
    ): Result<Unit> {
        val remoteResult = if (!accessToken.isNullOrBlank()) {
            repository.deleteAllUserData(accessToken)
        } else {
            Result.success(Unit)
        }
        return remoteResult.onSuccess {
            if (!userId.isNullOrBlank()) {
                cache.clear(userId)
                triageDraftRepository.clear(userId)
            }
            clearAllPlatformLocalData(userId)
        }
    }
}
