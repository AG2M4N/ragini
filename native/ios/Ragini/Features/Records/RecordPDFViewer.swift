import QuickLook
import SwiftUI

/// Fetches a record's PDFs and shows them in the system preview, from where they
/// can be shared (WhatsApp, Files, …) or printed.
@MainActor @Observable
final class RecordPDFViewer {
    enum Document: String {
        case report, bill
    }

    /// The file on show; the preview clears it when it is closed.
    fileprivate var shown: URL?
    private(set) var loading: Document?
    private var failure: (document: Document, message: String)?

    nonisolated init() {}

    func error(for document: Document) -> String? {
        failure?.document == document ? failure?.message : nil
    }

    func clearError(for document: Document) {
        if failure?.document == document { failure = nil }
    }

    func open(_ document: Document, record id: Int, from api: RecordsAPI) async {
        guard loading == nil else { return }
        loading = document
        failure = nil
        defer { loading = nil }
        do {
            let data = switch document {
            case .report: try await api.reportPDF(id)
            case .bill: try await api.billPDF(id)
            }
            shown = try Self.store(data, name: "\(document.rawValue)_\(id).pdf")
        } catch is CancellationError {
        } catch {
            failure = (document, Self.describe(error))
        }
    }

    private static func describe(_ error: Error) -> String {
        guard let error = error as? APIError, !error.isUnreachable else { return error.localizedDescription }
        switch error.status {
        case 404: return "This document is not available yet."
        case 410: return "The file no longer exists."
        default: return "Could not fetch document (HTTP \(error.status))."
        }
    }

    // Patient data: at most one file is kept, and only while it is on show.

    private static let folder = FileManager.default.temporaryDirectory
        .appending(path: "record-pdf", directoryHint: .isDirectory)

    private static func store(_ data: Data, name: String) throws -> URL {
        discard()
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let file = folder.appending(path: name)
        try data.write(to: file, options: [.atomic, .completeFileProtectionUnlessOpen])
        return file
    }

    fileprivate static func discard() {
        try? FileManager.default.removeItem(at: folder)
    }
}

extension View {
    /// Where the viewer's preview appears. Attach once per screen.
    func recordPDFPreview(_ viewer: RecordPDFViewer) -> some View {
        quickLookPreview(Binding(get: { viewer.shown }, set: { viewer.shown = $0 }))
            .onChange(of: viewer.shown) { _, url in
                if url == nil { RecordPDFViewer.discard() }
            }
    }
}
