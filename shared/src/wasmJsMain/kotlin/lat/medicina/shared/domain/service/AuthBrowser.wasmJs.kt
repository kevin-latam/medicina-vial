@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package lat.medicina.shared.domain.service

import kotlin.coroutines.cancellation.CancellationException
import kotlin.js.Promise
import kotlinx.browser.localStorage
import kotlinx.browser.sessionStorage
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.security.ENCRYPTED_PAYLOAD_PREFIX
import lat.medicina.shared.data.security.decryptLocalPayload
import lat.medicina.shared.data.security.encryptLocalPayload
import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount
import org.w3c.dom.StorageEvent
import org.w3c.dom.events.Event

private const val ACCOUNTS_KEY = "medicina_saved_accounts"
private const val ACCESS_TOKEN_KEY = "sb_access_token"
private const val PKCE_VERIFIER_KEY = "sb_pkce_code_verifier"
private const val EMAIL_CONFIRM_VERIFIERS_KEY = "sb_email_confirm_verifiers"
private const val QUERY_PAIR_LIMIT = 2
private const val MAX_EMAIL_CONFIRM_VERIFIERS = 5

private external fun decodeURIComponent(encodedURI: String): String

private fun decodeParam(raw: String): String =
    runCatching { decodeURIComponent(raw) }.getOrDefault(raw)

private fun jsGeneratePkcePair(): Promise<JsString> = js(
    """(async () => {
        try {
            if (!globalThis.crypto || !globalThis.crypto.getRandomValues || !globalThis.crypto.subtle || !globalThis.TextEncoder) {
                return "";
            }
            const toB64Url = (bytes) => {
                let bin = "";
                for (let i = 0; i < bytes.length; i += 1) {
                    bin += String.fromCharCode(bytes[i]);
                }
                return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
            };
            const randomBytes = new Uint8Array(32);
            globalThis.crypto.getRandomValues(randomBytes);
            const verifier = toB64Url(randomBytes);
            const digest = await globalThis.crypto.subtle.digest(
                "SHA-256",
                new TextEncoder().encode(verifier)
            );
            const challenge = toB64Url(new Uint8Array(digest));
            return verifier + "|" + challenge;
        } catch (_) {
            return "";
        }
    })()""",
)

actual fun launchAuthRedirect(url: String): Boolean {
    if (!url.startsWith("https://") && !Regex("^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?/").containsMatchIn(url)) {
        return false
    }
    return runCatching { window.location.href = url }.isSuccess
}

actual fun openExternalUrl(url: String) {
    window.open(url, "_blank", "noopener,noreferrer")
}

actual suspend fun createPkceChallenge(): PkceChallenge? {
    val raw = runCatching { jsGeneratePkcePair().await().toString() }
        .onFailure { error -> if (error is CancellationException) throw error }
        .getOrNull()
        ?.takeIf { it.contains("|") }
    val parts = raw?.split("|", limit = QUERY_PAIR_LIMIT)
    val pair = parts?.let { splitParts ->
        val verifier = splitParts.getOrNull(0).orEmpty()
        val challenge = splitParts.getOrNull(1).orEmpty()
        if (verifier.isNotBlank() && challenge.isNotBlank()) {
            sessionStorage.setItem(PKCE_VERIFIER_KEY, verifier)
            PkceChallenge(codeVerifier = verifier, codeChallenge = challenge)
        } else {
            null
        }
    }
    return pair
}

