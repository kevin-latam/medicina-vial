package lat.medicina.shared.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val KEYSTORE = "AndroidKeyStore"
private const val ALIAS = "lat.medicina.private.v1"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val KEY_BITS = 256
private const val TAG_BITS = 128
private const val IV_BYTES = 12
private const val PREFIX = "enc:v1:"

@Synchronized
private fun deviceKey(): SecretKey {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    val existing = store.getKey(ALIAS, null) as? SecretKey
    if (existing != null) return existing
    val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    val spec = KeyGenParameterSpec.Builder(ALIAS, purposes)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(KEY_BITS)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
}

internal fun protectValue(name: String, value: String): String? = runCatching {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, deviceKey())
    cipher.updateAAD(name.toByteArray())
    check(cipher.iv.size == IV_BYTES)
    PREFIX + Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
}.getOrNull()

internal fun readProtectedValue(name: String, raw: String): String? = runCatching {
    require(raw.startsWith(PREFIX))
    val bytes = Base64.decode(raw.removePrefix(PREFIX), Base64.NO_WRAP)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, deviceKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
    cipher.updateAAD(name.toByteArray())
    cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
}.getOrNull()

internal suspend fun DataStore<Preferences>.readPrivateJson(key: Preferences.Key<String>): String? {
    val raw = data.first()[key] ?: return null
    return if (raw.startsWith("{")) {
        // Upgrade legacy JSON without overwriting a concurrent edit or restoring a deleted record.
        val protected = withContext(Dispatchers.IO) { protectValue(key.name, raw) }
        if (protected != null) edit { if (it[key] == raw) it[key] = protected }
        raw
    } else {
        withContext(Dispatchers.IO) { readProtectedValue(key.name, raw) }
    }
}

internal suspend fun DataStore<Preferences>.writePrivateJson(key: Preferences.Key<String>, value: String): Boolean {
    val protected = withContext(Dispatchers.IO) { protectValue(key.name, value) }
    edit { if (protected == null) it.remove(key) else it[key] = protected }
    return protected != null
}
