package lat.medicina.shared.domain.service

/**
 * Erases all locally persisted drafts, certificate caches, auth tokens, and local encryption keys
 * belonging to the user on this device.
 */
expect suspend fun clearAllPlatformLocalData(userId: String?)