actual fun readAuthCallbackPkceCode(): PkceCallback? {
    val search = window.location.search.removePrefix("?")
    // OAuth parks its verifier in sessionStorage; email confirmations may be opened in another
    // tab, so they use the localStorage-backed store instead.
    val sessionVerifier = sessionStorage.getItem(PKCE_VERIFIER_KEY)?.takeIf { it.isNotBlank() }
    val emailVerifier = if (sessionVerifier == null) {
        loadEmailConfirmationVerifiers().firstOrNull()
    } else {
        null
    }
    val verifier = sessionVerifier ?: emailVerifier
    val entries = if (search.isNotBlank() && search.contains("code=") && verifier != null) {
        search.split("&").mapNotNull { entry ->
            val parts = entry.split("=", limit = QUERY_PAIR_LIMIT)
            if (parts.size == QUERY_PAIR_LIMIT) parts[0] to parts[1] else null
        }
    } else {
        emptyList()
    }
    val authCode = entries.firstOrNull { it.first == "code" }
        ?.second
        ?.let(::decodeParam)
        ?.takeIf { it.isNotBlank() }
    return if (authCode != null && verifier != null) {
        sessionStorage.removeItem(PKCE_VERIFIER_KEY)
        val remainingQuery = entries
            .filterNot { it.first == "code" || it.first == "state" }
            .joinToString("&") { (k, v) -> "$k=$v" }
        val cleanQuery = if (remainingQuery.isNotBlank()) "?$remainingQuery" else ""
        window.history.replaceState(null, "", "${window.location.pathname}$cleanQuery${window.location.hash}")
        PkceCallback(
            authCode = authCode,
            codeVerifier = verifier,
            isEmailConfirmation = emailVerifier != null,
        )
    } else {
        null
    }
}

actual fun readAuthCallbackAccessToken(): String? {
    val hash = window.location.hash
    if (hash.startsWith("#") && hash.contains("access_token=")) {
        val params = hash.removePrefix("#")
            .split("&")
            .mapNotNull {
                val parts = it.split("=", limit = QUERY_PAIR_LIMIT)
                if (parts.size == QUERY_PAIR_LIMIT) parts[0] to parts[1] else null
            }
            .toMap()
        val accessToken = params["access_token"]?.let(::decodeParam)
        if (!accessToken.isNullOrBlank()) {
            window.history.replaceState(null, "", window.location.pathname)
            return accessToken
        }
    }
    // Older installs kept a second plaintext copy. Never publish a callback before validation.
    return localStorage.getItem(ACCESS_TOKEN_KEY).also { clearAuthAccessToken() }
}

actual fun readAuthCallbackError(): AuthCallbackError? {
    // readAuthCallbackPkceCode already consumed any code redeemable in this browser.
    if (window.location.search.removePrefix("?").split('&').any { it.startsWith("code=") }) {
        window.history.replaceState(null, "", window.location.pathname)
        return AuthCallbackError("missing_verifier", null)
    }
    val hash = window.location.hash
    val isErrorMessage = hash.startsWith("#") && hash.contains("error")
    val params = if (isErrorMessage) {
        hash.removePrefix("#")
            .split("&")
            .mapNotNull {
                val parts = it.split("=", limit = QUERY_PAIR_LIMIT)
                if (parts.size == QUERY_PAIR_LIMIT) parts[0] to parts[1] else null
            }
            .toMap()
    } else {
        emptyMap()
    }
    val code = params["error_code"]?.let(::decodeParam) ?: params["error"]?.let(::decodeParam)
    val description = params["error_description"]?.let(::decodeParam)
    return code?.let { resolvedCode ->
        window.history.replaceState(null, "", window.location.pathname)
        AuthCallbackError(code = resolvedCode, description = description)
    }
}

actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) {
    if (email.isBlank() || codeVerifier.isBlank()) return
    val existing = readEmailConfirmVerifierMap()
    val forEmail = existing[email].orEmpty().filterNot { it == codeVerifier }
    val updated = existing + (email to (listOf(codeVerifier) + forEmail).take(MAX_EMAIL_CONFIRM_VERIFIERS))
    localStorage.setItem(EMAIL_CONFIRM_VERIFIERS_KEY, Json.encodeToString(updated))
}

actual fun loadEmailConfirmationVerifiers(): List<String> =
    readEmailConfirmVerifierMap().values.flatten()

actual fun clearEmailConfirmationVerifiers(email: String) {
    val existing = readEmailConfirmVerifierMap()
    if (!existing.containsKey(email)) return
    val updated = existing - email
    if (updated.isEmpty()) {
        localStorage.removeItem(EMAIL_CONFIRM_VERIFIERS_KEY)
    } else {
        localStorage.setItem(EMAIL_CONFIRM_VERIFIERS_KEY, Json.encodeToString(updated))
    }
}

