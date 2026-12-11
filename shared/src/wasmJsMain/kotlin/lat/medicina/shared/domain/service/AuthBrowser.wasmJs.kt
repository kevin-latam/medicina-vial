package lat.medicina.shared.domain.service

import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount

private const val ACCOUNTS_KEY = "medicina_saved_accounts"

private external fun decodeURIComponent(encodedURI: String): String

private fun decodeParam(raw: String): String =
    runCatching { decodeURIComponent(raw) }.getOrDefault(raw)

actual fun launchAuthRedirect(url: String) {
    window.location.href = url
}

actual fun readAuthCallbackAccessToken(): String? {
    val hash = window.location.hash
    if (hash.startsWith("#") && hash.contains("access_token=")) {
        val params = hash.removePrefix("#")
            .split("&")
            .mapNotNull {
                val parts = it.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()

        val accessToken = params["access_token"]?.let(::decodeParam)
        if (!accessToken.isNullOrBlank()) {
            saveAuthAccessToken(accessToken)
            window.history.replaceState(null, "", window.location.pathname)
            return accessToken
        }
    }

    return localStorage.getItem("sb_access_token")
}

actual fun saveAuthAccessToken(token: String) {
    localStorage.setItem("sb_access_token", token)
}

actual fun clearAuthAccessToken() {
    localStorage.removeItem("sb_access_token")
}

actual fun getBrowserOrigin(): String = window.location.origin

actual fun loadAccountStore(): AccountStoreState {
    val raw = localStorage.getItem(ACCOUNTS_KEY) ?: return AccountStoreState()
    return runCatching { Json.decodeFromString<AccountStoreState>(raw) }.getOrDefault(AccountStoreState())
}

actual fun saveAccountSession(account: SavedAccount): AccountStoreState {
    val current = loadAccountStore()
    val updatedList = current.accounts.filterNot { it.userId == account.userId } + account
    val nextState = AccountStoreState(activeUserId = account.userId, accounts = updatedList)
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    localStorage.setItem("sb_access_token", account.accessToken)
    return nextState
}

actual fun switchActiveAccount(userId: String): AccountStoreState {
    val current = loadAccountStore()
    val account = current.accounts.find { it.userId == userId }
    val nextState = current.copy(activeUserId = account?.userId)
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    account?.let { localStorage.setItem("sb_access_token", it.accessToken) }
    return nextState
}

actual fun signOutActiveAccount(): AccountStoreState {
    val current = loadAccountStore()
    val remaining = current.accounts.filterNot { it.userId == current.activeUserId }
    val nextState = AccountStoreState(
        activeUserId = null,
        accounts = remaining
    )
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    localStorage.removeItem("sb_access_token")
    return nextState
}

actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit {
    val listener: (org.w3c.dom.events.Event) -> Unit = { onPopState() }
    window.addEventListener("popstate", listener)
    return { window.removeEventListener("popstate", listener) }
}

actual fun pushBrowserHistoryState(route: String) {
    window.history.pushState(null, "", "#$route")
}

actual fun addAuthCallbackListener(onToken: (String) -> Unit): () -> Unit = {}

actual fun readInitialVerifyToken(): String? {
    val hash = window.location.hash.removePrefix("#")
    val query = when {
        hash.startsWith("verify?") -> hash.substringAfter("verify?")
        window.location.pathname.endsWith("/verify") -> window.location.search.removePrefix("?")
        else -> ""
    }
    return query.split("&")
        .mapNotNull { entry ->
            val parts = entry.split("=", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }
        .toMap()["t"]?.let(::decodeParam)
        ?.takeIf { it.isNotBlank() }
}
