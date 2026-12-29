package ragini.core

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Requests made before there is a way to the server. Brings its own small
 * server, so it runs without the test server.
 */
class WaitingAddressTest {
    private lateinit var http: HttpServer
    private val requests = CopyOnWriteArrayList<String>()

    /** What the server answers to anything but a refresh. */
    @Volatile
    private var status = 200

    private val url: String get() = "http://127.0.0.1:${http.address.port}"

    @Before
    fun startServer() {
        http = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        http.createContext("/") { exchange ->
            requests += "${exchange.requestMethod} ${exchange.requestURI.path}"
            val body = """{"total_records":7,"status":"ok"}""".toByteArray()
            exchange.sendResponseHeaders(status, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        http.start()
    }

    @After
    fun stopServer() = http.stop(0)

    private fun session(
        address: ServerAddress,
        tokens: TokenStore = InMemoryTokenStore("access", "refresh", User(1, "asha")),
        onExpired: () -> Unit = {},
    ) = Session(tokens, address::await, onExpired = onExpired)

    @Test
    fun aReadWaitsUntilThereIsAnAddress() = runBlocking {
        // Longer than the limit for writes, which must not apply to it.
        val address = ServerAddress(writeLimitMs = 20)
        val session = session(address)
        val stats = async(start = CoroutineStart.UNDISPATCHED) { session.api.stats.get() }
        delay(200)
        assertTrue("The read should still be waiting", stats.isActive)
        assertEquals(emptyList<String>(), requests)

        address.set(url)
        assertEquals(7, withTimeout(5_000) { stats.await() }.totalRecords)
        assertEquals(listOf("GET /stats"), requests)
    }

    @Test
    fun aWaitingReadCanBeCancelled() = runBlocking {
        val address = ServerAddress()
        val session = session(address)
        val stats = async(start = CoroutineStart.UNDISPATCHED) { session.api.stats.get() }
        withTimeout(5_000) { stats.cancelAndJoin() }
        address.set(url)
        delay(100)
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun aWriteFailsAfterItsLimit() = runBlocking {
        val session = session(ServerAddress(writeLimitMs = 50))
        try {
            withTimeout(5_000) { session.api.reports.retryPending() }
            fail("There is no address to send it to")
        } catch (e: NotConnectedException) {
            assertEquals(
                "Not connected to the clinic server yet. Try again in a moment.",
                e.userMessage(),
            )
        }
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun aWriteGoesOutWhenTheAddressComesInTime() = runBlocking {
        val address = ServerAddress(writeLimitMs = 5_000)
        val session = session(address)
        val retry = async(start = CoroutineStart.UNDISPATCHED) { session.api.reports.retryPending() }
        address.set(url)
        assertEquals("ok", retry.await().status)
        assertEquals(listOf("POST /reports/retry-pending"), requests)
    }

    @Test
    fun afterTheAddressIsClearedRequestsWaitAgain() = runBlocking {
        val address = ServerAddress(writeLimitMs = 20)
        address.set("http://one")
        assertEquals("http://one", address.await(isRead = false))
        address.clear()
        assertNull(address.current)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { address.await(isRead = true) }
        assertTrue(waiting.isActive)
        address.set("http://two")
        assertEquals("http://two", waiting.await())
    }

    @Test
    fun losingTheConnectionBeforeTheRefreshDoesNotSignOut() = runBlocking {
        status = 401
        // Has an address for the request itself, but no longer for the refresh.
        var asked = 0
        val tokens = InMemoryTokenStore("access", "refresh", User(1, "asha"))
        val session = Session(
            tokens,
            { if (asked++ == 0) url else throw NotConnectedException() },
            onExpired = { fail("The session should not expire") },
        )
        try {
            session.api.stats.get()
            fail("The refresh could not be sent")
        } catch (e: NotConnectedException) {
            // Expected.
        }
        assertTrue(session.isSignedIn)
        assertEquals("refresh", tokens.refreshToken)
    }

    @Test
    fun signingOutDoesNotWaitForAConnection() = runBlocking {
        val session = session(ServerAddress())
        withTimeout(10_000) { session.logout() }
        assertFalse(session.isSignedIn)
    }
}
