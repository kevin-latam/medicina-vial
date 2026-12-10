package lat.medicina.shared.domain.service

import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount

expect fun launchAuthRedirect(url: String)
expect fun getBrowserOrigin(): String
expect fun readAuthCallbackAccessToken(): String?
expect fun saveAuthAccessToken(token: String)
expect fun clearAuthAccessToken()
expect fun loadAccountStore(): AccountStoreState
expect fun saveAccountSession(account: SavedAccount): AccountStoreState
expect fun switchActiveAccount(userId: String): AccountStoreState
expect fun signOutActiveAccount(): AccountStoreState
expect fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit
expect fun pushBrowserHistoryState(route: String)
expect fun addAuthCallbackListener(onToken: (String) -> Unit): () -> Unit
expect fun readInitialVerifyToken(): String?
