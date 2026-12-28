package ragini.core

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Digits grouped the Indian way (1,23,456), with up to three decimals. */
fun indianNumber(value: Number): String {
    val thousandths = (abs(value.toDouble()) * 1000).roundToLong()
    val whole = (thousandths / 1000).toString()
    val fraction = (thousandths % 1000).toString().padStart(3, '0').trimEnd('0')

    val lastThree = whole.takeLast(3)
    val rest = whole.dropLast(3)
    val grouped = if (rest.isEmpty()) {
        lastThree
    } else {
        // Pairs, counted from the right.
        rest.reversed().chunked(2).joinToString(",").reversed() + "," + lastThree
    }
    val sign = if (value.toDouble() < 0 && thousandths != 0L) "-" else ""
    return sign + grouped + if (fraction.isEmpty()) "" else ".$fraction"
}

/** "Rs.1,23,456", or a dash when there is no value. */
fun rupees(value: Number?): String {
    if (value == null) return "—"
    val text = indianNumber(value)
    return if (text.startsWith("-")) "-Rs." + text.drop(1) else "Rs.$text"
}

fun isPaid(paidStatus: String?): Boolean =
    paidStatus != null && paidStatus.uppercase(Locale.ROOT).contains("PAID")

private val SLASH_DATE = Regex("""^(\d{2})/(\d{2})/(\d{4})$""")

/** "DD/MM/YYYY" → "YYYY-MM-DD", for sorting. Anything else is returned as is. */
fun isoDate(date: String?): String {
    if (date.isNullOrEmpty()) return ""
    val match = SLASH_DATE.find(date) ?: return date
    val (day, month, year) = match.destructured
    return "$year-$month-$day"
}

/** "5m ago" from a server timestamp. Text that is not a time is returned as is. */
fun relativeTime(iso: String?, nowMillis: Long = System.currentTimeMillis()): String {
    if (iso.isNullOrEmpty()) return ""
    val then = parseTimestamp(iso) ?: return iso
    val seconds = floor((nowMillis - then) / 1000.0).toLong().coerceAtLeast(0)
    return when {
        seconds < 60 -> "${seconds}s ago"
        seconds < 3_600 -> "${seconds / 60}m ago"
        seconds < 86_400 -> "${seconds / 3_600}h ago"
        else -> "${seconds / 86_400}d ago"
    }
}

private val TIMESTAMP = Regex(
    """^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?)?(Z|[+-]\d{2}:?\d{2})?$""",
)

/**
 * Milliseconds since 1970 for "YYYY-MM-DD HH:MM:SS" (or with a T). Times
 * without a zone are in the phone's own time zone, like the clinic's clock.
 * Not java.time, which needs Android 8.
 */
fun parseTimestamp(text: String): Long? {
    val match = TIMESTAMP.find(text.trim()) ?: return null
    val parts = match.groupValues
    val zoneText = parts[7]
    val zone = when {
        zoneText.isEmpty() -> TimeZone.getDefault()
        zoneText == "Z" -> TimeZone.getTimeZone("UTC")
        else -> TimeZone.getTimeZone("GMT$zoneText")
    }
    val calendar = GregorianCalendar(zone, Locale.ROOT)
    calendar.clear()
    calendar.isLenient = false
    calendar.set(Calendar.YEAR, parts[1].toInt())
    calendar.set(Calendar.MONTH, parts[2].toInt() - 1)
    calendar.set(Calendar.DAY_OF_MONTH, parts[3].toInt())
    calendar.set(Calendar.HOUR_OF_DAY, parts[4].ifEmpty { "0" }.toInt())
    calendar.set(Calendar.MINUTE, parts[5].ifEmpty { "0" }.toInt())
    calendar.set(Calendar.SECOND, parts[6].ifEmpty { "0" }.toInt())
    return try {
        calendar.timeInMillis
    } catch (e: IllegalArgumentException) { // e.g. month 13
        null
    }
}
