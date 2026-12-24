package lat.medicina.shared.domain.service

/**
 * Removes this user's sign-in data after the repositories clear their draft and certificate.
 * Other accounts may still depend on device-wide encryption keys.
 */
expect suspend fun clearAllPlatformLocalData(userId: String?)