private fun readEmailConfirmVerifierMap(): Map<String, List<String>> =
    localStorage.getItem(EMAIL_CONFIRM_VERIFIERS_KEY)
        ?.let { runCatching { Json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() }
        .orEmpty()

private fun clearAuthAccessToken() {
    localStorage.removeItem(ACCESS_TOKEN_KEY)
}

actual fun getBrowserOrigin(): String = window.location.origin

private var memoryAccounts = AccountStoreState()

private suspend fun decodeAccounts(raw: String?): AccountStoreState {
    if (raw == null) return memoryAccounts
    val decoded = if (raw.startsWith(ENCRYPTED_PAYLOAD_PREFIX)) decryptLocalPayload(raw, ACCOUNTS_KEY) else raw
    return decoded?.let { runCatching { Json.decodeFromString<AccountStoreState>(it) }.getOrNull() }
        ?: AccountStoreState()
}

actual suspend fun loadAccountStore(): AccountStoreState = updateAccounts { it }

actual suspend fun saveAccountSession(account: SavedAccount): AccountStoreState = updateAccounts { current ->
    AccountStoreState(account.userId, current.accounts.filterNot { it.userId == account.userId } + account)
}

actual suspend fun removeSavedAccount(userId: String): AccountStoreState =
    updateAccounts { it.withoutUser(userId) }

// WebCrypto suspends. Re-read if another tab changed the store before this write could commit.
private suspend fun updateAccounts(change: (AccountStoreState) -> AccountStoreState): AccountStoreState {
    do {
        val raw = localStorage.getItem(ACCOUNTS_KEY)
        val current = decodeAccounts(raw)
        val next = change(current)
        val write = next != current || raw?.startsWith("{") == true
        val payload = if (write && next.accounts.isNotEmpty()) {
            encryptLocalPayload(Json.encodeToString(next), ACCOUNTS_KEY)
        } else null
        if (localStorage.getItem(ACCOUNTS_KEY) != raw) continue
        if (write) {
            memoryAccounts = if (payload == null) next else AccountStoreState()
            if (payload == null) localStorage.removeItem(ACCOUNTS_KEY)
            else localStorage.setItem(ACCOUNTS_KEY, payload)
            clearAuthAccessToken()
        }
        return next
    } while (true)
}

actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit {
    val listener: (org.w3c.dom.events.Event) -> Unit = { onPopState() }
    window.addEventListener("popstate", listener)
    return { window.removeEventListener("popstate", listener) }
}

actual fun pushBrowserHistoryState(route: String) {
    window.history.pushState(null, "", "#$route")
}

actual fun replaceBrowserHistoryWithHome() {
    window.history.replaceState(null, "", "/")
}

actual fun addAuthCallbackListener(
    onAccountsChanged: () -> Unit,
    onError: (AuthCallbackError) -> Unit,
    onToken: (String) -> Unit,
): () -> Unit {
    val listener: (Event) -> Unit = { event ->
        if (event is StorageEvent && event.storageArea == localStorage) {
            if (event.key == ACCOUNTS_KEY || event.key == null) onAccountsChanged()
        }
    }
    window.addEventListener("storage", listener)
    return { window.removeEventListener("storage", listener) }
}

actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit = {}

actual fun readInitialVerifyToken(): String? {
    val hash = window.location.hash.removePrefix("#")
    val query = when {
        hash.startsWith("verify?") -> hash.substringAfter("verify?")
        window.location.pathname.endsWith("/verify") -> window.location.search.removePrefix("?")
        else -> ""
    }
    return query.split("&")
        .mapNotNull { entry ->
            val parts = entry.split("=", limit = QUERY_PAIR_LIMIT)
            if (parts.size == QUERY_PAIR_LIMIT) parts[0] to parts[1] else null
        }
        .toMap()["t"]?.let(::decodeParam)
        ?.takeIf { it.isNotBlank() }
}
