@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package lat.medicina.shared.data.security

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlin.js.JsString
import kotlin.js.Promise

internal const val ENCRYPTED_PAYLOAD_PREFIX = "enc:v1:"

// Detekt counts the JavaScript literal as Kotlin lines but cannot see its parameter references.
@Suppress("LongMethod", "UnusedParameter")
private fun jsEncryptLocalValue(plaintext: String, aad: String): Promise<JsString> = js(
    """(async () => {
        try {
            if (!globalThis.crypto || !globalThis.crypto.subtle || !globalThis.TextEncoder) {
                return "";
            }
            const getOrCreateKey = () => {
                if (globalThis.__medicinaCryptoKeyPromise) {
                    return globalThis.__medicinaCryptoKeyPromise;
                }
                const createEphemeral = () => globalThis.crypto.subtle.generateKey(
                    { name: "AES-GCM", length: 256 },
                    false,
                    ["encrypt", "decrypt"]
                );
                if (!globalThis.indexedDB) {
                    globalThis.__medicinaCryptoKeyPromise = createEphemeral();
                    return globalThis.__medicinaCryptoKeyPromise;
                }
                globalThis.__medicinaCryptoKeyPromise = new Promise((resolve) => {
                    try {
                        const req = globalThis.indexedDB.open("medicina_crypto_v1", 1);
                        req.onupgradeneeded = () => {
                            const db = req.result;
                            if (!db.objectStoreNames.contains("keys")) {
                                db.createObjectStore("keys");
                            }
                        };
                        req.onerror = () => resolve(createEphemeral());
                        req.onsuccess = () => {
                            const db = req.result;
                            const tx = db.transaction("keys", "readonly");
                            const getReq = tx.objectStore("keys").get("local_aes_gcm_v1");
                            getReq.onsuccess = async () => {
                                if (getReq.result) {
                                    resolve(getReq.result);
                                    return;
                                }
                                try {
                                    const fresh = await createEphemeral();
                                    const wtx = db.transaction("keys", "readwrite");
                                    wtx.objectStore("keys").put(fresh, "local_aes_gcm_v1");
                                    wtx.oncomplete = () => resolve(fresh);
                                    wtx.onerror = () => resolve(fresh);
                                } catch (_) {
                                    resolve(createEphemeral());
                                }
                            };
                            getReq.onerror = () => resolve(createEphemeral());
                        };
                    } catch (_) {
                        resolve(createEphemeral());
                    }
                });
                return globalThis.__medicinaCryptoKeyPromise;
            };
            const toB64Url = (bytes) => {
                let bin = "";
                const chunk = 0x8000;
                for (let i = 0; i < bytes.length; i += chunk) {
                    bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
                }
                return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
            };
            const key = await getOrCreateKey();
            const enc = new TextEncoder();
            const iv = globalThis.crypto.getRandomValues(new Uint8Array(12));
            const ct = await globalThis.crypto.subtle.encrypt(
                { name: "AES-GCM", iv: iv, additionalData: enc.encode(aad) },
                key,
                enc.encode(plaintext)
            );
            return "enc:v1:" + toB64Url(iv) + ":" + toB64Url(new Uint8Array(ct));
        } catch (_) {
            return "";
        }
    })()"""
)

@Suppress("LongMethod", "UnusedParameter")
private fun jsDecryptLocalValue(payload: String, aad: String): Promise<JsString> = js(
    """(async () => {
        try {
            if (!payload || !payload.startsWith("enc:v1:")) {
                return "";
            }
            if (!globalThis.crypto || !globalThis.crypto.subtle || !globalThis.TextDecoder) {
                return "";
            }
            const parts = payload.split(":");
            if (parts.length !== 4) {
                return "";
            }
            const fromB64Url = (b64) => {
                const norm = b64.replace(/-/g, "+").replace(/_/g, "/");
                const padded = norm + "===".slice((norm.length + 3) % 4);
                const bin = atob(padded);
                const out = new Uint8Array(bin.length);
                for (let i = 0; i < bin.length; i += 1) {
                    out[i] = bin.charCodeAt(i);
                }
                return out;
            };
            const getExistingKey = () => {
                if (globalThis.__medicinaCryptoKeyPromise) {
                    return globalThis.__medicinaCryptoKeyPromise;
                }
                if (!globalThis.indexedDB) {
                    return Promise.resolve(null);
                }
                return new Promise((resolve) => {
                    try {
                        const req = globalThis.indexedDB.open("medicina_crypto_v1", 1);
                        req.onupgradeneeded = () => {
                            const db = req.result;
                            if (!db.objectStoreNames.contains("keys")) {
                                db.createObjectStore("keys");
                            }
                        };
                        req.onerror = () => resolve(null);
                        req.onsuccess = () => {
                            const db = req.result;
                            const tx = db.transaction("keys", "readonly");
                            const getReq = tx.objectStore("keys").get("local_aes_gcm_v1");
                            getReq.onsuccess = () => resolve(getReq.result || null);
                            getReq.onerror = () => resolve(null);
                        };
                    } catch (_) {
                        resolve(null);
                    }
                });
            };
            const key = await getExistingKey();
            if (!key) {
                return "";
            }
            const enc = new TextEncoder();
            const iv = fromB64Url(parts[2]);
            const ct = fromB64Url(parts[3]);
            const pt = await globalThis.crypto.subtle.decrypt(
                { name: "AES-GCM", iv: iv, additionalData: enc.encode(aad) },
                key,
                ct
            );
            return new TextDecoder().decode(pt);
        } catch (_) {
            return "";
        }
    })()"""
)

private fun jsWipeIndexedDbKey(): Promise<JsString> = js(
    """(async () => {
        try {
            globalThis.__medicinaCryptoKeyPromise = null;
            if (!globalThis.indexedDB) {
                return "ok";
            }
            return await new Promise((resolve) => {
                try {
                    const req = globalThis.indexedDB.deleteDatabase("medicina_crypto_v1");
                    req.onsuccess = () => resolve("ok");
                    req.onerror = () => resolve("ok");
                    req.onblocked = () => resolve("ok");
                } catch (_) {
                    resolve("ok");
                }
            });
        } catch (_) {
            return "ok";
        }
    })()"""
)

internal suspend fun encryptLocalPayload(plaintext: String, aad: String): String? =
    runCatching { jsEncryptLocalValue(plaintext, aad).await().toString() }
        .onFailure { error -> if (error is CancellationException) throw error }
        .getOrNull()
        ?.takeIf { it.startsWith(ENCRYPTED_PAYLOAD_PREFIX) }

internal suspend fun decryptLocalPayload(payload: String, aad: String): String? =
    runCatching { jsDecryptLocalValue(payload, aad).await().toString() }
        .onFailure { error -> if (error is CancellationException) throw error }
        .getOrNull()
        ?.takeIf { it.isNotEmpty() }

internal suspend fun wipeLocalCryptoKeys() {
    runCatching { jsWipeIndexedDbKey().await() }
        .onFailure { error -> if (error is CancellationException) throw error }
}
