package ragini.mobile.ui.records

import androidx.compose.runtime.snapshotFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import ragini.core.RecordSummary
import ragini.core.indianNumber
import ragini.mobile.ui.common.LoadState

// Helpers shared by the records list and the record screen.

/** "₹1,23,456"; no value counts as nothing charged. */
internal fun money(value: Double?): String = "₹" + indianNumber(value ?: 0.0)

/** Null for "" too: the server stores a cleared text field as "". */
internal fun String?.orDash(): String = if (isNullOrBlank()) "—" else this

/** Reloads and returns when the new value, or an error, is there. */
internal suspend fun LoadState<*>.refreshAndWait() {
    refresh()
    snapshotFlow { refreshing }.first { !it }
}

/** Days as the records list shows and sends them. A day is its local midnight. */
internal object RecordDays {
    private val indian = Locale.forLanguageTag("en-IN")

    fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun plusDays(day: Long, days: Int): Long = startOfDay(
        Calendar.getInstance().apply {
            timeInMillis = day
            add(Calendar.DAY_OF_MONTH, days)
        }.timeInMillis,
    )

    /** DD/MM/YYYY, what the server filters by. */
    fun api(day: Long): String = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(day)

    /** "5 Mar" */
    fun short(day: Long): String = SimpleDateFormat("d MMM", indian).format(day)

    /** "Today, 5 Mar", "Yesterday, 4 Mar", "Tue, 3 Mar" */
    fun stepperLabel(day: Long, today: Long): String = when (day) {
        today -> "Today, ${short(day)}"
        plusDays(today, -1) -> "Yesterday, ${short(day)}"
        else -> SimpleDateFormat("EEE, d MMM", indian).format(day)
    }

    // The date picker works with midnight UTC of the day it shows.

    fun toPicker(day: Long): Long = sameDate(day, TimeZone.getDefault(), TimeZone.getTimeZone("UTC"))

    fun fromPicker(millis: Long): Long =
        sameDate(millis, TimeZone.getTimeZone("UTC"), TimeZone.getDefault())

    private fun sameDate(millis: Long, from: TimeZone, to: TimeZone): Long {
        val source = Calendar.getInstance(from).apply { timeInMillis = millis }
        return Calendar.getInstance(to).apply {
            clear()
            set(
                source.get(Calendar.YEAR),
                source.get(Calendar.MONTH),
                source.get(Calendar.DAY_OF_MONTH),
            )
        }.timeInMillis
    }
}

/** The number a serial starts with; serials without one sort last. */
internal fun serialSortValue(serial: String?): Long =
    serial.orEmpty().trim().takeWhile { it in '0'..'9' }.toLongOrNull() ?: Long.MIN_VALUE

/**
 * Gaps in one day's serial numbers. Each thousand (0–999, 1xxx, 2xxx, …) is a
 * series of its own, so going from 26 to 2001 is not a gap.
 */
internal fun missingSerials(records: List<RecordSummary>): List<Long> = records
    .map { it.serialNo.orEmpty().trim() }
    .filter { serial -> serial.isNotEmpty() && serial.all { it in '0'..'9' } }
    .mapNotNull { it.toLongOrNull() }
    .groupBy { it / 1000 }
    .values
    .flatMap { band ->
        val present = band.toSet()
        (band.min()..band.max()).filter { it !in present }
    }
    .sorted()
