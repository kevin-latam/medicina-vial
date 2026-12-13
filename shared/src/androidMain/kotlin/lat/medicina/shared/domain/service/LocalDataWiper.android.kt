package lat.medicina.shared.domain.service

import lat.medicina.shared.data.cache.createPlatformCertificateCache
import lat.medicina.shared.data.repository.createPlatformTriageDraftRepository

actual suspend fun clearAllPlatformLocalData(userId: String?) {
    AndroidAuthBrowserBridge.prefsOrNull()?.edit()?.clear()?.apply()
    if (!userId.isNullOrBlank()) {
        createPlatformTriageDraftRepository().clear(userId)
        createPlatformCertificateCache().clear(userId)
    }
}
