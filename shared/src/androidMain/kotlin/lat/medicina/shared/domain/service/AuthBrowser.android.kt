package lat.medicina.shared.domain.service

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount

private const val AUTH_PREFS_NAME = "medicina_auth_prefs"
private const val KEY_ACCESS_TOKEN = "sb_access_token"
private const val KEY_PKCE_VERIFIER = "sb_pkce_code_verifier"
private const val KEY_EMAIL_CONFIRM_VERIFIERS = "sb_email_confirm_verifiers"
private const val MAX_EMAIL_CONFIRM_VERIFIERS = 5
private const val KEY_ACCOUNTS = "medicina_saved_accounts"
private const val ANDROID_REDIRECT_ORIGIN = "lat.medicina://auth/callback"
private const val KEY_VALUE_PAIR_LIMIT = 2
private const val PKCE_VERIFIER_BYTES = 32

object AndroidAuthBrowserBridge {
    private var appContext: Context? = null
    private var pendingCallbackToken: String? = null
    private var pendingPkceCallback: PkceCallback? = null
    private val callbackListeners = mutableListOf<(String) -> Unit>()
    private val pkceListeners = mutableListOf<(PkceCallback) -> Unit>()

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun handleCallbackUri(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        val fragment = uriString.substringAfter("#", missingDelimiterValue = "")
        val query = uriString.substringAfter("?", missingDelimiterValue = "").substringBefore("#")
        val queryParams = parseQueryParams(query)
        val params = parseQueryParams(fragment.ifBlank { query })

        val authCode = (queryParams["code"] ?: params["code"])?.let(Uri::decode)?.takeIf { it.isNotBlank() }
        // OAuth keeps its verifier in a single slot; email confirmations may be opened from
        // another app instance, so they use the per-address store instead.
        val sessionVerifier = prefsOrNull()?.getString(KEY_PKCE_VERIFIER, null)
            ?.takeIf { it.isNotBlank() }
        val emailVerifier = if (sessionVerifier == null) {
            loadEmailConfirmationVerifiers().firstOrNull()
        } else {
            null
        }
        val verifier = sessionVerifier ?: emailVerifier
        if (authCode != null && verifier != null) {
            prefsOrNull()?.edit()?.remove(KEY_PKCE_VERIFIER)?.apply()
            val callback = PkceCallback(
                authCode = authCode,
                codeVerifier = verifier,
                isEmailConfirmation = emailVerifier != null,
            )
            pendingPkceCallback = callback
            pkceListeners.toList().forEach { listener -> listener(callback) }
            return
        }

        val token = params["access_token"]?.let(Uri::decode)
        if (!token.isNullOrBlank()) {
            pendingCallbackToken = token
            saveAuthAccessToken(token)
            callbackListeners.toList().forEach { listener -> listener(token) }
        }
    }

    internal fun addListener(listener: (String) -> Unit): () -> Unit {
        callbackListeners.add(listener)
        return { callbackListeners.remove(listener) }
    }

    internal fun addPkceListener(listener: (PkceCallback) -> Unit): () -> Unit {
        pkceListeners.add(listener)
        return { pkceListeners.remove(listener) }
    }

    internal fun contextOrNull(): Context? = appContext

    internal fun prefsOrNull(): SharedPreferences? =
        appContext?.getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)

    internal fun consumePendingToken(): String? {
        val token = pendingCallbackToken
        pendingCallbackToken = null
        return token
    }

    internal fun consumePendingPkce(): PkceCallback? {
        val callback = pendingPkceCallback
        pendingPkceCallback = null
        return callback
    }

    private fun parseQueryParams(raw: String): Map<String, String> =
        raw.split("&").mapNotNull { entry ->
            val parts = entry.split("=", limit = KEY_VALUE_PAIR_LIMIT)
            if (parts.size == KEY_VALUE_PAIR_LIMIT) parts[0] to parts[1] else null
        }.toMap()
}

private val authJson = Json { ignoreUnknownKeys = true }

