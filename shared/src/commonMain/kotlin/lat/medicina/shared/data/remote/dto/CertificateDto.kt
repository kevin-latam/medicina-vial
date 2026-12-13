package lat.medicina.shared.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.TriageRequest

/**
 * Scoped DTO for `user_certificates_view`.
 * Explicitly excludes `serial_num` and `pickup_hash` — those never leave the backend.
 */
@Serializable
data class UserCertificateViewDto(
    @SerialName("cert_id") val certId: String,
    @SerialName("status") val status: String,
    @SerialName("holder_full_name") val holderFullName: String = "",
    @SerialName("holder_cedula") val holderCedula: String = "",
    @SerialName("certificate_grade") val certificateGrade: Int = 3,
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
    @SerialName("p_full_name") val fullName: String,
    @SerialName("p_cedula") val cedula: String,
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
data class DeleteCertificateRpcRequestDto(
    @SerialName("p_cert_id") val certId: String? = null,
)

@Serializable
data class DeleteCertificateRpcResponseDto(
    @SerialName("deleted") val deleted: Boolean = false,
    @SerialName("cert_id") val certId: String? = null,
)

@Serializable
data class PaymentIntentCheckRequestDto(
    @SerialName("cert_id") val certId: String,
    @SerialName("payment_intent_id") val paymentIntentId: String,
)

@Serializable
data class VerifyPassRpcRequestDto(
    @SerialName("p_pass_token") val passToken: String,
)

@Serializable
data class VerifyPassRpcResponseDto(
    @SerialName("valid") val valid: Boolean,
    @SerialName("status") val status: String,
    @SerialName("cert_ref") val certRef: String? = null,
    @SerialName("holder_full_name") val holderFullName: String? = null,
    @SerialName("holder_cedula") val holderCedula: String? = null,
    @SerialName("issued_at_epoch_ms") val issuedAtEpochMs: Long? = null,
    @SerialName("entitlement_expires_at_epoch_ms") val entitlementExpiresAtEpochMs: Long? = null,
    @SerialName("office_address") val officeAddress: String? = null,
)

fun VerifyPassRpcResponseDto.toDomain(): CertificateVerificationResult =
    CertificateVerificationResult(
        valid = valid,
        status = status,
        certRef = certRef,
        holderFullName = holderFullName,
        holderCedula = holderCedula,
        issuedAtEpochMs = issuedAtEpochMs,
        entitlementExpiresAtEpochMs = entitlementExpiresAtEpochMs,
        officeAddress = officeAddress,
    )

@Serializable
data class ServicePricingRowDto(
    @SerialName("code") val code: String,
    @SerialName("amount_ves") val amountVes: Double,
)

@Serializable
data class HomeExamEdgeRequestDto(
    @SerialName("action") val action: String = "home_exam_delivery",
    @SerialName("cert_id") val certId: String,
    @SerialName("city") val city: String,
    @SerialName("address") val address: String,
    @SerialName("whatsapp_number") val whatsappNumber: String,
)

@Serializable
data class HomeExamDeliveryDto(
    @SerialName("delivery_id") val deliveryId: String,
    @SerialName("cert_id") val certId: String,
    @SerialName("holder_full_name") val holderFullName: String = "",
    @SerialName("holder_cedula") val holderCedula: String = "",
    @SerialName("city") val city: String,
    @SerialName("address") val address: String,
    @SerialName("whatsapp_number") val whatsappNumber: String,
    @SerialName("fee_usd") val feeUsd: Int = 15,
    @SerialName("fee_ves") val feeVes: Double = 900.0,
    @SerialName("paid") val paid: Boolean = true,
    @SerialName("status") val status: String = "SCHEDULED_PENDING",
)

fun HomeExamDeliveryDto.toDomain(): HomeExamDelivery =
    HomeExamDelivery(
        deliveryId = deliveryId,
        certId = certId,
        holderFullName = holderFullName,
        holderCedula = holderCedula,
        city = city,
        address = address,
        whatsappNumber = whatsappNumber,
        feeUsd = feeUsd,
        feeVes = feeVes,
        paid = paid,
        status = status,
    )

fun TriageRequest.toReserveRpcRequest(idempotencyKey: String): ReserveCertificateRpcRequestDto =
    ReserveCertificateRpcRequestDto(
        fullName = fullName,
        cedula = cedula,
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
        holderFullName = holderFullName,
        holderCedula = holderCedula,
        certificateGrade = certificateGrade,
        issuedAtEpochMs = issuedAtEpochMs,
        entitlementExpiresAtEpochMs = entitlementExpiresAtEpochMs,
        physicalClaimedAtEpochMs = physicalClaimedAtEpochMs,
        officeAddress = officeAddress,
        pickupInstructions = pickupInstructions,
        pickupCode = if (parsedStatus == CertificateStatus.ACTIVE_TEMP) pickupCode else null,
        passToken = if (isOwned) passToken else null,
    )
}
