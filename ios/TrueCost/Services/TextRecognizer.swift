import UIKit
import Vision
import PDFKit

/// Turns screenshots, photos and PDFs into text. Everything runs on the phone.
enum TextRecognizer {
    static func recognize(_ image: UIImage) async throws -> String {
        guard let cgImage = image.cgImage else { return "" }
        let orientation = CGImagePropertyOrientation(image.imageOrientation)
        return try await Task.detached(priority: .userInitiated) {
            let accurate = VNRecognizeTextRequest()
            accurate.recognitionLevel = .accurate
            accurate.usesLanguageCorrection = true
            // The fast pass is only used to spot the rupee sign, which the accurate pass misreads (see `repairRupees`).
            let fast = VNRecognizeTextRequest()
            fast.recognitionLevel = .fast
            fast.usesLanguageCorrection = false
            let handler = VNImageRequestHandler(cgImage: cgImage, orientation: orientation)
            try handler.perform([accurate, fast])
            return layout(lines(accurate.results ?? []), repairing: lines(fast.results ?? []))
        }.value
    }

    struct Line {
        var box: CGRect
        var text: String
    }

    static func lines(_ observations: [VNRecognizedTextObservation]) -> [Line] {
        observations.compactMap { observation in
            observation.topCandidates(1).first.map { Line(box: observation.boundingBox, text: $0.string) }
        }
    }

    /// Reading order: top to bottom, then left to right. Lines on the same row are joined.
    static func layout(_ lines: [Line], repairing fast: [Line] = []) -> String {
        let repaired = fast.isEmpty ? lines : repairRupees(lines, using: fast)
        // Vision's origin is bottom-left, so higher midY means higher on the page.
        let sorted = repaired.sorted { a, b in
            abs(a.box.midY - b.box.midY) > 0.01 ? a.box.midY > b.box.midY : a.box.minX < b.box.minX
        }
        var rows: [[String]] = []
        var lastY: CGFloat?
        for line in sorted {
            if let y = lastY, abs(y - line.box.midY) <= 0.01 {
                rows[rows.count - 1].append(line.text)
            } else {
                rows.append([line.text])
            }
            lastY = line.box.midY
        }
        return rows.map { $0.joined(separator: " ") }.joined(separator: "\n")
    }

    /// Apple's text recognition has no model for the rupee sign. The accurate pass reads ₹999 as "7999",
    /// and the fast pass reads the same glyph as "t999". When the two disagree like that on the same digits,
    /// the symbol was ₹. A real "7999" is read as 7999 by both passes, so it is left alone.
    static func repairRupees(_ accurate: [Line], using fast: [Line]) -> [Line] {
        accurate.map { line in
            guard let match = fast.min(by: { distance($0.box, line.box) < distance($1.box, line.box) }),
                  distance(match.box, line.box) < 0.03 else { return line }
            let a = line.text.split(separator: " ", omittingEmptySubsequences: true).map(String.init)
            let f = match.text.split(separator: " ", omittingEmptySubsequences: true).map(String.init)
            guard a.count == f.count else { return line }
            var out = line
            out.text = zip(a, f).map { accurateToken, fastToken in
                guard accurateToken.hasPrefix("7"), let first = fastToken.first, "tT".contains(first),
                      accurateToken.dropFirst() == fastToken.dropFirst(),
                      accurateToken.dropFirst().first?.isNumber == true else { return accurateToken }
                return "₹" + accurateToken.dropFirst()
            }.joined(separator: " ")
            return out
        }
    }

    private static func distance(_ a: CGRect, _ b: CGRect) -> CGFloat {
        abs(a.midY - b.midY) + abs(a.minX - b.minX)
    }
}

extension CGImagePropertyOrientation {
    init(_ orientation: UIImage.Orientation) {
        switch orientation {
        case .up: self = .up
        case .upMirrored: self = .upMirrored
        case .down: self = .down
        case .downMirrored: self = .downMirrored
        case .left: self = .left
        case .leftMirrored: self = .leftMirrored
        case .right: self = .right
        case .rightMirrored: self = .rightMirrored
        @unknown default: self = .up
        }
    }
}

struct LoadedDocument {
    var name: String
    /// One entry per page. Text files and images have a single page.
    var pages: [String]

    var text: String { pages.joined(separator: "\n\n") }
    var wordCount: Int { OfferPrompt.wordCount(text) }
}

enum DocumentLoader {
    enum LoadError: LocalizedError {
        case unreadable
        case empty

        var errorDescription: String? {
            switch self {
            case .unreadable: "That file couldn't be opened."
            case .empty: "No text was found in that file."
            }
        }
    }

    /// Reads PDFs (using OCR for scanned pages), images and plain text.
    static func load(_ url: URL) async throws -> LoadedDocument {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }

        let name = url.lastPathComponent
        let kind = url.pathExtension.lowercased()
        let pages: [String]
        switch kind {
        case "pdf":
            guard let document = PDFDocument(url: url) else { throw LoadError.unreadable }
            pages = try await readPages(of: document)
        case "txt", "text", "md":
            guard let text = try? String(contentsOf: url, encoding: .utf8) else { throw LoadError.unreadable }
            pages = [text]
        default:
            guard let data = try? Data(contentsOf: url), let image = UIImage(data: data) else { throw LoadError.unreadable }
            pages = [try await TextRecognizer.recognize(image)]
        }
        let cleaned = pages.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        guard cleaned.contains(where: { !$0.isEmpty }) else { throw LoadError.empty }
        return LoadedDocument(name: name, pages: cleaned)
    }

    static func load(image: UIImage, name: String) async throws -> LoadedDocument {
        let text = try await TextRecognizer.recognize(image).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { throw LoadError.empty }
        return LoadedDocument(name: name, pages: [text])
    }

    private static func readPages(of document: PDFDocument) async throws -> [String] {
        var pages: [String] = []
        for index in 0..<document.pageCount {
            guard let page = document.page(at: index) else { continue }
            let embedded = page.string?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if embedded.count > 20 {
                pages.append(embedded)
            } else {
                // A scanned page has no text layer, so read it as an image.
                let bounds = page.bounds(for: .mediaBox)
                let scale = 2.0
                let size = CGSize(width: bounds.width * scale, height: bounds.height * scale)
                let image = page.thumbnail(of: size, for: .mediaBox)
                pages.append(try await TextRecognizer.recognize(image))
            }
        }
        return pages
    }
}
