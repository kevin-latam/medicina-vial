package lat.medicina.shared

import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount
import lat.medicina.shared.presentation.ui.AuthActions
import lat.medicina.shared.presentation.ui.EmailFormState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountPrivacyTest {
    private val first = SavedAccount("first", "one@example.com", "fixture-one")
    private val second = SavedAccount("second", "two@example.com", "fixture-two")

    @Test
    fun deletingAnotherTabsHolderDoesNotSignOutTheCurrentUser() {
        val saved = AccountStoreState(second.userId, listOf(first, second))
        val remaining = saved.withoutUser(first.userId)
        assertEquals(second.userId, remaining.activeUserId)
        assertEquals(listOf(second), remaining.accounts)
        assertEquals(remaining, remaining.withoutUser(first.userId))
    }

    @Test
    fun signOutNeverAutomaticallyActivatesTheNextHolder() {
        val saved = AccountStoreState(first.userId, listOf(first, second))
        val remaining = saved.withoutUser(first.userId)
        assertNull(remaining.activeUserId)
        assertEquals(listOf(second), remaining.accounts)
    }

    @Test
    fun confirmationCannotSubmitAPasswordForAnotherAddress() {
        val form = EmailFormState()
        form.selectMode(true)
        form.email = first.email
        form.password = "fixture"
        var returned = false
        val actions = AuthActions(
            onSignIn = { _, _ -> error("Must request a fresh password") },
            onSignUp = { _, _ -> error("Must not register twice") },
            onLaunchOAuth = { error("Unexpected redirect") },
            onResend = { error("Unexpected email") },
            onReturn = { returned = true },
        )
        form.finishConfirmation(second.email, actions)
        assertTrue(returned)
        assertFalse(form.registering)
        assertEquals(second.email, form.email)
        assertEquals("", form.password)
    }
}
