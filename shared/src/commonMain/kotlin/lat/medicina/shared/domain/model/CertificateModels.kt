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
data class TriageRequest(
    val dateOfBirth: CalendarDate,
    val sex: BiologicalSex,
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
