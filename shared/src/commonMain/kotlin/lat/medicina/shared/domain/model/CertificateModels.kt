package lat.medicina.shared.domain.model

import kotlinx.serialization.Serializable

private const val MIN_YEAR = 1900
private const val MAX_YEAR = 2100
private const val MIN_MONTH = 1
private const val MAX_MONTH = 12
private const val MIN_DAY = 1
private const val ISO_PARTS_COUNT = 3
private const val YEAR_PAD_LENGTH = 4
private const val TWO_DIGIT_PAD = 2
private const val FEBRUARY = 2
private const val APRIL = 4
private const val JUNE = 6
private const val SEPTEMBER = 9
private const val NOVEMBER = 11
private const val DAYS_FEB_COMMON = 28
private const val DAYS_FEB_LEAP = 29
private const val DAYS_SHORT_MONTH = 30
private const val DAYS_LONG_MONTH = 31
private const val LEAP_DIV_4 = 4
private const val LEAP_DIV_100 = 100
private const val LEAP_DIV_400 = 400
private const val MIN_CEDULA_DIGITS = 5
private const val MAX_CEDULA_DIGITS = 9
private const val THOUSANDS_GROUP = 3
private const val MS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60L
private const val MINUTES_PER_HOUR = 60L
private const val HOURS_PER_DAY = 24L
private const val MS_PER_DAY = 86_400_000L
private const val EPOCH_SHIFT_DAYS = 719_468L
private const val ERA_DAYS = 146_097L
private const val ERA_YEARS = 400L
private const val DAYS_4_YEARS = 1460L
private const val DAYS_100_YEARS = 36_524L
private const val DAYS_400_YEARS = 146_096L
private const val DAYS_PER_YEAR = 365L
private const val MONTH_FORMULA_MULT = 5L
private const val MONTH_FORMULA_ADD = 2L
private const val MONTH_FORMULA_DIV = 153L
private const val MARCH_OFFSET = 3L
private const val MONTHS_AFTER_DEC = 10L

@Serializable
enum class CedulaPrefix {
    V,
    E,
}

fun formatCedulaOrNull(prefix: CedulaPrefix, rawDigits: String): String? {
    val digits = rawDigits.filter { it.isDigit() }
    return if (digits.length !in MIN_CEDULA_DIGITS..MAX_CEDULA_DIGITS) {
        null
    } else {
        val grouped = digits.reversed().chunked(THOUSANDS_GROUP).joinToString(".").reversed()
        "${prefix.name} $grouped"
    }
}

fun formatEpochMsAsDdMmYyyy(epochMs: Long): String {
    val z = (epochMs / MS_PER_DAY) + EPOCH_SHIFT_DAYS
    val era = (if (z >= 0) z else z - ERA_DAYS + 1) / ERA_DAYS
    val doe = z - era * ERA_DAYS
    val yoe = (doe - doe / DAYS_4_YEARS + doe / DAYS_100_YEARS - doe / DAYS_400_YEARS) / DAYS_PER_YEAR
    val y = yoe + era * ERA_YEARS
    val doy = doe - (DAYS_PER_YEAR * yoe + yoe / LEAP_DIV_4 - yoe / LEAP_DIV_100)
    val mp = (MONTH_FORMULA_MULT * doy + MONTH_FORMULA_ADD) / MONTH_FORMULA_DIV
    val day = (doy - (MONTH_FORMULA_DIV * mp + MONTH_FORMULA_ADD) / MONTH_FORMULA_MULT + 1).toInt()
    val month = (mp + if (mp < MONTHS_AFTER_DEC) MARCH_OFFSET else -MONTHS_AFTER_DEC + 1).toInt()
    val year = (y + if (month <= FEBRUARY) 1 else 0).toInt()
    val dd = day.toString().padStart(TWO_DIGIT_PAD, '0')
    val mm = month.toString().padStart(TWO_DIGIT_PAD, '0')
    val yyyy = year.toString().padStart(YEAR_PAD_LENGTH, '0')
    return "$dd/$mm/$yyyy"
}

