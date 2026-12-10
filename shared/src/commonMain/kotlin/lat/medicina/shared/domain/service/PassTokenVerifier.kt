package lat.medicina.shared.domain.service

private const val TOKEN_VERSION = "v1"
private const val TOKEN_PARTS_COUNT = 3
private const val FNV_OFFSET_BASIS = -3750763034362895579L
private const val FNV_PRIME = 1099511628211L
private const val HEX_RADIX = 16
private const val SIGNATURE_LENGTH = 16

/**
 * Pure-Kotlin signed pass token format & integrity verifier for the scaffold.
 * Production replaces this signature tag with server-minted Ed25519/ES256 JWS.
 */
object PassTokenVerifier {

    fun mintScaffoldToken(
        certId: String,
        expiresAtEpochMs: Long,
        signingSalt: String = "medicina-vial-scaffold-pass",
    ): String {
        val payload = "$certId:$expiresAtEpochMs"
        val signature = computeTag(payload, signingSalt)
        return "$TOKEN_VERSION.$payload.$signature"
    }

    fun verifyScaffoldToken(
        token: String,
        nowEpochMs: Long,
        signingSalt: String = "medicina-vial-scaffold-pass",
    ): Boolean {
        val parts = token.split(".")
        val validShape = parts.size == TOKEN_PARTS_COUNT && parts[0] == TOKEN_VERSION
        val payload = if (validShape) parts[1] else ""
        val providedSig = if (validShape) parts[2] else ""
        val expectedSig = if (validShape) computeTag(payload, signingSalt) else ""
        val expiresAt = payload.substringAfterLast(":", missingDelimiterValue = "").toLongOrNull()
        return validShape && providedSig == expectedSig && expiresAt != null && expiresAt > nowEpochMs
    }

    private fun computeTag(payload: String, salt: String): String {
        var hash = FNV_OFFSET_BASIS
        val combined = "$salt|$payload"
        for (ch in combined) {
            hash = hash xor ch.code.toLong()
            hash *= FNV_PRIME
        }
        return hash.toULong().toString(HEX_RADIX).padStart(SIGNATURE_LENGTH, '0')
    }
}
