package ragini.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What Home shows without a connection, and the only thing from the server that
// a phone may keep on disk. No names, patient ids, phone numbers or records.

/** What is still owed for the bookings of one day. */
@Serializable
data class DayDues(
    /** YYYY-MM-DD, or "" for bookings without a usable date. */
    val date: String,
    val amount: Double,
    val count: Int,
)

private val ISO_DAY = Regex("""^\d{4}-\d{2}-\d{2}$""")

/** Reduces unpaid records to what they come to per booking date, oldest first. */
fun duesByDay(records: List<RecordSummary>): List<DayDues> = records
    // The date is read from the booking slip and could be any text, so only
    // real dates get through.
    .groupBy { record -> isoDate(record.date).takeIf { ISO_DAY.matches(it) }.orEmpty() }
    .map { (date, unpaid) -> DayDues(date, unpaid.sumOf { it.balance }, unpaid.size) }
    .sortedBy { it.date }

/** The Home figures as stored on the phone, with whose they are and when they were fetched. */
@Serializable
data class SavedFigures(
    val format: Int,
    @SerialName("user_id") val userId: Int,
    val stats: Stats? = null,
    /** Milliseconds since 1970, like [duesAt]. */
    @SerialName("stats_at") val statsAt: Long = 0,
    val dues: List<DayDues>? = null,
    @SerialName("dues_at") val duesAt: Long = 0,
) {
    fun toJson(): String = RaginiJson.encodeToString(SavedFigures.serializer(), this)

    companion object {
        /** Raise it when an older file would be misread. */
        const val FORMAT = 1

        /** Null for anything this version did not write: it is only a copy, so it is dropped. */
        fun parse(json: String): SavedFigures? = try {
            RaginiJson.decodeFromString(SavedFigures.serializer(), json)
                .takeIf { it.format == FORMAT }
        } catch (e: IllegalArgumentException) { // includes SerializationException
            null
        }
    }
}
