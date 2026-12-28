package ragini.core

import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import org.junit.Assume

/**
 * The disposable server started by native/testserver/start.sh, as described by
 * the JSON file it writes. Its data is made up.
 */
@Serializable
data class TestServerInfo(
    val baseUrl: String,
    val owner: TestLogin,
    val staff: TestLogin,
    /** DD/MM/YYYY */
    val today: String,
    val records: List<SeededRecord>,
)

@Serializable
data class TestLogin(val username: String, val password: String)

@Serializable
data class SeededRecord(
    val id: Int,
    @SerialName("patient_name") val patientName: String,
    @SerialName("patient_id") val patientId: String,
    val date: String,
    @SerialName("total_charged") val totalCharged: Double,
    val discount: Double,
    val balance: Double,
)

object TestServer {
    val http: OkHttpClient = ApiClient.defaultHttpClient()

    /** Skips the calling test when there is no server to test against. */
    fun require(): TestServerInfo {
        val path = System.getenv("RAGINI_TESTSERVER_INFO")?.takeIf { it.isNotBlank() }
            ?: "../../testserver/testserver.json"
        val file = File(path)
        Assume.assumeTrue("No test server file at ${file.absolutePath}", file.isFile)
        val info = RaginiJson.decodeFromString(TestServerInfo.serializer(), file.readText())
        val up = runBlocking { probeServer(http, info.baseUrl, timeoutMs = 5_000) }
        Assume.assumeTrue("The test server at ${info.baseUrl} does not answer", up)
        return info
    }
}

