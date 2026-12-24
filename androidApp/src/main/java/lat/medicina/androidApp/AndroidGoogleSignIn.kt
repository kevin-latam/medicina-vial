package lat.medicina.androidApp

import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.MessageDigest
import java.util.UUID
import lat.medicina.shared.presentation.GoogleSignIn
import lat.medicina.shared.presentation.GoogleSignInResult

internal class AndroidGoogleSignIn(
    private val activity: ComponentActivity,
) : GoogleSignIn {

    override suspend fun request(): GoogleSignInResult {
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank() || activity.isFinishing || activity.isDestroyed) {
            return GoogleSignInResult.Unavailable
        }
        val nonce = UUID.randomUUID().toString()
        val digest = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray())
        val hash = digest.joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(clientId).setNonce(hash).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val token = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleSignInResult.Token(token.idToken, nonce)
            } else {
                GoogleSignInResult.Unavailable
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (_: GetCredentialException) {
            GoogleSignInResult.Unavailable
        } catch (_: GoogleIdTokenParsingException) {
            GoogleSignInResult.Unavailable
        }
    }
}
