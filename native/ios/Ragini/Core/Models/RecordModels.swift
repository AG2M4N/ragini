import Foundation

/// One row of `GET /records`.
struct RecordSummary: Codable, Hashable, Identifiable, Sendable {
    let id: Int
    var patientId: String?
    var patientName: String?
    @LooseText var serialNo: String?
    /// DD/MM/YYYY
    var date: String?
    var paidStatus: String?
    @Amount var totalCharged: Double
    @Amount var discount: Double
    @Amount var balance: Double
    var phoneNumber: String?
    @Flag var whatsappFlag: Bool
    var expectedReportTime: String?
    @Flag var reportReady: Bool
    var reportUploadedAt: String?
    @Flag var reportSent: Bool
    var reportSentAt: String?
    var createdAt: String?
    var updatedAt: String?

    enum CodingKeys: String, CodingKey {
        case id, date, discount, balance
        case patientId = "patient_id"
        case patientName = "patient_name"
        case serialNo = "serial_no"
        case paidStatus = "paid_status"
        case totalCharged = "total_charged"
        case phoneNumber = "phone_number"
        case whatsappFlag = "whatsapp_flag"
        case expectedReportTime = "expected_report_time"
        case reportReady = "report_ready"
        case reportUploadedAt = "report_uploaded_at"
        case reportSent = "report_sent"
        case reportSentAt = "report_sent_at"
        case createdAt = "created_at"
        case updatedAt = "updated_at"
    }

    /// What the patient owes in total: charged − discount.
    var payable: Double { totalCharged - discount }
}

struct RecordsPage: Codable, Sendable {
    let total: Int
    let limit: Int
    let offset: Int
    let records: [RecordSummary]
}

struct TestLine: Codable, Hashable, Sendable {
    @LooseText var name: String?
    @Amount var charge: Double
    var subItems: [String]?

    enum CodingKeys: String, CodingKey {
        case name, charge
        case subItems = "sub_items"
    }
}

/// `GET /records/{id}`, and each entry of `GET /records/{id}/history` (which
/// carries `version`/`recordedAt` but none of the contact/report fields).
struct RecordDetail: Codable, Hashable, Sendable {
    var id: Int?
    var patientId: String?
    var patientName: String?
    @LooseText var serialNo: String?
    var date: String?
    var time: String?
    @LooseText var age: String?
    var sex: String?
    var refDoctor: String?
    var tests: [TestLine]?
    var totalCharged: Double?
    var discount: Double?
    var totalReceived: Double?
    var balance: Double?
    var paidStatus: String?
    var tableTotal: Double?

    var phoneNumber: String?
    @Flag var whatsappFlag: Bool
    var expectedReportTime: String?
    var contactAddedAt: String?
    var contactAddedBy: String?
    @Flag var reportReady: Bool
    var reportPath: String?
    var reportUploadedAt: String?
    var reportUploadedBy: String?
    @Flag var reportSent: Bool
    var reportSentAt: String?
    var reportSentBy: String?
    var createdAt: String?
    var updatedAt: String?

    /// History entries only: 1 = original, 2 = first update, …
    var version: Int?
    /// History entries only: when this version was superseded.
    var recordedAt: String?

    enum CodingKeys: String, CodingKey {
        case id, date, time, age, sex, tests, discount, balance
        case patientId = "patient_id"
        case patientName = "patient_name"
        case serialNo = "serial_no"
        case refDoctor = "ref_doctor"
        case totalCharged = "total_charged"
        case totalReceived = "total_received"
        case paidStatus = "paid_status"
        case tableTotal = "table_total"
        case phoneNumber = "phone_number"
        case whatsappFlag = "whatsapp_flag"
        case expectedReportTime = "expected_report_time"
        case contactAddedAt = "contact_added_at"
        case contactAddedBy = "contact_added_by"
        case reportReady = "report_ready"
        case reportPath = "report_path"
        case reportUploadedAt = "report_uploaded_at"
        case reportUploadedBy = "report_uploaded_by"
        case reportSent = "report_sent"
        case reportSentAt = "report_sent_at"
        case reportSentBy = "report_sent_by"
        case createdAt = "created_at"
        case updatedAt = "updated_at"
        case version = "_version"
        case recordedAt = "_recorded_at"
    }
}

extension RecordDetail {
    /// As much of a record as its row in a list says.
    init(row r: RecordSummary) {
        self.init(id: r.id, patientId: r.patientId, patientName: r.patientName, serialNo: r.serialNo, date: r.date,
                  age: nil, totalCharged: r.totalCharged, discount: r.discount, balance: r.balance,
                  paidStatus: r.paidStatus, phoneNumber: r.phoneNumber, whatsappFlag: r.whatsappFlag,
                  expectedReportTime: r.expectedReportTime, reportReady: r.reportReady,
                  reportUploadedAt: r.reportUploadedAt, reportSent: r.reportSent, reportSentAt: r.reportSentAt,
                  createdAt: r.createdAt, updatedAt: r.updatedAt)
    }
}

// MARK: - Queries and request bodies

enum ReportStatusFilter: String, CaseIterable, Sendable {
    case ready, pending, sent
}

struct RecordsQuery: Hashable, Sendable {
    /// DD/MM/YYYY
    var date: String?
    /// "paid", "due", or an exact status string.
    var paidStatus: String?
    var search: String?
    var reportStatus: ReportStatusFilter?
    var limit: Int?
    var offset: Int?
}

/// Only non-nil fields are sent, and the server only changes fields it is sent.
/// To clear a text field send "".
struct ContactUpdate: Encodable, Sendable {
    var phoneNumber: String?
    var whatsappFlag: Bool?
    var expectedReportTime: String?

    enum CodingKeys: String, CodingKey {
        case phoneNumber = "phone_number"
        case whatsappFlag = "whatsapp_flag"
        case expectedReportTime = "expected_report_time"
    }
}

/// Manual edit. Needs an owner's password; only non-nil fields change. When
/// `tests` is sent the server derives the total from the test charges.
struct RecordEdit: Encodable, Sendable {
    var ownerPassword: String
    var patientName: String?
    var age: String?
    var sex: String?
    var refDoctor: String?
    var date: String?
    var serialNo: String?
    var discount: Double?
    var totalReceived: Double?
    var totalCharged: Double?
    var tests: [TestEdit]?

    struct TestEdit: Encodable, Hashable, Sendable {
        var name: String
        var charge: Double
        var subItems: [String]?

        enum CodingKeys: String, CodingKey {
            case name, charge
            case subItems = "sub_items"
        }
    }

    enum CodingKeys: String, CodingKey {
        case age, sex, date, discount, tests
        case ownerPassword = "owner_password"
        case patientName = "patient_name"
        case refDoctor = "ref_doctor"
        case serialNo = "serial_no"
        case totalReceived = "total_received"
        case totalCharged = "total_charged"
    }
}

// MARK: - Action results

struct PrintResult: Decodable, Sendable {
    let status: String
    let printer: String
}

struct ReportPrinters: Decodable, Sendable {
    let printers: [String]
}

struct SendReportResult: Decodable, Sendable {
    let status: String
    let recordId: Int
    let sentTo: String
    let hadDues: Bool

    enum CodingKeys: String, CodingKey {
        case status
        case recordId = "record_id"
        case sentTo = "sent_to"
        case hadDues = "had_dues"
    }
}

/// `{status, record_id}` — delete record, assign report.
struct RecordActionResult: Decodable, Sendable {
    let status: String
    let recordId: Int

    enum CodingKeys: String, CodingKey {
        case status
        case recordId = "record_id"
    }
}
