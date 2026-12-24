package lat.medicina.shared.data.cache

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.readPrivateJson
import lat.medicina.shared.data.writePrivateJson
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
        val raw = AndroidCertificateCacheHolder.currentStore()?.readPrivateJson(keyFor(userId))
            ?: return fallback.getCached(userId)
        return runCatching { json.decodeFromString<CertificateEntitlement>(raw) }.getOrNull()
    }

    override suspend fun save(userId: String, entitlement: CertificateEntitlement) {
        val store = AndroidCertificateCacheHolder.currentStore()
        if (store == null) {
            fallback.save(userId, entitlement)
            return
        }
        val encoded = json.encodeToString(entitlement)
        if (store.writePrivateJson(keyFor(userId), encoded)) fallback.clear(userId)
        else fallback.save(userId, entitlement)
    }

    override suspend fun clear(userId: String) {
        fallback.clear(userId)
        val store = AndroidCertificateCacheHolder.currentStore() ?: return
        store.edit { prefs -> prefs.remove(keyFor(userId)) }
    }

    private fun keyFor(userId: String): Preferences.Key<String> =
        stringPreferencesKey("cert_entitlement_$userId")
}

actual fun createPlatformCertificateCache(): CertificateCache = AndroidDataStoreCertificateCache()
