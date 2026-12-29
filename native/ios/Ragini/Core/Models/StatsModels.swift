import Foundation

struct RevenuePoint: Codable, Hashable, Identifiable, Sendable {
    /// YYYY-MM-DD
    let date: String
    @Amount var revenue: Double
    let bookings: Int

    var id: String { date }
}

struct Stats: Codable, Hashable, Sendable {
    var totalRecords: Int
    /// Payable: charged − discount.
    @Amount var totalRevenue: Double
    /// Actually received so far.
    @Amount var totalCollected: Double
    @Amount var totalDiscount: Double
    /// Gross, before discount.
    @Amount var totalCharged: Double
    @Amount var totalDue: Double
    var dueCount: Int
    var todayRecords: Int
    /// Payable billed today.
    @Amount var todayRevenue: Double
    var reportsReady: Int
    var reportsPending: Int
    var reportsMismatch: Int
    /// Auto-retry gave up — needs a Retry or Delete decision.
    var reportsStuck: Int
    var reportsSentToday: Int
    /// Average payable per bill.
    @Amount var avgBillValue: Double
    /// Collected ÷ payable, 0…1.
    @Amount var collectionRate: Double
    @Amount var dues0to7: Double
    @Amount var dues8to30: Double
    @Amount var dues30plus: Double
    /// One point per day, oldest first, ending today.
    var revenueSeries: [RevenuePoint]
    /// What is owed per booking date; nil from a server that is not up to date.
    var duesByDay: [DayDues]?

    enum CodingKeys: String, CodingKey {
        case totalRecords = "total_records"
        case totalRevenue = "total_revenue"
        case totalCollected = "total_collected"
        case totalDiscount = "total_discount"
        case totalCharged = "total_charged"
        case totalDue = "total_due"
        case dueCount = "due_count"
        case todayRecords = "today_records"
        case todayRevenue = "today_revenue"
        case reportsReady = "reports_ready"
        case reportsPending = "reports_pending"
        case reportsMismatch = "reports_mismatch"
        case reportsStuck = "reports_stuck"
        case reportsSentToday = "reports_sent_today"
        case avgBillValue = "avg_bill_value"
        case collectionRate = "collection_rate"
        case dues0to7 = "dues_0_7"
        case dues8to30 = "dues_8_30"
        case dues30plus = "dues_30_plus"
        case revenueSeries = "revenue_series"
        case duesByDay = "dues_by_day"
    }
}

struct AuditEntry: Codable, Hashable, Identifiable, Sendable {
    let id: Int
    let timestamp: String
    /// "user", "agent" or "system".
    let actorType: String
    let actorId: String
    let actorName: String?
    let action: String
    let entityType: String?
    let entityId: String?
    let details: String?
    let ipAddress: String?

    enum CodingKeys: String, CodingKey {
        case id, timestamp, action, details
        case actorType = "actor_type"
        case actorId = "actor_id"
        case actorName = "actor_name"
        case entityType = "entity_type"
        case entityId = "entity_id"
        case ipAddress = "ip_address"
    }
}

struct AuditQuery: Hashable, Sendable {
    var actorId: String?
    var entityType: String?
    var entityId: String?
    /// Server default 100, maximum 500.
    var limit: Int?
    var offset: Int?
}
