package lat.medicina.shared.domain.service

import lat.medicina.shared.domain.model.CalendarDate

private fun jsNowEpochMs(): Double = js("Date.now()")
private fun jsCurrentYear(): Int = js("new Date().getFullYear()")
private fun jsCurrentMonth(): Int = js("new Date().getMonth() + 1")
private fun jsCurrentDay(): Int = js("new Date().getDate()")

actual fun currentEpochMillis(): Long = jsNowEpochMs().toLong()

actual fun currentLocalCalendarDate(): CalendarDate = CalendarDate(
    year = jsCurrentYear(),
    month = jsCurrentMonth(),
    day = jsCurrentDay(),
)
