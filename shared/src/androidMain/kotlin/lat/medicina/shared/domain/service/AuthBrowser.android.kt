package lat.medicina.shared.domain.service

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.protectValue
import lat.medicina.shared.data.readProtectedValue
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
    internal var appContext: Context? = null
        private set
    private var pendingCallbackToken: String? = null
    private var pendingPkceCallback: PkceCallback? = null
    internal var pendingError: AuthCallbackError? = null
    private var errorListener: ((AuthCallbackError) -> Unit)? = null
    private val callbackListeners = mutableListOf<(String) -> Unit>()
    private val pkceListeners = mutableListOf<(PkceCallback) -> Unit>()

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun handleCallbackUri(uriString: String?) {
        val target = uriString?.substringBefore('?')?.substringBefore('#')
        if (uriString == null || target != ANDROID_REDIRECT_ORIGIN) return
        val fragment = uriString.substringAfter("#", missingDelimiterValue = "")
        val query = uriString.substringAfter("?", missingDelimiterValue = "").substringBefore("#")
        val queryParams = parseQueryParams(query)
        val params = queryParams + parseQueryParams(fragment)
        pendingCallbackToken = null
        pendingPkceCallback = null
        pendingError = null
        val error = params["error_code"] ?: params["error"]
        if (error != null) {
            reportError(error)
        } else {
            deliverCallback(params)
        }
    }

    private fun reportError(code: String) {
        val error = AuthCallbackError(code, null)
        errorListener?.invoke(error) ?: run { pendingError = error }
    }

    private fun deliverCallback(params: Map<String, String>) {
        val authCode = params["code"]?.let(Uri::decode)?.takeIf { it.isNotBlank() }
        // OAuth keeps its verifier in a single slot; email confirmations may be opened from
        // another app instance, so they use the per-address store instead.
        val sessionVerifier = prefsOrNull()?.readSecret(KEY_PKCE_VERIFIER)
            ?.takeIf { it.isNotBlank() }
        val emailVerifier = if (sessionVerifier == null) {
            loadEmailConfirmationVerifiers().firstOrNull()
        } else {
            null
        }
        val verifier = sessionVerifier ?: emailVerifier
        if (authCode != null) {
            if (verifier == null) return reportError("missing_verifier")
            prefsOrNull()?.edit()?.remove(KEY_PKCE_VERIFIER)?.apply()
            val callback = PkceCallback(
                authCode = authCode,
                codeVerifier = verifier,
                isEmailConfirmation = emailVerifier != null,
            )
            pkceListeners.lastOrNull()?.invoke(callback) ?: run { pendingPkceCallback = callback }
            return
        }

        val token = params["access_token"]?.let(Uri::decode)
        if (!token.isNullOrBlank()) {
            callbackListeners.lastOrNull()?.invoke(token) ?: run { pendingCallbackToken = token }
        }
    }

    internal fun addListener(onError: (AuthCallbackError) -> Unit, listener: (String) -> Unit): () -> Unit {
        errorListener = onError
        callbackListeners.add(listener)
        return {
            if (errorListener === onError) errorListener = null
            callbackListeners.remove(listener)
        }
    }

    internal fun addPkceListener(listener: (PkceCallback) -> Unit): () -> Unit {
        pkceListeners.add(listener)
        return { pkceListeners.remove(listener) }
    }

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

actual fun launchAuthRedirect(url: String): Boolean {
    val context = AndroidAuthBrowserBridge.appContext ?: return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent) }.isSuccess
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
    return protectValue(KEY_PKCE_VERIFIER, verifier)?.let { protected ->
        prefs.edit().putString(KEY_PKCE_VERIFIER, protected).apply()
        PkceChallenge(codeVerifier = verifier, codeChallenge = challenge)
    }
}

actual fun readAuthCallbackPkceCode(): PkceCallback? =
    AndroidAuthBrowserBridge.consumePendingPkce()

