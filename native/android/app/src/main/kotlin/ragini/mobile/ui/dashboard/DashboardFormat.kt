package ragini.mobile.ui.dashboard

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong
import ragini.core.indianNumber

private val HONORIFIC = Regex("""^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*""", RegexOption.IGNORE_CASE)

/** "Dr. Asha Rao" → "Asha"; empty when there is no name. */
internal fun firstName(fullName: String?): String =
    HONORIFIC.replace(fullName.orEmpty(), "").substringBefore(" ")

internal fun rupeeSign(amount: Number): String = "₹" + indianNumber(amount)

/** Like [rupeeSign], but from a lakh up as "₹1.2L". */
internal fun shortRupees(amount: Number): String {
    val value = amount.toDouble()
    return if (abs(value) >= 100_000) {
        "₹" + String.format(Locale.US, "%.1fL", value / 100_000)
    } else {
        rupeeSign(amount)
    }
}

/** "Today, Tuesday 29 December" */
internal fun todayLabel(now: Date = Date()): String =
    "Today, " + SimpleDateFormat("EEEE d MMMM", Locale.UK).format(now)

/** "2026-12", the start of this month's ISO dates. */
internal fun isoMonth(now: Date = Date()): String = SimpleDateFormat("yyyy-MM", Locale.US).format(now)

/** For chart scales: "₹950", "₹1.2k", "₹15k", "₹1.2L". */
internal fun compactRupees(amount: Double): String = when {
    amount < 1_000 -> rupeeSign(amount.roundToLong())
    amount < 100_000 -> "₹" + oneDecimal(amount / 1_000) + "k"
    else -> "₹" + oneDecimal(amount / 100_000) + "L"
}

private fun oneDecimal(value: Double): String =
    String.format(Locale.US, "%.1f", value).removeSuffix(".0")

private val INDIAN_ENGLISH = Locale.forLanguageTag("en-IN")

/** "2026-12-29" → "Tue, 29 Dec" */
internal fun dayLabel(isoDate: String?): String = formatDay(isoDate, "EEE, d MMM") ?: "Revenue"

/** "2026-12-29" → "29 Dec" */
internal fun shortDate(isoDate: String): String = formatDay(isoDate, "d MMM") ?: isoDate

/** "2026-12-29" → "T" */
internal fun weekdayLetter(isoDate: String): String = formatDay(isoDate, "EEE").orEmpty().take(1)

private fun formatDay(isoDate: String?, pattern: String): String? {
    val parts = isoDate?.split("-")?.map { it.toIntOrNull() ?: 1 }
    if (parts == null || parts.size < 3) return null
    val day = GregorianCalendar(parts[0], Calendar.JANUARY + parts[1] - 1, parts[2])
    return SimpleDateFormat(pattern, INDIAN_ENGLISH).format(day.time)
}

/** "2026-12-05" → "5" */
internal fun dayOfMonth(isoDate: String): String =
    (isoDate.split("-").getOrNull(2)?.toIntOrNull() ?: 0).toString()
