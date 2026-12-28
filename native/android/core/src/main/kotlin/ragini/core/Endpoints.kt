package ragini.core

import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject

/** Every server call, grouped by area: `api.records.list(...)`. */
class Endpoints(client: ApiClient) {
    val auth = AuthApi(client)
    val records = RecordsApi(client)
    val stats = StatsApi(client)
    val audit = AuditApi(client)
    val reports = ReportsApi(client)
    val users = UsersApi(client)
    val agentKeys = AgentKeysApi(client)
    val agentHealth = AgentHealthApi(client)
    val backups = BackupsApi(client)
    val config = ConfigApi(client)
}

// ── Auth ────────────────────────────────────────────────────────────────────

class AuthApi(private val client: ApiClient) {
    /**
     * Screens should call [Session.login], which also stores the result.
     * [force] signs out any other device the account is signed in on; without
     * it the server answers 409 when there is one.
     */
    suspend fun login(username: String, password: String, force: Boolean = false): LoginResponse =
        client.post("/auth/login", LoginRequest(username, password, force), authenticated = false)

    suspend fun logout(refreshToken: String): StatusResponse =
        client.post("/auth/logout", RefreshRequest(refreshToken))

    suspend fun me(): User = client.get("/auth/me")

    /** The server signs the account out everywhere afterwards. */
    suspend fun changePassword(currentPassword: String, newPassword: String): StatusResponse =
        client.post("/auth/change-password", ChangePasswordRequest(currentPassword, newPassword))

    suspend fun recoveryStatus(): RecoveryStatus =
        client.get("/auth/recovery-status", authenticated = false)

    suspend fun setRecovery(currentPassword: String, newRecoveryPassword: String): StatusResponse =
        client.post("/auth/set-recovery", SetRecoveryRequest(currentPassword, newRecoveryPassword))

    suspend fun recover(
        username: String,
        recoveryPassword: String,
        newPassword: String,
    ): StatusResponse = client.post(
        "/auth/recover",
        RecoverRequest(username, recoveryPassword, newPassword),
        authenticated = false,
    )
}

// ── Records ─────────────────────────────────────────────────────────────────

data class RecordsQuery(
    /** DD/MM/YYYY */
    val date: String? = null,
    /** "paid", "due" or an exact status */
    val paidStatus: String? = null,
    val search: String? = null,
    /** "ready", "pending" or "sent" */
    val reportStatus: String? = null,
    /** At most 500. */
    val limit: Int? = null,
    val offset: Int? = null,
)

class RecordsApi(private val client: ApiClient) {
    suspend fun list(query: RecordsQuery = RecordsQuery()): RecordsListResponse = client.get(
        "/records" + queryString(
            "date" to query.date?.ifEmpty { null },
            "paid_status" to query.paidStatus?.ifEmpty { null },
            "search" to query.search?.ifEmpty { null },
            "report_status" to query.reportStatus?.ifEmpty { null },
            "limit" to query.limit,
            "offset" to query.offset,
        ),
    )

    suspend fun detail(id: Int): RecordDetail = client.get("/records/$id")

    /** Earlier versions, oldest first. */
    suspend fun history(id: Int): List<RecordDetail> = client.get("/records/$id/history")

    suspend fun updateContact(id: Int, update: ContactUpdate): StatusResponse =
        client.patch("/records/$id/contact", update)

    /** The branded report PDF. */
    suspend fun reportPdf(id: Int): ByteArray = pdf("/records/$id/report")

    /** The booking bill (thermal receipt), rendered by the server. */
    suspend fun billPdf(id: Int): ByteArray = pdf("/records/$id/bill.pdf")

    /** Prints the bill on the clinic's thermal printer. */
    suspend fun printBill(id: Int): PrintResponse = client.post("/records/$id/print")

    /** Names of the report printers, one per agent PC that has one. */
    suspend fun reportPrinters(): ReportPrinters = client.get("/report-printers")

    /** Prints the plain (un-branded) report; the first printer when null. */
    suspend fun printReport(id: Int, printer: String? = null): PrintResponse =
        client.post("/records/$id/print-report", PrintReportRequest(printer))

    suspend fun sendReport(id: Int, confirmWithDues: Boolean = false): SendReportResponse =
        client.post("/records/$id/send-report", SendReportRequest(confirmWithDues))

    /** Needs an owner's password. Only the fields that are set change. */
    suspend fun editRecord(id: Int, edit: RecordEdit): RecordDetail =
        client.patch("/records/$id", edit)

