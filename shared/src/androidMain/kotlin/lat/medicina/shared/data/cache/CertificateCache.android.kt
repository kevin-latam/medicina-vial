package lat.medicina.shared.data.cache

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
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.repository.CertificateCache
import okio.Path.Companion.toPath

private const val DATASTORE_FILE_NAME = "medicina_cert_cache.preferences_pb"

object AndroidCertificateCacheHolder {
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

class AndroidDataStoreCertificateCache(
    private val fallback: CertificateCache = InMemoryCertificateCache(),
) : CertificateCache {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun getCached(userId: String): CertificateEntitlement? {
        val store = AndroidCertificateCacheHolder.currentStore()
        return if (store == null) {
            fallback.getCached(userId)
        } else {
            val raw = store.data.map { prefs -> prefs[keyFor(userId)] }.firstOrNull()
            raw?.let { runCatching { json.decodeFromString<CertificateEntitlement>(it) }.getOrNull() }
        }
    }

    override suspend fun save(userId: String, entitlement: CertificateEntitlement) {
        val store = AndroidCertificateCacheHolder.currentStore()
        if (store == null) {
            fallback.save(userId, entitlement)
            return
        }
        val encoded = json.encodeToString(entitlement)
        store.edit { prefs -> prefs[keyFor(userId)] = encoded }
    }

    override suspend fun clear(userId: String) {
        val store = AndroidCertificateCacheHolder.currentStore()
        if (store == null) {
            fallback.clear(userId)
            return
        }
        store.edit { prefs -> prefs.remove(keyFor(userId)) }
    }

    private fun keyFor(userId: String): Preferences.Key<String> =
        stringPreferencesKey("cert_entitlement_$userId")
}

actual fun createPlatformCertificateCache(): CertificateCache = AndroidDataStoreCertificateCache()
