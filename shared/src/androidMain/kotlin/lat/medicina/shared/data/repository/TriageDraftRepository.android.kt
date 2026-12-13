package lat.medicina.shared.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.repository.TriageDraftRepository
import okio.Path.Companion.toPath

private const val DATASTORE_FILE_NAME = "medicina_triage_draft.preferences_pb"

/**
 * The application context holder for the draft store.
 *
 * DataStore needs a file path, which only the Android entry point can supply, so initialization is
 * injected at startup. Until then the repository falls back to memory.
 */
object AndroidTriageDraftStoreHolder {
    private var dataStore: DataStore<Preferences>? = null

    fun initialize(context: Context) {
        if (dataStore == null) {
            val filePath = context.applicationContext.filesDir
                .resolve(DATASTORE_FILE_NAME)
                .absolutePath
                .toPath()
            dataStore = PreferenceDataStoreFactory.createWithPath(
                produceFile = { filePath },
            )
        }
    }

    internal fun currentStore(): DataStore<Preferences>? = dataStore
}

/**
 * Stores the in-progress questionnaire in DataStore so it survives the app being killed.
 *
 * The draft is a single JSON string keyed per user: it is read and written as a whole, so there is
 * nothing to gain from splitting it into one preference per answer.
 */
class AndroidDataStoreTriageDraftRepository(
    private val fallback: TriageDraftRepository = InMemoryTriageDraftRepository(),
) : TriageDraftRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun load(userId: String): TriageDraft? {
        val store = AndroidTriageDraftStoreHolder.currentStore() ?: return fallback.load(userId)
        val raw = store.data.map { prefs -> prefs[keyFor(userId)] }.firstOrNull()
        return raw?.let { runCatching { json.decodeFromString<TriageDraft>(it) }.getOrNull() }
    }

    override suspend fun save(userId: String, draft: TriageDraft) {
        val store = AndroidTriageDraftStoreHolder.currentStore()
        if (store == null) {
            fallback.save(userId, draft)
            return
        }
        val encoded = json.encodeToString(draft)
        store.edit { prefs -> prefs[keyFor(userId)] = encoded }
    }

    override suspend fun clear(userId: String) {
        val store = AndroidTriageDraftStoreHolder.currentStore()
        if (store == null) {
            fallback.clear(userId)
            return
        }
        store.edit { prefs -> prefs.remove(keyFor(userId)) }
    }

    private fun keyFor(userId: String): Preferences.Key<String> =
        stringPreferencesKey("triage_draft_$userId")
}

actual fun createPlatformTriageDraftRepository(): TriageDraftRepository =
    AndroidDataStoreTriageDraftRepository()
