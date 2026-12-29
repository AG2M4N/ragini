package ragini.core

import java.io.IOException
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Needs no server. */
class OfflineTest {
    // ── Formatters ──────────────────────────────────────────────────────────

    @Test
    fun rupeesUsesIndianGrouping() {
        assertEquals("Rs.0", rupees(0))
        assertEquals("Rs.999", rupees(999))
        assertEquals("Rs.1,000", rupees(1_000))
        assertEquals("Rs.99,999", rupees(99_999.0))
        assertEquals("Rs.1,23,456", rupees(123_456))
        assertEquals("Rs.1,23,45,678", rupees(12_345_678))
        assertEquals("Rs.412.5", rupees(412.50))
        assertEquals("Rs.1,234.57", rupees(1234.57))
        assertEquals("-Rs.1,500", rupees(-1_500))
        assertEquals("—", rupees(null))
    }

    @Test
    fun paidStatus() {
        assertTrue(isPaid("** PAID **"))
        assertTrue(isPaid("paid"))
        assertFalse(isPaid("DUE: Rs.700"))
        assertFalse(isPaid(""))
        assertFalse(isPaid(null))
    }

    @Test
    fun isoDateReordersSlashDates() {
        assertEquals("2026-06-05", isoDate("05/06/2026"))
        assertEquals("yesterday", isoDate("yesterday"))
        assertEquals("", isoDate(null))
    }

    @Test
    fun relativeTimeSteps() {
        val then = "2026-06-05 10:00:00"
        val start = parseTimestamp(then)!!
        fun after(seconds: Long) = relativeTime(then, start + seconds * 1000)
        assertEquals("5s ago", after(5))
        assertEquals("1m ago", after(60))
        assertEquals("59m ago", after(3_599))
        assertEquals("2h ago", after(7_200))
        assertEquals("3d ago", after(3 * 86_400 + 5))
        // The phone's clock may run slightly behind the server's.
        assertEquals("0s ago", after(-30))
        assertEquals("", relativeTime(null))
        assertEquals("soon", relativeTime("soon"))
    }