actual fun readAuthCallbackAccessToken(): String? {
    AndroidAuthBrowserBridge.consumePendingToken()?.let { return it }
    return AndroidAuthBrowserBridge.prefsOrNull()?.let { prefs ->
        prefs.getString(KEY_ACCESS_TOKEN, null).also { prefs.edit().remove(KEY_ACCESS_TOKEN).apply() }
    }
}

private fun SharedPreferences.readSecret(name: String): String? {
    val raw = getString(name, null) ?: return null
    return if (raw.startsWith("enc:")) readProtectedValue(name, raw)
    else {
        protectValue(name, raw)?.let { edit().putString(name, it).apply() }
        raw
    }
}

private fun SharedPreferences.saveVerifiers(values: Map<String, List<String>>) {
    protectValue(KEY_EMAIL_CONFIRM_VERIFIERS, Json.encodeToString(values))?.let { protected ->
        edit().putString(KEY_EMAIL_CONFIRM_VERIFIERS, protected).apply()
    }
}

actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull() ?: return
    if (email.isBlank() || codeVerifier.isBlank()) return
    val existing = readEmailConfirmVerifierMap(prefs)
    val forEmail = existing[email].orEmpty().filterNot { it == codeVerifier }
    val updated = existing + (email to (listOf(codeVerifier) + forEmail).take(MAX_EMAIL_CONFIRM_VERIFIERS))
    prefs.saveVerifiers(updated)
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
        prefs.saveVerifiers(updated)
    }
}

private fun readEmailConfirmVerifierMap(
    prefs: SharedPreferences,
): Map<String, List<String>> = prefs.readSecret(KEY_EMAIL_CONFIRM_VERIFIERS)
    ?.let { runCatching { Json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() }
    .orEmpty()

actual fun getBrowserOrigin(): String = ANDROID_REDIRECT_ORIGIN

private val accountLock = Mutex()
private var volatileAccounts = AccountStoreState()

actual suspend fun loadAccountStore(): AccountStoreState = updateAccounts { it }

actual suspend fun saveAccountSession(account: SavedAccount): AccountStoreState = updateAccounts { current ->
    AccountStoreState(account.userId, current.accounts.filterNot { it.userId == account.userId } + account)
}

actual suspend fun removeSavedAccount(userId: String): AccountStoreState = updateAccounts { it.withoutUser(userId) }

actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit = {}

actual fun pushBrowserHistoryState(route: String) = Unit
actual fun replaceBrowserHistoryWithHome() = Unit

actual fun addAuthCallbackListener(
    onAccountsChanged: () -> Unit,
    onError: (AuthCallbackError) -> Unit,
    onToken: (String) -> Unit,
): () -> Unit = AndroidAuthBrowserBridge.addListener(onError, onToken)

actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit =
    AndroidAuthBrowserBridge.addPkceListener(onCallback)

actual fun readInitialVerifyToken(): String? = null

actual fun readAuthCallbackError(): AuthCallbackError? =
    AndroidAuthBrowserBridge.pendingError.also { AndroidAuthBrowserBridge.pendingError = null }

private suspend fun updateAccounts(change: (AccountStoreState) -> AccountStoreState) = withContext(Dispatchers.IO) {
    accountLock.withLock {
        val prefs = AndroidAuthBrowserBridge.prefsOrNull()
        val current = prefs?.readSecret(KEY_ACCOUNTS)?.let {
            runCatching { authJson.decodeFromString<AccountStoreState>(it) }.getOrNull()
        } ?: volatileAccounts
        val next = change(current)
        if (next != current) {
            val protected = protectValue(KEY_ACCOUNTS, authJson.encodeToString(next))
            volatileAccounts = if (protected == null || prefs == null) next else AccountStoreState()
            prefs?.edit()?.remove(KEY_ACCESS_TOKEN)?.putString(KEY_ACCOUNTS, protected)?.apply()
        }
        next
    }
}