data class CountdownParts(
    val days: Long,
    val hours: Long,
    val minutes: Long,
    val seconds: Long,
    val isExpired: Boolean,
)

fun computeCountdownParts(expiresAtEpochMs: Long, nowEpochMs: Long): CountdownParts {
    val remainingMs = expiresAtEpochMs - nowEpochMs
    return if (remainingMs <= 0L) {
        CountdownParts(days = 0L, hours = 0L, minutes = 0L, seconds = 0L, isExpired = true)
    } else {
        val totalSeconds = remainingMs / MS_PER_SECOND
        val seconds = totalSeconds % SECONDS_PER_MINUTE
        val totalMinutes = totalSeconds / SECONDS_PER_MINUTE
        val minutes = totalMinutes % MINUTES_PER_HOUR
        val totalHours = totalMinutes / MINUTES_PER_HOUR
        val hours = totalHours % HOURS_PER_DAY
        val days = totalHours / HOURS_PER_DAY
        CountdownParts(days = days, hours = hours, minutes = minutes, seconds = seconds, isExpired = false)
    }
}

fun formatRemainingCountdown(expiresAtEpochMs: Long, nowEpochMs: Long): String {
    val parts = computeCountdownParts(expiresAtEpochMs, nowEpochMs)
    return if (parts.isExpired) {
        "VENCIDO"
    } else {
        val hh = parts.hours.toString().padStart(TWO_DIGIT_PAD, '0')
        val mm = parts.minutes.toString().padStart(TWO_DIGIT_PAD, '0')
        val ss = parts.seconds.toString().padStart(TWO_DIGIT_PAD, '0')
        "${parts.days}d ${hh}h ${mm}m ${ss}s"
    }
}

@Serializable
data class CalendarDate(
    val year: Int,
    val month: Int,
    val day: Int,
) : Comparable<CalendarDate> {

    init {
        require(year in MIN_YEAR..MAX_YEAR) { "Year out of range: $year" }
        require(month in MIN_MONTH..MAX_MONTH) { "Month out of range: $month" }
        val maxDay = daysInMonth(year, month)
        require(day in MIN_DAY..maxDay) { "Day out of range: $day for $year-$month" }
    }

    override fun compareTo(other: CalendarDate): Int = when {
        year != other.year -> year.compareTo(other.year)
        month != other.month -> month.compareTo(other.month)
        else -> day.compareTo(other.day)
    }

    fun toIsoString(): String {
        val y = year.toString().padStart(YEAR_PAD_LENGTH, '0')
        val m = month.toString().padStart(TWO_DIGIT_PAD, '0')
        val d = day.toString().padStart(TWO_DIGIT_PAD, '0')
        return "$y-$m-$d"
    }

    companion object {
        fun parseIsoOrNull(raw: String): CalendarDate? {
            val parts = raw.trim().split("-")
            val parsed = if (parts.size == ISO_PARTS_COUNT) {
                Triple(parts[0].toIntOrNull(), parts[1].toIntOrNull(), parts[2].toIntOrNull())
            } else {
                null
            }
            val year = parsed?.first
            val month = parsed?.second
            val day = parsed?.third
            val isValid = year != null && month != null && day != null &&
                year in MIN_YEAR..MAX_YEAR &&
                month in MIN_MONTH..MAX_MONTH &&
                day in MIN_DAY..daysInMonth(year, month)
            return if (isValid) CalendarDate(year = year, month = month, day = day) else null
        }

        private fun daysInMonth(year: Int, month: Int): Int = when (month) {
            APRIL, JUNE, SEPTEMBER, NOVEMBER -> DAYS_SHORT_MONTH
            FEBRUARY -> if (isLeapYear(year)) DAYS_FEB_LEAP else DAYS_FEB_COMMON
            else -> DAYS_LONG_MONTH
        }

        private fun isLeapYear(year: Int): Boolean =
            (year % LEAP_DIV_4 == 0 && year % LEAP_DIV_100 != 0) || (year % LEAP_DIV_400 == 0)
    }
}

@Serializable
enum class CertificateStatus {
    AVAILABLE,
    RESERVED,
    ACTIVE_TEMP,
    PHYSICAL_CLAIMED,
    VOID,
    EXPIRED,
}

