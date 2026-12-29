package ragini.core

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Runs against the live test server; skipped when it is not running. */
class ApiTest {
    private lateinit var server: TestServerInfo

    @Before
    fun findServer() {
        server = TestServer.require()
    }

    private fun session(
        tokens: TokenStore = InMemoryTokenStore(),
        onExpired: () -> Unit = {},
    ) = Session(tokens, { server.baseUrl }, TestServer.http, onExpired)

    // force: an earlier test (or run) may have left the account signed in.
    private suspend fun ownerSession(tokens: TokenStore = InMemoryTokenStore()): Session =
        session(tokens).also { it.login(server.owner.username, server.owner.password, force = true) }

    private suspend fun expectApiError(status: Int, block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            assertEquals(status, e.status)
            assertTrue("The error has no message", e.message.isNotBlank())
            return e
        }
        fail("Expected HTTP $status, but the call succeeded")
        throw AssertionError()
    }

    @Test
    fun ownerSignsInAndReadsOwnProfile() = runBlocking {
        val session = ownerSession()
        assertTrue(session.isSignedIn)
        assertTrue(session.isOwner)
        assertFalse(session.hasRole(UserRole.STAFF))

        val me = session.refreshUser()
        assertEquals(server.owner.username, me.username)
        assertEquals(UserRole.OWNER, me.role)
        assertNotNull(me.lastLoginAt)
        assertEquals(me, session.user.value)
    }

    @Test
    fun wrongPasswordIsRejectedWithAMessage() = runBlocking {
        val session = session()
        val error = expectApiError(401) {
            session.login(server.owner.username, "definitely-not-the-password")
        }
        assertEquals("Invalid credentials", error.message)
        assertFalse(session.isSignedIn)
    }

    @Test
    fun secondSignInAsksFirstAndForceTakesOver() = runBlocking {
        val first = ownerSession()
        val second = session()
        val conflict = expectApiError(409) {
            second.login(server.owner.username, server.owner.password)
        }
        // The server sends an object here, not a string.
        assertTrue(conflict.message, conflict.message.contains("already signed in"))

        second.login(server.owner.username, server.owner.password, force = true)
        expectApiError(401) { first.api.stats.get() }
        assertFalse("The first device should be signed out", first.isSignedIn)
        assertTrue(second.api.stats.get().totalRecords > 0)
    }

    @Test
    fun signingOutEndsTheSessionOnTheServerToo() = runBlocking {
        val tokens = InMemoryTokenStore()
        val session = ownerSession(tokens)
        session.logout()
        assertFalse(session.isSignedIn)
        assertNull(tokens.accessToken)
        assertNull(tokens.refreshToken)

        // Without force: a 409 here would mean the server never heard about it.
        session.login(server.owner.username, server.owner.password, force = false)
        assertTrue(session.isSignedIn)
    }

    @Test
    fun recordListAndDetailMatchTheSeededValues() = runBlocking {
        val records = ownerSession().api.records
        val list = records.list(RecordsQuery(limit = 500))
        assertTrue(list.total >= server.records.size)

        for (seeded in server.records) {
            val row = list.records.single { it.id == seeded.id }
            assertEquals(seeded.patientName, row.patientName)
            assertEquals(seeded.patientId, row.patientId)
            assertEquals(seeded.date, row.date)
            assertEquals(seeded.totalCharged, row.totalCharged, 0.0)
            assertEquals(seeded.discount, row.discount, 0.0)
            assertEquals(seeded.balance, row.balance, 0.0)
            assertFalse(row.reportReady)

            val detail = records.detail(seeded.id)
            assertEquals(seeded.id, detail.id)
            assertEquals(seeded.patientName, detail.patientName)
            assertEquals(seeded.patientId, detail.patientId)
            assertEquals(seeded.totalCharged, detail.totalCharged!!, 0.0)
            assertEquals(seeded.discount, detail.discount!!, 0.0)
            assertEquals(seeded.balance, detail.balance!!, 0.0)
            assertTrue(detail.tests.isNotEmpty())
            assertEquals(seeded.totalCharged, detail.tests.sumOf { it.charge }, 0.0)
            assertFalse(detail.reportReady)
            records.history(seeded.id) // decodes
        }
    }

    @Test
    fun recordFiltersReachTheServer() = runBlocking {
        val records = ownerSession().api.records
        val seeded = server.records.first()

        // The space has to survive the query string.
        val found = records.list(RecordsQuery(search = seeded.patientName))
        assertEquals(listOf(seeded.id), found.records.map { it.id })

        val due = records.list(RecordsQuery(paidStatus = "due", limit = 500))
        // The test server also holds a month of other bookings, some unpaid.
        assertTrue(due.records.all { it.balance > 0 })
        assertTrue(
            due.records.map { it.id }.toSet()
                .containsAll(server.records.filter { it.balance > 0 }.map { it.id }),
        )

        val today = records.list(RecordsQuery(date = server.today, limit = 500))
        assertTrue(today.records.isNotEmpty())
        assertTrue(today.records.all { it.date == server.today })

        val page = records.list(RecordsQuery(limit = 1, offset = 1))
        assertEquals(1, page.records.size)
        assertEquals(1, page.offset)
    }

    @Test
    fun missingRecordGivesTheServersMessage() = runBlocking {
        val api = ownerSession().api
        assertEquals(
            "Record not found",
            expectApiError(404) { api.records.detail(99_999_999) }.message,
        )
    }

    @Test
    fun validationErrorsAreReadable() = runBlocking {
        val api = ownerSession().api
        val error = expectApiError(422) { api.records.list(RecordsQuery(limit = 0)) }
        assertTrue(error.message, error.message.startsWith("limit: "))
    }

    @Test
    fun pdfsArriveAsBytesAndAMissingReportSaysSo() = runBlocking {
        val records = ownerSession().api.records
        val id = server.records.first().id
        val bill = records.billPdf(id)
        assertEquals("%PDF", String(bill.copyOf(4), Charsets.US_ASCII))

        val error = expectApiError(404) { records.reportPdf(id) }
        assertEquals("This document is not available yet.", error.message)
    }

    @Test
    fun statsDecode() = runBlocking {
        val stats = ownerSession().api.stats.get()
        assertTrue(stats.totalRecords >= server.records.size)
        assertTrue(stats.totalRevenue > 0)
        assertTrue(stats.totalDue >= server.records.sumOf { it.balance })
        assertTrue(stats.collectionRate > 0 && stats.collectionRate <= 1)
        assertEquals(30, stats.revenueSeries.size)
    }

    @Test
    fun contactUpdateRoundTrips() = runBlocking {
        val records = ownerSession().api.records
        val id = server.records.last().id
        for (whatsapp in listOf(true, false)) {
            val phone = if (whatsapp) "9000000001" else "9000000002"
            val reply = records.updateContact(
                id,
                ContactUpdate(phone, whatsapp, expectedReportTime = "6:00 PM"),
            )
            assertEquals("ok", reply.status)

            val detail = records.detail(id)
            assertEquals(phone, detail.phoneNumber)
            assertEquals(whatsapp, detail.whatsappFlag)
            assertEquals("6:00 PM", detail.expectedReportTime)
            assertEquals(server.owner.username, detail.contactAddedBy)

            // The list sends the same flag as 0/1.
            val row = records.list(RecordsQuery(limit = 500)).records.single { it.id == id }
            assertEquals(whatsapp, row.whatsappFlag)
        }

        // Fields left out stay as they were.
        records.updateContact(id, ContactUpdate(whatsappFlag = true))
        assertEquals("9000000002", records.detail(id).phoneNumber)
    }

    @Test
    fun expiredAccessTokenIsRefreshedOnceForAllRequests() = runBlocking {
        val good = InMemoryTokenStore()
        ownerSession(good)
        val updates = AtomicInteger()
        val tokens = CountingTokenStore(
            InMemoryTokenStore("garbage", good.refreshToken, good.user),
            updates,
        )
        val session = session(tokens) { fail("The session should not expire") }

        val results = (1..5).map { async { session.api.stats.get() } }.awaitAll()
        assertEquals(5, results.size)
        assertNotEquals("garbage", tokens.accessToken)
        assertEquals("Simultaneous requests should share one refresh", 1, updates.get())
        assertTrue(session.isSignedIn)
    }

    @Test
    fun rejectedRefreshTokenEndsTheSession() = runBlocking {
        val user = ownerSession().user.value!!
        val tokens = InMemoryTokenStore("garbage", "also-garbage", user)
        val expired = AtomicInteger()
        val session = session(tokens) { expired.incrementAndGet() }
        assertTrue(session.isSignedIn)

        expectApiError(401) { session.api.stats.get() }
        assertEquals(1, expired.get())
        assertFalse(session.isSignedIn)
        assertNull(tokens.accessToken)
        assertNull(tokens.refreshToken)
    }

    @Test
    fun ownerListsDecode() = runBlocking {
        val api = ownerSession().api
        val users = api.users.list()
        val owner = users.single { it.username == server.owner.username }
        assertTrue(owner.active)
        assertEquals(UserRole.STAFF, users.single { it.username == server.staff.username }.role)

        assertTrue(api.audit.list(limit = 5).size == 5)
        assertTrue(api.config.get().containsKey("backup_time"))
        // These may be empty; the point is that they decode.
        api.agentKeys.list()
        api.agentHealth.list()
        api.backups.list()
        api.reports.pending()
        api.reports.mismatch()
        api.reports.stuck()
        api.records.reportPrinters()
        api.auth.recoveryStatus()
        Unit
    }

    @Test
    fun staffMayNotListUsers() = runBlocking {
        val session = session()
        session.login(server.staff.username, server.staff.password, force = true)
        assertFalse(session.isOwner)
        assertTrue(session.api.records.list().records.isNotEmpty())
        val error = expectApiError(403) { session.api.users.list() }
        assertEquals("Requires role: owner", error.message)
        assertTrue("A 403 must not sign the user out", session.isSignedIn)
    }
}

private class CountingTokenStore(
    private val inner: TokenStore,
    private val updates: AtomicInteger,
) : TokenStore by inner {
    override fun updateAccessToken(accessToken: String) {
        updates.incrementAndGet()
        inner.updateAccessToken(accessToken)
    }
}