    @Test
    fun timestampsWithAndWithoutZone() {
        assertEquals(0L, parseTimestamp("1970-01-01T00:00:00Z"))
        assertEquals(0L, parseTimestamp("1970-01-01T05:30:00.123456+05:30"))
        assertNull(parseTimestamp("2026-13-01 00:00:00"))
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            assertEquals(0L, parseTimestamp("1970-01-01 05:30:00"))
        } finally {
            TimeZone.setDefault(before)
        }
    }

    // ── JSON ────────────────────────────────────────────────────────────────

    @Test
    fun flagsMayBeNumbersOrBooleans() {
        fun flag(json: String) =
            RaginiJson.decodeFromString(RecordSummary.serializer(), """{"id":1,"report_ready":$json}""")
                .reportReady
        assertTrue(flag("1"))
        assertTrue(flag("true"))
        assertFalse(flag("0"))
        assertFalse(flag("false"))
        assertFalse(flag("null"))
    }

    @Test
    fun detailToleratesOddAndMissingValues() {
        val detail = RaginiJson.decodeFromString(
            RecordDetail.serializer(),
            """{"id":3,"serial_no":42,"age":null,"total_charged":400,"discount":12.5,
               "tests":[{"sr":"1","name":"CBC","charge":400,"sub_items":null}],
               "report_ready":true,"_version":2,"brand_new_field":{}}""",
        )
        assertEquals("42", detail.serialNo)
        assertNull(detail.age)
        assertEquals(400.0, detail.totalCharged!!, 0.0)
        assertEquals(12.5, detail.discount!!, 0.0)
        assertEquals(emptyList<String>(), detail.tests.single().subItems)
        assertTrue(detail.reportReady)
        assertEquals(2, detail.version)
    }

    @Test
    fun userSurvivesStorage() {
        val user = User(7, "asha", UserRole.OWNER, "Asha", "2026-06-05 10:00:00")
        val json = RaginiJson.encodeToString(User.serializer(), user)
        assertEquals(user, RaginiJson.decodeFromString(User.serializer(), json))
    }

    @Test
    fun unsetFieldsAreNotSent() {
        val json = RaginiJson.encodeToString(ContactUpdate.serializer(), ContactUpdate("98"))
        assertEquals("""{"phone_number":"98"}""", json)
    }

    @Test
    fun configAndTailnetStatusParse() {
        val config = ServerConfig.parse("""{"lanBaseUrl":"http://a:1","tailnetBaseUrl":"http://b:2"}""")
        assertEquals(ServerConfig("http://a:1", "http://b:2"), config)
        val status = TailnetStatus.parse(
            """{"state":"NeedsLogin","authUrl":"https://x","health":["a"],"error":""}""",
        )
        assertEquals("NeedsLogin", status.state)
        assertEquals("https://x", status.authUrl)
    }

    // ── What a phone keeps on disk ──────────────────────────────────────────

    private val unpaid = listOf(
        RecordSummary(
            id = 41,
            patientId = "RDC-77",
            patientName = "Asha Rao",
            date = "05/03/2026",
            balance = 300.0,
            phoneNumber = "9000000001",
        ),
        RecordSummary(id = 42, patientName = "Ravi", date = "05/03/2026", balance = 200.5),
        RecordSummary(id = 43, patientName = "Mira", date = "04/03/2026", balance = 100.0),
        // The date comes from the slip, so anything may end up in it.
        RecordSummary(id = 44, patientName = "Mira", date = "Mira 4 March", balance = 50.0),
    )

    @Test
    fun duesAreReducedToTotalsPerDay() {
        assertEquals(
            listOf(
                DayDues("", 50.0, 1),
                DayDues("2026-03-04", 100.0, 1),
                DayDues("2026-03-05", 500.5, 2),
            ),
            duesByDay(unpaid),
        )
        assertEquals(emptyList<DayDues>(), duesByDay(emptyList()))
    }

    @Test
    fun savedFiguresHoldNoPatientDetails() {
        val saved = SavedFigures(
            format = SavedFigures.FORMAT,
            userId = 7,
            stats = Stats(
                totalRecords = 9,
                revenueSeries = listOf(RevenuePoint("2026-03-05", 900.0, 3)),
            ),
            statsAt = 1_000,
            dues = UnpaidTotals(Stats(totalDue = 650.5, dueCount = 4), duesByDay(unpaid), now = 2_000),
            duesAt = 2_000,
        )
        val json = saved.toJson()
        assertEquals(saved, SavedFigures.parse(json))
        for (secret in listOf("Asha", "Ravi", "Mira", "RDC", "9000000001", "41")) {
            assertFalse("$secret is in $json", json.contains(secret))
        }
    }

    @Test
    fun unpaidRecordsAreCountedAgainOnlyWhenNeeded() {
        val stats = Stats(totalRecords = 9, totalDue = 650.5, dueCount = 4)
        val known = UnpaidTotals(stats, duesByDay(unpaid), now = 1_000)
        assertFalse(known.isOutdated(stats, now = 60_000))
        assertTrue(known.isOutdated(stats.copy(totalDue = 600.0), now = 60_000))
        assertTrue(known.isOutdated(stats.copy(totalRecords = 10), now = 60_000))
        assertTrue(known.isOutdated(stats, now = 4_000_000))
    }

    @Test
    fun unreadableSavedFiguresAreIgnored() {
        assertNull(SavedFigures.parse(""))
        assertNull(SavedFigures.parse("not json"))
        assertNull(SavedFigures.parse("""{"stats":{}}"""))
        assertNull(SavedFigures.parse("""{"format":99,"user_id":7}"""))
        assertNull(SavedFigures.parse("""{"format":1,"user_id":7,"dues":"oops"}"""))
    }

    // ── Errors and addresses ────────────────────────────────────────────────

    @Test
    fun errorDetailShapes() {
        assertEquals("Nope", apiException(400, """{"detail":"Nope"}""").message)
        assertEquals("Hi", apiException(409, """{"detail":{"code":"c","message":"Hi"}}""").message)
        assertEquals(
            "password: too short\nbad body",
            apiException(
                422,
                """{"detail":[{"loc":["body","password"],"msg":"too short"},
                   {"loc":["body"],"msg":"bad body"}]}""",
            ).message,
        )
        assertEquals("HTTP 502", apiException(502, "<html>").message)
        assertEquals("HTTP 500", apiException(500, "").message)
    }

    @Test
    fun addressesAreEscaped() {
        assertEquals("", queryString("a" to null))
        assertEquals("?a=x+%26y&n=5", queryString("a" to "x &y", "b" to null, "n" to 5))
        assertEquals("front%20desk%2F1", pathSegment("front desk/1"))
    }

    @Test
    fun unreachableServerIsAnIoException() = runBlocking {
        val nowhere = "http://127.0.0.1:1"
        assertFalse(probeServer(ApiClient.defaultHttpClient(), nowhere))
        assertFalse(probeServer(ApiClient.defaultHttpClient(), "not a url"))
        val session = Session(InMemoryTokenStore(), { nowhere })
        try {
            session.login("a", "b")
            fail("There is no server there")
        } catch (e: IOException) {
            assertTrue(e.userMessage().startsWith("Could not reach"))
        }
    }
}