@Serializable
enum class BiologicalSex {
    FEMALE,
    MALE,
}

@Serializable
enum class BloodType(val labelEs: String) {
    NONE("Ninguno / No sabe"),
    O_POS("O+"),
    O_NEG("O-"),
    A_POS("A+"),
    A_NEG("A-"),
    B_POS("B+"),
    B_NEG("B-"),
    AB_POS("AB+"),
    AB_NEG("AB-"),
}

/**
 * The grade of the certificate being issued, as it appears on the physical document.
 *
 * This is the grade of the *licence* (the driving certificate the holder applies for), not the
 * holder's school grade: the server stores it on the certificate row and clamps it to 1..5.
 */
@Suppress("MagicNumber")
@Serializable
enum class CertificateGrade(val number: Int, val shortLabel: String) {
    GRADE_1(1, "1°"),
    GRADE_2(2, "2°"),
    GRADE_3(3, "3°"),
    GRADE_4(4, "4°"),
    GRADE_5(5, "5°"),
    ;

    /** Label shown on the certificate, e.g. "Grado 3". */
    val labelEs: String get() = "Grado $number"
}

@Serializable
data class TriageRequest(
    val dateOfBirth: CalendarDate,
    val sex: BiologicalSex,
    val fullName: String = "",
    val cedula: String = "",
    val answers: Map<String, String> = emptyMap(),
)

sealed interface RuleOutcome {
    data object Allowed : RuleOutcome
    data class Rejected(val ruleId: String, val messageEs: String) : RuleOutcome
}

@Serializable
data class CertificateEntitlement(
    val certId: String,
    val status: CertificateStatus,
    val holderFullName: String = "",
    val holderCedula: String = "",
    val certificateGrade: Int = 3,
    val issuedAtEpochMs: Long?,
    val entitlementExpiresAtEpochMs: Long?,
    val physicalClaimedAtEpochMs: Long?,
    val officeAddress: String,
    val pickupInstructions: String,
    val pickupCode: String?,
    val passToken: String?,
)

@Serializable
data class CertificateReservation(
    val certId: String,
    val paymentIntentId: String,
    val idempotencyKey: String,
    val lockExpiresAtEpochMs: Long,
)

@Serializable
data class PhysicalClaimReceipt(
    val certId: String,
    val physicalClaimedAtEpochMs: Long,
    val claimedByStaffId: String,
)

@Serializable
data class CertificateVerificationResult(
    val valid: Boolean,
    val status: String,
    val certRef: String? = null,
    val holderFullName: String? = null,
    val holderCedula: String? = null,
    val issuedAtEpochMs: Long? = null,
    val entitlementExpiresAtEpochMs: Long? = null,
    val officeAddress: String? = null,
)

private const val DEFAULT_BASE_VES = 1200.0
private const val DEFAULT_DELIVERY_VES = 900.0
private const val CENTS_FACTOR = 100.0
private const val CENTS_MOD = 100L

fun formatVes(amount: Double): String {
    val totalCents = kotlin.math.round(amount * CENTS_FACTOR).toLong()
    val whole = totalCents / CENTS_MOD
    val cents = (totalCents % CENTS_MOD).toString().padStart(TWO_DIGIT_PAD, '0')
    val grouped = whole.toString().reversed().chunked(THOUSANDS_GROUP).joinToString(".").reversed()
    return "Bs. $grouped,$cents"
}

@Serializable
data class ServicePricing(
    val baseAmountVes: Double = DEFAULT_BASE_VES,
    val deliveryAmountVes: Double = DEFAULT_DELIVERY_VES,
)

@Serializable
data class HomeExamDelivery(
    val deliveryId: String,
    val certId: String,
    val holderFullName: String = "",
    val holderCedula: String = "",
    val city: String,
    val address: String,
    val whatsappNumber: String,
    val feeUsd: Int = 15,
    val feeVes: Double = DEFAULT_DELIVERY_VES,
    val paid: Boolean = true,
    val status: String = "SCHEDULED_PENDING",
)
