@file:Suppress("TooManyFunctions")

package lat.medicina.shared.data.repository

import kotlinx.coroutines.delay
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.PhysicalClaimReceipt
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.repository.CertificateRepository
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.service.PassTokenVerifier

private const val INVENTORY_SIZE = 1000
private const val LOCK_TTL_MS = 15L * 60L * 1000L
private const val DEFAULT_ENTITLEMENT_TTL_MS = 30L * 24L * 60L * 60L * 1000L
private const val DEFAULT_SIMULATED_PAYMENT_DELAY_MS = 5_000L
private const val PICKUP_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val PICKUP_CODE_LENGTH = 6
private const val PICKUP_MIX_PRIME = 31
private const val DEFAULT_OFFICE_ADDRESS = "Oficina Medicina Vial · Av. Principal 120, Planta Baja"
private const val DEFAULT_PICKUP_INSTRUCTIONS =
    "Presenta este código en ventanilla con tu documento de identidad para retirar tu certificado físico asignado."

/**
 * Deterministic in-memory certificate inventory (A1..A1000) simulating the server-side
 * state machine for Wasm/Android previews and unit tests.
 */
class MockCertificateRepository(
    private val dateTimeProvider: DateTimeProvider,
    private val simulatedPaymentDelayMs: Long = DEFAULT_SIMULATED_PAYMENT_DELAY_MS,
    private val entitlementTtlMs: Long = DEFAULT_ENTITLEMENT_TTL_MS,
    private val failNextPayment: () -> Boolean = { false },
) : CertificateRepository {

    private data class InventoryRow(
        val certId: String,
        val serialIndex: Int,
        val serialNum: String,
        var status: CertificateStatus = CertificateStatus.AVAILABLE,
        var buyerKey: String? = null,
        var triageRequest: TriageRequest? = null,
        var lockExpiresAtEpochMs: Long? = null,
        var issuedAtEpochMs: Long? = null,
        var entitlementExpiresAtEpochMs: Long? = null,
        var physicalClaimedAtEpochMs: Long? = null,
        var claimedByStaffId: String? = null,
        var paymentIntentId: String? = null,
        var pickupCode: String? = null,
        var passToken: String? = null,
    ) {
        fun resetToAvailable() {
            status = CertificateStatus.AVAILABLE
            buyerKey = null
            triageRequest = null
            lockExpiresAtEpochMs = null
            issuedAtEpochMs = null
            entitlementExpiresAtEpochMs = null
            physicalClaimedAtEpochMs = null
            claimedByStaffId = null
            paymentIntentId = null
            pickupCode = null
            passToken = null
        }

        fun voidAndWipe() {
            resetToAvailable()
            status = CertificateStatus.VOID
        }

        fun toEntitlement(): CertificateEntitlement {
            val isOwned = status == CertificateStatus.ACTIVE_TEMP ||
                status == CertificateStatus.PHYSICAL_CLAIMED
            return CertificateEntitlement(
                certId = certId,
                status = status,
                holderFullName = triageRequest?.fullName.orEmpty(),
                holderCedula = triageRequest?.cedula.orEmpty(),
                certificateGrade = triageRequest?.answers?.get("certificate_grade")?.toIntOrNull() ?: 3,
                issuedAtEpochMs = issuedAtEpochMs,
                entitlementExpiresAtEpochMs = entitlementExpiresAtEpochMs,
                physicalClaimedAtEpochMs = physicalClaimedAtEpochMs,
                officeAddress = DEFAULT_OFFICE_ADDRESS,
                pickupInstructions = DEFAULT_PICKUP_INSTRUCTIONS,
                pickupCode = if (status == CertificateStatus.ACTIVE_TEMP) pickupCode else null,
                passToken = if (isOwned) passToken else null,
            )
        }
    }

    private val rows: MutableList<InventoryRow> = MutableList(INVENTORY_SIZE) { idx ->
        val serialIndex = idx + 1
        InventoryRow(
            certId = "cert-$serialIndex",
            serialIndex = serialIndex,
            serialNum = "A$serialIndex",
        )
    }

    private val reserveIdempotency = mutableMapOf<String, CertificateReservation>()
    private val deliveries = mutableMapOf<String, HomeExamDelivery>()

    override suspend fun findActiveForCurrentUser(
        accessToken: String,
    ): Result<CertificateEntitlement?> = findAllForCurrentUser(accessToken).map { it.firstOrNull() }

    override suspend fun findAllForCurrentUser(
        accessToken: String,
    ): Result<List<CertificateEntitlement>> = Result.success(
        rows
            .filter {
                it.buyerKey == accessToken &&
                    (it.status == CertificateStatus.ACTIVE_TEMP ||
                        it.status == CertificateStatus.PHYSICAL_CLAIMED)
            }
            .sortedByDescending { it.issuedAtEpochMs ?: 0L }
            .map { it.toEntitlement() },
    )

    override suspend fun reserve(
        accessToken: String,
        request: TriageRequest,
        idempotencyKey: String,
    ): Result<CertificateReservation> {
        val existing = reserveIdempotency[idempotencyKey]
        if (existing != null) return Result.success(existing)

        reapExpiredLocks()
        val nextAvailable = rows
            .filter { it.status == CertificateStatus.AVAILABLE }
            .minByOrNull { it.serialIndex }

        return if (nextAvailable == null) {
            Result.failure(IllegalStateException("No hay certificados disponibles en inventario"))
        } else {
            val now = dateTimeProvider.nowEpochMs()
            val lockExpiresAt = now + LOCK_TTL_MS
            val paymentIntentId = "pi-sim-${nextAvailable.serialIndex}-$now"
            nextAvailable.status = CertificateStatus.RESERVED
            nextAvailable.buyerKey = accessToken
            nextAvailable.triageRequest = request
            nextAvailable.lockExpiresAtEpochMs = lockExpiresAt
            nextAvailable.paymentIntentId = paymentIntentId

            val reservation = CertificateReservation(
                certId = nextAvailable.certId,
                paymentIntentId = paymentIntentId,
                idempotencyKey = idempotencyKey,
                lockExpiresAtEpochMs = lockExpiresAt,
            )
            reserveIdempotency[idempotencyKey] = reservation
            Result.success(reservation)
        }
    }

    override suspend fun awaitPaymentConfirmation(
        accessToken: String,
        certId: String,
        paymentIntentId: String,
    ): Result<CertificateEntitlement> {
        if (simulatedPaymentDelayMs > 0L) {
            delay(simulatedPaymentDelayMs)
        }
        val row = rows.firstOrNull { it.certId == certId && it.buyerKey == accessToken }
        return when {
            row == null -> Result.failure(IllegalStateException("Reserva no encontrada"))
            row.status == CertificateStatus.ACTIVE_TEMP && row.paymentIntentId == paymentIntentId ->
                Result.success(row.toEntitlement())
            failNextPayment() -> Result.failure(IllegalStateException("Pago rechazado en simulación"))
            row.status != CertificateStatus.RESERVED || row.paymentIntentId != paymentIntentId ->
                Result.failure(IllegalStateException("La reserva ya no está activa"))
            else -> Result.success(activateTemporaryCertificate(row))
        }
    }

    override suspend fun release(
        accessToken: String,
        certId: String,
        idempotencyKey: String,
    ): Result<Unit> {
        val row = rows.firstOrNull { it.certId == certId && it.buyerKey == accessToken }
        if (row != null && row.status == CertificateStatus.RESERVED) {
            row.resetToAvailable()
        }
        return Result.success(Unit)
    }

    override suspend fun verifyPassToken(
        passToken: String,
    ): Result<CertificateVerificationResult> {
        val now = dateTimeProvider.nowEpochMs()
        val row = rows.firstOrNull { it.passToken == passToken }
        return if (row == null) {
            Result.success(CertificateVerificationResult(valid = false, status = "NOT_FOUND"))
        } else {
            val owned = row.status == CertificateStatus.ACTIVE_TEMP ||
                row.status == CertificateStatus.PHYSICAL_CLAIMED
            val notExpired = (row.entitlementExpiresAtEpochMs ?: 0L) > now
            val valid = owned && notExpired
            Result.success(
                CertificateVerificationResult(
                    valid = valid,
                    status = if (owned && !notExpired) "EXPIRED" else row.status.name,
                    certRef = row.certId.take(PICKUP_CODE_LENGTH).uppercase(),
                    holderFullName = row.triageRequest?.fullName,
                    holderCedula = row.triageRequest?.cedula,
                    issuedAtEpochMs = row.issuedAtEpochMs,
                    entitlementExpiresAtEpochMs = row.entitlementExpiresAtEpochMs,
                    officeAddress = DEFAULT_OFFICE_ADDRESS,
                ),
            )
        }
    }

    override suspend fun findHomeExamDelivery(
        accessToken: String,
        certId: String,
    ): Result<HomeExamDelivery?> = Result.success(deliveries[certId])

    override suspend fun requestHomeExamDelivery(
        accessToken: String,
        certId: String,
        city: String,
        address: String,
        whatsappNumber: String,
    ): Result<HomeExamDelivery> {
        val row = rows.firstOrNull { it.certId == certId }
        val delivery = HomeExamDelivery(
            deliveryId = "del-$certId",
            certId = certId,
            holderFullName = row?.triageRequest?.fullName.orEmpty(),
            holderCedula = row?.triageRequest?.cedula.orEmpty(),
            city = city,
            address = address,
            whatsappNumber = whatsappNumber,
            feeUsd = 15,
            paid = true,
            status = "SCHEDULED_PENDING",
        )
        deliveries[certId] = delivery
        return Result.success(delivery)
    }

    override suspend fun deleteUserCertificate(
        accessToken: String,
        certId: String?,
    ): Result<Boolean> {
        val owned = rows.filter {
            it.buyerKey == accessToken && it.status != CertificateStatus.AVAILABLE
        }
        val target = if (certId != null) {
            owned.firstOrNull { it.certId == certId }
        } else {
            owned.maxByOrNull { it.issuedAtEpochMs ?: 0L }
        }
        if (target != null) {
            deliveries.remove(target.certId)
            if (target.status == CertificateStatus.RESERVED) {
                target.resetToAvailable()
            } else {
                target.voidAndWipe()
            }
        }
        return Result.success(target != null)
    }

    /** When non-null, [deleteAccount] returns this instead of wiping rows (failure-path tests). */
    var deleteAccountOverride: Result<Unit>? = null

    override suspend fun deleteAccount(userId: String, accessToken: String): Result<Unit> {
        deleteAccountOverride?.let { return it }
        rows.filter { it.buyerKey == accessToken }.forEach { row ->
            deliveries.remove(row.certId)
            if (row.status == CertificateStatus.RESERVED) {
                row.resetToAvailable()
            } else {
                row.voidAndWipe()
            }
        }
        return Result.success(Unit)
    }

    /**
     * Office-desk physical reclamation (staff-side operation, exposed here for domain tests).
     */
    fun claimPhysicalForStaff(
        pickupCode: String,
        staffId: String,
    ): Result<PhysicalClaimReceipt> {
        val now = dateTimeProvider.nowEpochMs()
        val row = rows.firstOrNull {
            it.pickupCode == pickupCode &&
                it.status == CertificateStatus.ACTIVE_TEMP &&
                (it.entitlementExpiresAtEpochMs ?: 0L) > now
        }
        return if (row == null) {
            Result.failure(IllegalStateException("Código inválido, vencido o ya retirado"))
        } else {
            row.status = CertificateStatus.PHYSICAL_CLAIMED
            row.physicalClaimedAtEpochMs = now
            row.claimedByStaffId = staffId
            Result.success(
                PhysicalClaimReceipt(
                    certId = row.certId,
                    physicalClaimedAtEpochMs = now,
                    claimedByStaffId = staffId,
                ),
            )
        }
    }

    fun reapExpiredLocks(): Int {
        val now = dateTimeProvider.nowEpochMs()
        var released = 0
        rows.forEach { row ->
            if (row.status == CertificateStatus.RESERVED &&
                (row.lockExpiresAtEpochMs ?: Long.MAX_VALUE) < now
            ) {
                row.resetToAvailable()
                released++
            }
        }
        return released
    }

    internal fun inspectStatusForTest(certId: String): CertificateStatus? =
        rows.firstOrNull { it.certId == certId }?.status

    internal fun inspectTriageRequestForTest(certId: String): TriageRequest? =
        rows.firstOrNull { it.certId == certId }?.triageRequest

    internal fun inspectSerialIndexForTest(certId: String): Int? =
        rows.firstOrNull { it.certId == certId }?.serialIndex

    private fun activateTemporaryCertificate(row: InventoryRow): CertificateEntitlement {
        val now = dateTimeProvider.nowEpochMs()
        val expiresAt = now + entitlementTtlMs
        row.status = CertificateStatus.ACTIVE_TEMP
        row.issuedAtEpochMs = now
        row.entitlementExpiresAtEpochMs = expiresAt
        row.pickupCode = generatePickupCode(row.serialIndex, now)
        row.passToken = PassTokenVerifier.mintScaffoldToken(
            certId = row.certId,
            expiresAtEpochMs = expiresAt,
        )
        return row.toEntitlement()
    }
}

private fun generatePickupCode(serialIndex: Int, seed: Long): String {
    var acc = (serialIndex.toLong() * PICKUP_MIX_PRIME) xor seed
    return buildString(PICKUP_CODE_LENGTH) {
        repeat(PICKUP_CODE_LENGTH) {
            val index = ((acc % PICKUP_CODE_ALPHABET.length) + PICKUP_CODE_ALPHABET.length) %
                PICKUP_CODE_ALPHABET.length
            append(PICKUP_CODE_ALPHABET[index.toInt()])
            acc = (acc / PICKUP_CODE_ALPHABET.length) + serialIndex + it
        }
    }
}
