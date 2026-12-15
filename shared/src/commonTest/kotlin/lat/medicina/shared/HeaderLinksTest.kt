package lat.medicina.shared

import lat.medicina.shared.presentation.ui.MEDICINA_VIAL_PRIVACY_DOC_URL
import lat.medicina.shared.presentation.ui.MEDICINA_VIAL_REPO_URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeaderLinksTest {

    @Test
    fun repositoryLinkPointsToCanonicalProject() {
        assertEquals("https://github.com/kevin-latam/medicina-vial", MEDICINA_VIAL_REPO_URL)
    }

    @Test
    fun privacyLinkPointsToPublishedDataProtectionDoc() {
        assertTrue(
            MEDICINA_VIAL_PRIVACY_DOC_URL.startsWith(MEDICINA_VIAL_REPO_URL),
            "Privacy doc must live in the same public repository",
        )
        assertTrue(
            MEDICINA_VIAL_PRIVACY_DOC_URL.endsWith("docs/DATA_AND_KEY_MANAGEMENT.md"),
            "Privacy doc must point at the published data protection guide",
        )
    }

    @Test
    fun externalLinksNeverCarryCredentialsOrTokens() {
        listOf(MEDICINA_VIAL_REPO_URL, MEDICINA_VIAL_PRIVACY_DOC_URL).forEach { url ->
            assertTrue(!url.contains("access_token"), "URL must not carry an access token: $url")
            assertTrue(!url.contains("api_key"), "URL must not carry an API key: $url")
            assertTrue(!url.contains("refresh_token"), "URL must not carry a refresh token: $url")
        }
    }
}
