package lat.medicina.shared.presentation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.AuthSession
import lat.medicina.shared.domain.model.SavedAccount
import lat.medicina.shared.domain.repository.AccountPersistence
import lat.medicina.shared.domain.service.clearEmailConfirmationVerifiers

/** Only a successful repository response can establish the active identity. */
internal class VerifiedAccounts(private val storage: AccountPersistence) {
    private var saved = AccountStoreState()
    private val verified = MutableStateFlow<AuthSession?>(null)
    val session = verified.asStateFlow()
    private val drawer = MutableStateFlow(AccountStoreState())
    val accountStore = drawer.asStateFlow()

    fun find(id: String?) = saved.accounts.find { it.userId == id }

    suspend fun refresh(): SavedAccount? {
        saved = storage.load()
        val id = verified.value?.user?.id
        if (id != null && find(id) == null) verified.value = null
        publish()
        return find(saved.activeUserId)
    }

    suspend fun accept(session: AuthSession) {
        val id = session.user?.id.orEmpty()
        val email = session.user?.email.orEmpty()
        if (id.isNotBlank() && email.isNotBlank()) {
            saved = storage.save(SavedAccount(id, email, session.accessToken))
            clearEmailConfirmationVerifiers(email)
        }
        verified.value = session
        publish()
    }

    fun detach(): AuthSession? {
        val previous = verified.value
        verified.value = null
        previous?.user?.id?.let { saved = saved.withoutUser(it) }
        publish()
        return previous
    }

    suspend fun forget(id: String) {
        storage.remove(id)
    }

    private fun publish() {
        drawer.value = AccountStoreState(
            activeUserId = verified.value?.user?.id,
            accounts = saved.accounts.map { it.copy(accessToken = "") },
        )
    }
}