actual fun launchAuthRedirect(url: String) {
    val context = AndroidAuthBrowserBridge.contextOrNull() ?: return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

actual fun openExternalUrl(url: String) {
    launchAuthRedirect(url)
}

actual suspend fun createPkceChallenge(): PkceChallenge? {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull() ?: return null
    val bytes = ByteArray(PKCE_VERIFIER_BYTES)
    SecureRandom().nextBytes(bytes)
    val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
    val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    prefs.edit().putString(KEY_PKCE_VERIFIER, verifier).apply()
    return PkceChallenge(codeVerifier = verifier, codeChallenge = challenge)
}

actual fun readAuthCallbackPkceCode(): PkceCallback? =
    AndroidAuthBrowserBridge.consumePendingPkce()

actual fun readAuthCallbackAccessToken(): String? {
    AndroidAuthBrowserBridge.consumePendingToken()?.let { return it }
    return AndroidAuthBrowserBridge.prefsOrNull()?.getString(KEY_ACCESS_TOKEN, null)
}

actual fun saveAuthAccessToken(token: String) {
    AndroidAuthBrowserBridge.prefsOrNull()?.edit()?.putString(KEY_ACCESS_TOKEN, token)?.apply()
}

actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull() ?: return
    if (email.isBlank() || codeVerifier.isBlank()) return
    val existing = readEmailConfirmVerifierMap(prefs)
    val forEmail = existing[email].orEmpty().filterNot { it == codeVerifier }
    val updated = existing + (email to (listOf(codeVerifier) + forEmail).take(MAX_EMAIL_CONFIRM_VERIFIERS))
    prefs.edit().putString(KEY_EMAIL_CONFIRM_VERIFIERS, Json.encodeToString(updated)).apply()
}

actual fun loadEmailConfirmationVerifiers(): List<String> {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull() ?: return emptyList()
    return readEmailConfirmVerifierMap(prefs).values.flatten()
}

actual fun clearEmailConfirmationVerifiers(email: String) {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull() ?: return
    val existing = readEmailConfirmVerifierMap(prefs)
    if (!existing.containsKey(email)) return
    val updated = existing - email
    if (updated.isEmpty()) {
        prefs.edit().remove(KEY_EMAIL_CONFIRM_VERIFIERS).apply()
    } else {
        prefs.edit().putString(KEY_EMAIL_CONFIRM_VERIFIERS, Json.encodeToString(updated)).apply()
    }
}

private fun readEmailConfirmVerifierMap(
    prefs: SharedPreferences,
): Map<String, List<String>> = prefs.getString(KEY_EMAIL_CONFIRM_VERIFIERS, null)
    ?.let { runCatching { Json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() }
    .orEmpty()

actual fun clearAuthAccessToken() {
    AndroidAuthBrowserBridge.prefsOrNull()?.edit()?.remove(KEY_ACCESS_TOKEN)?.apply()
}

actual fun getBrowserOrigin(): String = ANDROID_REDIRECT_ORIGIN

actual fun loadAccountStore(): AccountStoreState {
    val raw = AndroidAuthBrowserBridge.prefsOrNull()?.getString(KEY_ACCOUNTS, null)
        ?: return AccountStoreState()
    return runCatching { authJson.decodeFromString<AccountStoreState>(raw) }
        .getOrDefault(AccountStoreState())
}

actual fun saveAccountSession(account: SavedAccount): AccountStoreState {
    val current = loadAccountStore()
    val updated = current.accounts.filterNot { it.userId == account.userId } + account
    val nextState = AccountStoreState(activeUserId = account.userId, accounts = updated)
    persistAccountStore(nextState, account.accessToken)
    return nextState
}

actual fun switchActiveAccount(userId: String): AccountStoreState {
    val current = loadAccountStore()
    val account = current.accounts.find { it.userId == userId }
    val nextState = current.copy(activeUserId = account?.userId)
    persistAccountStore(nextState, account?.accessToken)
    return nextState
}

actual fun signOutActiveAccount(): AccountStoreState {
    val current = loadAccountStore()
    val remaining = current.accounts.filterNot { it.userId == current.activeUserId }
    val nextState = AccountStoreState(
        activeUserId = null,
        accounts = remaining,
    )
    persistAccountStore(nextState, null)
    return nextState
}

actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit = {}

actual fun pushBrowserHistoryState(route: String) = Unit

actual fun addAuthCallbackListener(onToken: (String) -> Unit): () -> Unit =
    AndroidAuthBrowserBridge.addListener(onToken)

actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit =
    AndroidAuthBrowserBridge.addPkceListener(onCallback)

actual fun readInitialVerifyToken(): String? = null

actual fun readAuthCallbackError(): AuthCallbackError? = null

private fun persistAccountStore(state: AccountStoreState, activeToken: String?) {
    val editor = AndroidAuthBrowserBridge.prefsOrNull()?.edit() ?: return
    editor.putString(KEY_ACCOUNTS, authJson.encodeToString(state))
    if (activeToken == null) {
        editor.remove(KEY_ACCESS_TOKEN)
    } else {
        editor.putString(KEY_ACCESS_TOKEN, activeToken)
    }
    editor.apply()
}
