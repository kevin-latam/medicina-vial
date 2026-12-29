package lat.medicina.shared.domain.service

import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount
import java.awt.Desktop
import java.net.URI

actual fun launchAuthRedirect(url: String): Boolean = false
actual fun openExternalUrl(url: String) {
    runCatching {
        val uri = URI(url)
        if (!Desktop.isDesktopSupported()) return
        Desktop.getDesktop().browse(uri)
    }
}
actual suspend fun createPkceChallenge(): PkceChallenge? = null
actual fun readAuthCallbackPkceCode(): PkceCallback? = null
actual fun readAuthCallbackAccessToken(): String? = null

actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) = Unit

actual fun loadEmailConfirmationVerifiers(): List<String> = emptyList()

actual fun clearEmailConfirmationVerifiers(email: String) = Unit
actual fun getBrowserOrigin(): String = ""
actual suspend fun loadAccountStore(): AccountStoreState = AccountStoreState()
actual suspend fun saveAccountSession(account: SavedAccount): AccountStoreState =
    AccountStoreState(account.userId, listOf(account))
actual suspend fun removeSavedAccount(userId: String): AccountStoreState = AccountStoreState()
actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit = {}
actual fun pushBrowserHistoryState(route: String) = Unit
actual fun replaceBrowserHistoryWithHome() = Unit
actual fun addAuthCallbackListener(
    onAccountsChanged: () -> Unit,
    onError: (AuthCallbackError) -> Unit,
    onToken: (String) -> Unit,
): () -> Unit = {}
actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit = {}
actual fun readInitialVerifyToken(): String? = null
actual fun readAuthCallbackError(): AuthCallbackError? = null
