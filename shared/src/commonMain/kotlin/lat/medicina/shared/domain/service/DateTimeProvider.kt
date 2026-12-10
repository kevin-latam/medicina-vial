package lat.medicina.shared.domain.service

import lat.medicina.shared.domain.model.CalendarDate

interface DateTimeProvider {
    fun today(): CalendarDate
    fun nowEpochMs(): Long
}

expect fun currentEpochMillis(): Long
expect fun currentLocalCalendarDate(): CalendarDate

class SystemDateTimeProvider : DateTimeProvider {
    override fun today(): CalendarDate = currentLocalCalendarDate()
    override fun nowEpochMs(): Long = currentEpochMillis()
}
