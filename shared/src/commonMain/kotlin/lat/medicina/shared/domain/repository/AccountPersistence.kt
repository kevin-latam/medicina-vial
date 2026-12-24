package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount
import lat.medicina.shared.domain.service.loadAccountStore
import lat.medicina.shared.domain.service.removeSavedAccount
import lat.medicina.shared.domain.service.saveAccountSession

interface AccountPersistence {
    suspend fun load(): AccountStoreState
    suspend fun save(account: SavedAccount): AccountStoreState
    suspend fun remove(userId: String)
}

internal object PlatformAccountPersistence : AccountPersistence {
    override suspend fun load() = loadAccountStore()
    override suspend fun save(account: SavedAccount) = saveAccountSession(account)
    override suspend fun remove(userId: String) {
        removeSavedAccount(userId)
    }
}
