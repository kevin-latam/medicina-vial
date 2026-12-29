package lat.medicina.androidApp

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import lat.medicina.shared.presentation.GoogleSignInResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidGoogleSignInTest {

    @Test
    fun cancellationMapsToCancelled() {
        assertEquals(
            GoogleSignInResult.Cancelled,
            GetCredentialCancellationException(null).toSignInResult(),
        )
    }

    @Test
    fun interruptedMapsToFailure() {
        val result = GetCredentialInterruptedException(null).toSignInResult()
        assertTrue(result is GoogleSignInResult.Failure)
    }

    @Test
    fun noCredentialMapsToUnavailable() {
        assertEquals(GoogleSignInResult.Unavailable, NoCredentialException(null).toSignInResult())
    }

    @Test
    fun providerConfigurationMapsToUnavailable() {
        assertEquals(
            GoogleSignInResult.Unavailable,
            GetCredentialProviderConfigurationException(null).toSignInResult(),
        )
    }
}
