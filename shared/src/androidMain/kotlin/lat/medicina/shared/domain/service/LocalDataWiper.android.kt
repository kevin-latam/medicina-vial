package lat.medicina.shared.domain.service

actual suspend fun clearAllPlatformLocalData(userId: String?) {
    if (userId.isNullOrBlank()) return
    loadAccountStore().accounts.find { it.userId == userId }?.email?.let(::clearEmailConfirmationVerifiers)
    removeSavedAccount(userId)
}
