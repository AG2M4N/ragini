package ragini.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The data model — matches the FastAPI backend (server/server.py). Fields the
// server always sends but that are only used for display have defaults, so an
// older or newer server does not break the app.

// ── Users and sign-in ───────────────────────────────────────────────────────

@Serializable
enum class UserRole {
    @SerialName("owner") OWNER,
    @SerialName("staff") STAFF,
}

@Serializable
data class User(
    val id: Int,
    val username: String,
    // An unknown role falls back to the one with fewer rights.
    val role: UserRole = UserRole.STAFF,
    @SerialName("full_name") val fullName: String? = null,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
    // Only present in the owner's user list.
    @Serializable(with = FlexBooleanSerializer::class) val active: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null,
) {
    /** Full name when there is one, otherwise the username. */
    val displayName: String get() = fullName?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
data class LoginResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String = "bearer",
    val user: User,
)

@Serializable
data class RefreshResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "bearer",
)

/** The usual reply to an action: a status and sometimes a sentence to show. */
@Serializable
data class StatusResponse(
    val status: String = "",
    val message: String? = null,
)

@Serializable
data class RecoveryStatus(val configured: Boolean = false)

// ── Records ─────────────────────────────────────────────────────────────────

@Serializable
data class RecordSummary(
    val id: Int,
    @SerialName("patient_id") val patientId: String? = null,
    @SerialName("patient_name") val patientName: String? = null,
    @SerialName("serial_no") val serialNo: String? = null,
    val date: String? = null,
    @SerialName("paid_status") val paidStatus: String? = null,
    @SerialName("total_charged") val totalCharged: Double = 0.0,
    /** Payable = totalCharged − discount. */
    val discount: Double = 0.0,
    val balance: Double = 0.0,
    @SerialName("phone_number") val phoneNumber: String? = null,
    @SerialName("whatsapp_flag")
    @Serializable(with = FlexBooleanSerializer::class) val whatsappFlag: Boolean = false,
    @SerialName("expected_report_time") val expectedReportTime: String? = null,
    @SerialName("report_ready")
    @Serializable(with = FlexBooleanSerializer::class) val reportReady: Boolean = false,
    @SerialName("report_uploaded_at") val reportUploadedAt: String? = null,
    @SerialName("report_sent")
    @Serializable(with = FlexBooleanSerializer::class) val reportSent: Boolean = false,
    @SerialName("report_sent_at") val reportSentAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class TestLine(
    val name: String = "",
    val charge: Double = 0.0,
    @SerialName("sub_items") val subItems: List<String> = emptyList(),
)

/** A full record, or one archived version of it (then [version] is set). */
@Serializable
data class RecordDetail(
    val id: Int? = null,
    @SerialName("patient_id")
    @Serializable(with = FlexStringSerializer::class) val patientId: String? = null,
    @SerialName("patient_name") val patientName: String? = null,
    @SerialName("serial_no")
    @Serializable(with = FlexStringSerializer::class) val serialNo: String? = null,
    val date: String? = null,
    val time: String? = null,
    @Serializable(with = FlexStringSerializer::class) val age: String? = null,
    val sex: String? = null,
    @SerialName("ref_doctor") val refDoctor: String? = null,
    val tests: List<TestLine> = emptyList(),
    @SerialName("total_charged") val totalCharged: Double? = null,
    val discount: Double? = null,
    @SerialName("total_received") val totalReceived: Double? = null,
    val balance: Double? = null,
    @SerialName("paid_status") val paidStatus: String? = null,
    @SerialName("table_total") val tableTotal: Double? = null,
    // Contact details and report status, merged in by the server.
    @SerialName("phone_number") val phoneNumber: String? = null,
    @SerialName("whatsapp_flag")
    @Serializable(with = FlexBooleanSerializer::class) val whatsappFlag: Boolean = false,
    @SerialName("expected_report_time") val expectedReportTime: String? = null,
    @SerialName("contact_added_at") val contactAddedAt: String? = null,
    @SerialName("contact_added_by") val contactAddedBy: String? = null,
    @SerialName("report_ready")
    @Serializable(with = FlexBooleanSerializer::class) val reportReady: Boolean = false,
    @SerialName("report_path") val reportPath: String? = null,
    @SerialName("report_uploaded_at") val reportUploadedAt: String? = null,
    @SerialName("report_uploaded_by") val reportUploadedBy: String? = null,
    @SerialName("report_sent")
    @Serializable(with = FlexBooleanSerializer::class) val reportSent: Boolean = false,
    @SerialName("report_sent_at") val reportSentAt: String? = null,
    @SerialName("report_sent_by") val reportSentBy: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    // Only in the history list.
    @SerialName("_version") val version: Int? = null,
    @SerialName("_recorded_at") val recordedAt: String? = null,
)

@Serializable
data class RecordsListResponse(
    val total: Int = 0,
    val limit: Int = 0,
    val offset: Int = 0,
    val records: List<RecordSummary> = emptyList(),
)

@Serializable
data class PrintResponse(
    val status: String = "",
    val printer: String = "",
)

@Serializable
data class ReportPrinters(val printers: List<String> = emptyList())

@Serializable
data class SendReportResponse(
    val status: String = "",
    @SerialName("record_id") val recordId: Int = 0,
    @SerialName("sent_to") val sentTo: String = "",
    @SerialName("had_dues") val hadDues: Boolean = false,
)

/** Reply to deleting a record and to assigning a report to one. */
@Serializable
data class RecordActionResponse(
    val status: String = "",
    @SerialName("record_id") val recordId: Int = 0,
)

// ── Stats and audit ─────────────────────────────────────────────────────────

@Serializable
data class RevenuePoint(
    /** ISO YYYY-MM-DD */
    val date: String,
    val revenue: Double = 0.0,
    val bookings: Int = 0,
)

@Serializable
data class Stats(
    @SerialName("total_records") val totalRecords: Int = 0,
    /** Payable = charged − discount. */
    @SerialName("total_revenue") val totalRevenue: Double = 0.0,
    /** Actually received so far. */
    @SerialName("total_collected") val totalCollected: Double = 0.0,
    @SerialName("total_discount") val totalDiscount: Double = 0.0,
    /** Gross, before discount. */
    @SerialName("total_charged") val totalCharged: Double = 0.0,
    @SerialName("total_due") val totalDue: Double = 0.0,
    @SerialName("due_count") val dueCount: Int = 0,
    @SerialName("today_records") val todayRecords: Int = 0,
    @SerialName("today_revenue") val todayRevenue: Double = 0.0,
    @SerialName("reports_ready") val reportsReady: Int = 0,
    @SerialName("reports_pending") val reportsPending: Int = 0,
    @SerialName("reports_mismatch") val reportsMismatch: Int = 0,
    /** Auto-retry gave up — needs a manual Retry or Delete. */
    @SerialName("reports_stuck") val reportsStuck: Int = 0,
    @SerialName("reports_sent_today") val reportsSentToday: Int = 0,
    @SerialName("avg_bill_value") val avgBillValue: Double = 0.0,
    /** collected ÷ payable, 0..1 */
    @SerialName("collection_rate") val collectionRate: Double = 0.0,
    @SerialName("dues_0_7") val dues0To7: Double = 0.0,
    @SerialName("dues_8_30") val dues8To30: Double = 0.0,
    @SerialName("dues_30_plus") val dues30Plus: Double = 0.0,
    @SerialName("revenue_series") val revenueSeries: List<RevenuePoint> = emptyList(),
    /** What is owed per booking date; null from a server that is not up to date. */
    @SerialName("dues_by_day") val duesByDay: List<DayDues>? = null,
)

@Serializable
data class AuditEntry(
    val id: Int,
    val timestamp: String = "",
    /** "user", "agent" or "system" */
    @SerialName("actor_type") val actorType: String = "",
    @SerialName("actor_id") val actorId: String = "",
    @SerialName("actor_name") val actorName: String? = null,
    val action: String = "",
    @SerialName("entity_type") val entityType: String? = null,
    @SerialName("entity_id") val entityId: String? = null,
    val details: String? = null,
    @SerialName("ip_address") val ipAddress: String? = null,
)

// ── Reports waiting for a record ────────────────────────────────────────────

@Serializable
data class PendingReport(
    val id: Int,
    @SerialName("patient_id") val patientId: String = "",
    @SerialName("patient_name") val patientName: String? = null,
    val age: String? = null,
    val gender: String? = null,
    @SerialName("file_path") val filePath: String = "",
    @SerialName("agent_id") val agentId: String? = null,
    @SerialName("first_received") val firstReceived: String = "",
    @SerialName("last_attempt") val lastAttempt: String? = null,
    val attempts: Int = 0,
    /**
     * pending, mismatch, stuck, matched, matched_manual, expired, missing_file
     * or discarded.
     */
    val status: String = "",
)

@Serializable
data class RetryReportResponse(
    val status: String = "",
    val result: String = "",
)

// ── Agent PCs (owner only) ──────────────────────────────────────────────────

@Serializable
data class AgentKey(
    val id: Int,
    @SerialName("agent_id") val agentId: String,
    val description: String? = null,
    @Serializable(with = FlexBooleanSerializer::class) val active: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("last_seen_ip") val lastSeenIp: String? = null,
)

/** The key itself is only ever sent in this one reply. */
@Serializable
data class CreatedAgentKey(
    @SerialName("agent_id") val agentId: String,
    @SerialName("api_key") val apiKey: String,
    val warning: String = "",
)

/**
 * Something stuck on an agent PC. Outbound-queue items have [id], [kind],
 * [label], [lastError]; files in a failed/ folder have [name] and [reason].
 */
@Serializable
data class AgentFailureItem(
    val id: Long? = null,
    val name: String? = null,
    /** report, bill, contact or sync */
    val kind: String? = null,
    val label: String? = null,
    val endpoint: String? = null,
    val attempts: Int? = null,
    @SerialName("last_error") val lastError: String? = null,
    val reason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("age_seconds") val ageSeconds: Double? = null,
)

@Serializable
data class AgentHealth(
    @SerialName("agent_id") val agentId: String,
    val description: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("reported_at") val reportedAt: String? = null,
    @SerialName("queue_failed") val queueFailed: List<AgentFailureItem> = emptyList(),
    @SerialName("booking_failed") val bookingFailed: List<AgentFailureItem> = emptyList(),
    @SerialName("report_failed") val reportFailed: List<AgentFailureItem> = emptyList(),
)

@Serializable
enum class AgentFailureType {
    @SerialName("queue") QUEUE,
    @SerialName("booking_failed") BOOKING_FAILED,
    @SerialName("report_failed") REPORT_FAILED,
}

// ── Backups and config (owner only) ─────────────────────────────────────────

@Serializable
data class BackupInfo(
    val timestamp: String,
    val label: String = "",
    @SerialName("db_file") val dbFile: String = "",
    @SerialName("salt_file") val saltFile: String = "",
    @SerialName("has_salt") val hasSalt: Boolean = false,
    @SerialName("db_size_kb") val dbSizeKb: Double = 0.0,
)

@Serializable
data class RestoreResponse(
    val status: String = "",
    @SerialName("restored_from") val restoredFrom: String = "",
)

@Serializable
data class ConfigUpdateResponse(
    val status: String = "",
    val updated: List<String> = emptyList(),
)

// ── Request bodies ──────────────────────────────────────────────────────────
// Fields left null are not sent, which the server reads as "leave unchanged".

@Serializable
internal data class LoginRequest(
    val username: String,
    val password: String,
    val force: Boolean = false,
)

@Serializable
internal data class RefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
internal data class ChangePasswordRequest(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
internal data class SetRecoveryRequest(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_recovery_password") val newRecoveryPassword: String,
)

@Serializable
internal data class RecoverRequest(
    val username: String,
    @SerialName("recovery_password") val recoveryPassword: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class ContactUpdate(
    @SerialName("phone_number") val phoneNumber: String? = null,
    @SerialName("whatsapp_flag") val whatsappFlag: Boolean? = null,
    @SerialName("expected_report_time") val expectedReportTime: String? = null,
)

/** When [tests] is sent, the server derives the total from the test charges. */
@Serializable
data class RecordEdit(
    @SerialName("owner_password") val ownerPassword: String,
    @SerialName("patient_name") val patientName: String? = null,
    val age: String? = null,
    val sex: String? = null,
    @SerialName("ref_doctor") val refDoctor: String? = null,
    val date: String? = null,
    @SerialName("serial_no") val serialNo: String? = null,
    val discount: Double? = null,
    @SerialName("total_received") val totalReceived: Double? = null,
    @SerialName("total_charged") val totalCharged: Double? = null,
    val tests: List<TestLine>? = null,
)

@Serializable
internal data class OwnerPasswordRequest(
    @SerialName("owner_password") val ownerPassword: String,
)

@Serializable
internal data class PrintReportRequest(val printer: String? = null)

@Serializable
internal data class SendReportRequest(
    @SerialName("confirm_with_dues") val confirmWithDues: Boolean = false,
)

@Serializable
data class NewUser(
    val username: String,
    val password: String,
    val role: UserRole,
    @SerialName("full_name") val fullName: String? = null,
)

@Serializable
data class UserUpdate(
    val role: UserRole? = null,
    @SerialName("full_name") val fullName: String? = null,
    val active: Boolean? = null,
    val password: String? = null,
)

@Serializable
internal data class CreateAgentKeyRequest(
    @SerialName("agent_id") val agentId: String,
    val description: String? = null,
)

@Serializable
internal data class CancelFailureRequest(
    @SerialName("item_type") val itemType: AgentFailureType,
    @SerialName("item_id") val itemId: String,
)

// ── App configuration and the embedded Tailscale node ───────────────────────

/** native/server-config.json, packaged into the app. */
@Serializable
data class ServerConfig(
    val lanBaseUrl: String,
    val tailnetBaseUrl: String,
) {
    companion object {
        fun parse(json: String): ServerConfig =
            RaginiJson.decodeFromString(serializer(), json)
    }
}

/** What the embedded node's `Tailnet.state()` returns. */
@Serializable
data class TailnetStatus(
    /** Off, NoState, NeedsLogin, NeedsMachineAuth, Starting, Running or Stopped */
    val state: String = "Off",
    val authUrl: String = "",
    val hostname: String = "",
    val tailnet: String = "",
    val ip: String = "",
    val health: List<String> = emptyList(),
    val error: String = "",
) {
    companion object {
        fun parse(json: String): TailnetStatus =
            RaginiJson.decodeFromString(serializer(), json)
    }
}
