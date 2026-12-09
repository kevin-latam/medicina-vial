package lat.medicina.shared.domain.service

import java.util.Calendar
import lat.medicina.shared.domain.model.CalendarDate

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

actual fun currentLocalCalendarDate(): CalendarDate {
    val calendar = Calendar.getInstance()
    return CalendarDate(
        year = calendar.get(Calendar.YEAR),
        month = calendar.get(Calendar.MONTH) + 1,
        day = calendar.get(Calendar.DAY_OF_MONTH),
    )
}
