import Foundation

/// Keeps finished scans and tracked commitments on the phone, in the app's private folder. Nothing is uploaded.
struct LocalStore<Item: Codable> {
    let filename: String

    private var url: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        return base.appending(path: filename)
    }

    /// `nil` when nothing has been saved yet, so first launch can seed an example.
    func load() -> [Item]? {
        excludeFromBackup()
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder.store.decode([Item].self, from: data)
    }

    func save(_ items: [Item]) {
        try? write(items)
    }

    func write(_ items: [Item]) throws {
        let data = try JSONEncoder.store.encode(items)
        try data.write(to: url, options: [.atomic, .completeFileProtection])
        // An atomic write makes a new file, so the backup setting is applied again after each write.
        excludeFromBackup()
    }

    /// Scans, offer text and expense notes stay out of iCloud Backup, so they never leave the phone that way.
    private func excludeFromBackup() {
        var file = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? file.setResourceValues(values)
    }
}

extension JSONEncoder {
    static var store: JSONEncoder {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        return encoder
    }
}

extension JSONDecoder {
    static var store: JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return decoder
    }
}
