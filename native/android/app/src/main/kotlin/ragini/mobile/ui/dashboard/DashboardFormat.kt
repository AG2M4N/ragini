package ragini.mobile.ui.dashboard

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.roundToLong
import ragini.core.RevenuePoint
import ragini.core.indianNumber

private val HONORIFIC = Regex("""^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*""", RegexOption.IGNORE_CASE)

/** "Dr. Asha Rao" → "Asha"; empty when there is no name. */
internal fun firstName(fullName: String?): String =
    HONORIFIC.replace(fullName.orEmpty(), "").substringBefore(" ")

/** "₹1,23,456", always the full amount, in whole rupees. */
internal fun rupeeSign(amount: Number): String =
    "₹" + indianNumber(amount.toDouble().roundToLong())

/** "Today, Tuesday 29 December" */
internal fun todayLabel(now: Date = Date()): String =
    "Today, " + SimpleDateFormat("EEEE d MMMM", Locale.UK).format(now)

/** "2026-12", the start of this month's ISO dates. */
internal fun isoMonth(now: Date = Date()): String = SimpleDateFormat("yyyy-MM", Locale.US).format(now)

/** "December" for "2026-12". */
internal fun monthName(isoMonth: String): String {
    val parts = isoMonth.split("-").map { it.toIntOrNull() ?: 1 }
    val first = GregorianCalendar(parts[0], Calendar.JANUARY + (parts.getOrElse(1) { 1 }) - 1, 1)
    return SimpleDateFormat("MMMM", Locale.UK).format(first.time)
}

/** When figures were fetched: "10:42 am", or "28 Dec, 6:10 pm" on another day than [today]. */
internal fun fetchedLabel(fetchedAt: Long, today: String): String {
    val then = Date(fetchedAt)
    val time = SimpleDateFormat("h:mm a", Locale.US).format(then).lowercase(Locale.US)
    if (SimpleDateFormat("yyyy-MM-dd", Locale.US).format(then) == today) return time
    return SimpleDateFormat("d MMM", INDIAN_ENGLISH).format(then) + ", " + time
}

/**
 * The one short form, only for inside a chart, where there is no room for the
 * full amount: "0", "950", "2.6k", "15k", "1.2L".
 */
internal fun shortAmount(amount: Double): String = when {
    amount < 999.5 -> indianNumber(amount.roundToLong())
    // 99,960 would become "100k".
    amount < 99_950 -> oneDecimal(amount / 1_000) + "k"
    else -> oneDecimal(amount / 100_000) + "L"
}

private fun oneDecimal(value: Double): String =
    String.format(Locale.US, "%.1f", value).removeSuffix(".0")

private val INDIAN_ENGLISH = Locale.forLanguageTag("en-IN")

/** "2026-12-29" → "Tue, 29 Dec" */
internal fun dayLabel(isoDate: String?): String = formatDay(isoDate, "EEE, d MMM") ?: "Revenue"

/** "2026-12-29" → "29 Dec" */
internal fun shortDate(isoDate: String): String = formatDay(isoDate, "d MMM") ?: isoDate

/** "2026-12-29" → "Tue" */
internal fun weekday(isoDate: String): String = formatDay(isoDate, "EEE").orEmpty()

/** "23 – 29 Dec", or "28 Nov – 4 Dec" from one month to the next. */
internal fun dayRange(days: List<RevenuePoint>): String {
    val first = days.firstOrNull()?.date ?: return ""
    val last = days.last().date
    if (first == last) return shortDate(first)
    val sameMonth = first.take(7) == last.take(7)
    return "${if (sameMonth) dayOfMonth(first) else shortDate(first)} – ${shortDate(last)}"
}

private fun formatDay(isoDate: String?, pattern: String): String? {
    val parts = isoDate?.split("-")?.map { it.toIntOrNull() ?: 1 }
    if (parts == null || parts.size < 3) return null
    val day = GregorianCalendar(parts[0], Calendar.JANUARY + parts[1] - 1, parts[2])
    return SimpleDateFormat(pattern, INDIAN_ENGLISH).format(day.time)
}

/** "2026-12-05" → "5" */
internal fun dayOfMonth(isoDate: String): String =
    (isoDate.split("-").getOrNull(2)?.toIntOrNull() ?: 0).toString()
