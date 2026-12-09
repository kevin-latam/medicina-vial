package lat.medicina.shared.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.TriageRequest

/**
 * Scoped DTO for `user_certificates_view`.
 * Explicitly excludes `serial_num` and `pickup_hash` — those never leave the backend.
 */
@Serializable
data class UserCertificateViewDto(
    @SerialName("cert_id") val certId: String,
    @SerialName("status") val status: String,
    @SerialName("issued_at_epoch_ms") val issuedAtEpochMs: Long? = null,
    @SerialName("entitlement_expires_at_epoch_ms") val entitlementExpiresAtEpochMs: Long? = null,
    @SerialName("physical_claimed_at_epoch_ms") val physicalClaimedAtEpochMs: Long? = null,
    @SerialName("office_address") val officeAddress: String = "",
    @SerialName("pickup_instructions") val pickupInstructions: String = "",
    @SerialName("pickup_code") val pickupCode: String? = null,
    @SerialName("pass_token") val passToken: String? = null,
)

@Serializable
data class ReserveCertificateRpcRequestDto(
    @SerialName("p_date_of_birth") val dateOfBirth: String,
    @SerialName("p_biological_sex") val biologicalSex: String,
    @SerialName("p_answers") val answers: Map<String, String> = emptyMap(),
    @SerialName("p_idempotency_key") val idempotencyKey: String,
)

@Serializable
data class ReserveCertificateRpcResponseDto(
    @SerialName("cert_id") val certId: String,
    @SerialName("payment_intent_id") val paymentIntentId: String,
    @SerialName("lock_expires_at_epoch_ms") val lockExpiresAtEpochMs: Long,
)

@Serializable
data class ReleaseCertificateRpcRequestDto(
    @SerialName("p_cert_id") val certId: String,
    @SerialName("p_idempotency_key") val idempotencyKey: String,
)

@Serializable
data class PaymentIntentCheckRequestDto(
    @SerialName("cert_id") val certId: String,
    @SerialName("payment_intent_id") val paymentIntentId: String,
)

fun TriageRequest.toReserveRpcRequest(idempotencyKey: String): ReserveCertificateRpcRequestDto =
    ReserveCertificateRpcRequestDto(
        dateOfBirth = dateOfBirth.toIsoString(),
        biologicalSex = sex.name,
        answers = answers,
        idempotencyKey = idempotencyKey,
    )

fun ReserveCertificateRpcResponseDto.toDomain(idempotencyKey: String): CertificateReservation =
    CertificateReservation(
        certId = certId,
        paymentIntentId = paymentIntentId,
        idempotencyKey = idempotencyKey,
        lockExpiresAtEpochMs = lockExpiresAtEpochMs,
    )

fun UserCertificateViewDto.toDomain(): CertificateEntitlement {
    val parsedStatus = CertificateStatus.entries.firstOrNull { it.name == status }
        ?: CertificateStatus.VOID
    val isOwned = parsedStatus == CertificateStatus.ACTIVE_TEMP ||
        parsedStatus == CertificateStatus.PHYSICAL_CLAIMED
    return CertificateEntitlement(
        certId = certId,
        status = parsedStatus,
        issuedAtEpochMs = issuedAtEpochMs,
        entitlementExpiresAtEpochMs = entitlementExpiresAtEpochMs,
        physicalClaimedAtEpochMs = physicalClaimedAtEpochMs,
        officeAddress = officeAddress,
        pickupInstructions = pickupInstructions,
        pickupCode = if (parsedStatus == CertificateStatus.ACTIVE_TEMP) pickupCode else null,
        passToken = if (isOwned) passToken else null,
    )
}
