package lat.medicina.shared.domain.service

import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount

data class PkceChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
)

data class PkceCallback(
    val authCode: String,
    val codeVerifier: String,
)

expect fun launchAuthRedirect(url: String)

expect fun openExternalUrl(url: String)
expect fun getBrowserOrigin(): String
expect suspend fun createPkceChallenge(): PkceChallenge?
expect fun readAuthCallbackPkceCode(): PkceCallback?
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
expect fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit
expect fun readInitialVerifyToken(): String?