    /** Permanent. Needs an owner's password. */
    suspend fun deleteRecord(id: Int, ownerPassword: String): RecordActionResponse =
        client.post("/records/$id/delete", OwnerPasswordRequest(ownerPassword))

    private suspend fun pdf(path: String): ByteArray = try {
        client.bytes(path)
    } catch (e: ApiException) {
        throw when (e.status) {
            404 -> ApiException(404, "This document is not available yet.")
            410 -> ApiException(410, "The file no longer exists.")
            else -> e
        }
    }
}

// ── Stats and audit ─────────────────────────────────────────────────────────

class StatsApi(private val client: ApiClient) {
    suspend fun get(): Stats = client.get("/stats")
}

class AuditApi(private val client: ApiClient) {
    suspend fun list(
        actorId: String? = null,
        entityType: String? = null,
        entityId: String? = null,
        limit: Int? = null,
        offset: Int? = null,
    ): List<AuditEntry> = client.get(
        "/audit" + queryString(
            "actor_id" to actorId,
            "entity_type" to entityType,
            "entity_id" to entityId,
            "limit" to limit,
            "offset" to offset,
        ),
    )
}

// ── Reports waiting for a record ────────────────────────────────────────────

class ReportsApi(private val client: ApiClient) {
    suspend fun pending(): List<PendingReport> = client.get("/reports/pending")

    suspend fun mismatch(): List<PendingReport> = client.get("/reports/mismatch")

    suspend fun stuck(): List<PendingReport> = client.get("/reports/stuck")

    suspend fun retryPending(): StatusResponse = client.post("/reports/retry-pending")

    suspend fun retryOne(pendingId: Int): RetryReportResponse =
        client.post("/reports/$pendingId/retry")

    suspend fun assign(pendingId: Int, recordId: Int): RecordActionResponse =
        client.post("/reports/$pendingId/assign/$recordId")

    /** Deletes the report file. */
    suspend fun discard(pendingId: Int): StatusResponse = client.delete("/reports/$pendingId")
}

// ── Owner only ──────────────────────────────────────────────────────────────

class UsersApi(private val client: ApiClient) {
    suspend fun list(): List<User> = client.get("/users")

    suspend fun create(user: NewUser): User = client.post("/users", user)

    suspend fun update(id: Int, update: UserUpdate): StatusResponse =
        client.put("/users/$id", update)
}

class AgentKeysApi(private val client: ApiClient) {
    suspend fun list(): List<AgentKey> = client.get("/agent-keys")

    suspend fun create(agentId: String, description: String? = null): CreatedAgentKey =
        client.post("/agent-keys", CreateAgentKeyRequest(agentId, description))

    suspend fun revoke(agentId: String): StatusResponse =
        client.delete("/agent-keys/${pathSegment(agentId)}")
}

class AgentHealthApi(private val client: ApiClient) {
    suspend fun list(): List<AgentHealth> = client.get("/agents/health")

    /** Deletes a stuck item so the agent PC stops retrying it. */
    suspend fun cancel(agentId: String, itemType: AgentFailureType, itemId: String): StatusResponse =
        client.post(
            "/agents/${pathSegment(agentId)}/failures/cancel",
            CancelFailureRequest(itemType, itemId),
        )
}

class BackupsApi(private val client: ApiClient) {
    suspend fun run(): StatusResponse = client.post("/backup")

    suspend fun list(): List<BackupInfo> = client.get("/backups")

    suspend fun restore(timestamp: String): RestoreResponse =
        client.post("/restore/${pathSegment(timestamp)}")
}

class ConfigApi(private val client: ApiClient) {
    suspend fun get(): JsonObject = client.get("/config")

    suspend fun update(changes: JsonObject): ConfigUpdateResponse = client.put("/config", changes)
}

// ── Helpers ─────────────────────────────────────────────────────────────────

/** "?a=1&b=2" from the pairs that have a value, or "" when none do. */
internal fun queryString(vararg params: Pair<String, Any?>): String {
    val set = params.filter { it.second != null }
    if (set.isEmpty()) return ""
    return set.joinToString("&", prefix = "?") { (name, value) ->
        "$name=${URLEncoder.encode(value.toString(), "UTF-8")}"
    }
}

/** URLEncoder writes a space as "+", which only means a space in a query. */
internal fun pathSegment(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")
