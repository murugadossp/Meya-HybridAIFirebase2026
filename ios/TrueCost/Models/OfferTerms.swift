import Foundation

enum BillingPeriod: String, Codable, CaseIterable {
    case monthly, yearly
    case oneTime = "one_time"
}

enum Currency: String, Codable {
    case inr = "INR", usd = "USD", aud = "AUD", other = "OTHER"
}

/// Field names as they appear in shared/offer.schema.json.
enum TermField: String, CaseIterable {
    case currency
    case advertisedPrice = "advertised_price"
    case billingPeriod = "billing_period"
    case minimumCommitmentMonths = "minimum_commitment_months"
    case introPrice = "intro_price"
    case introMonths = "intro_months"
    case taxExcludedPercent = "tax_excluded_percent"
    case cancellationFee = "cancellation_fee"
    case autoRenews = "auto_renews"
}

struct TermEvidence: Codable, Equatable {
    var field: String
    var quote: String
}

/// The terms the AI extracts from an offer. `nil` always means "not stated", never zero.
struct OfferTerms: Codable, Equatable {
    var currency: Currency?
    var advertisedPrice: Double?
    var billingPeriod: BillingPeriod?
    var minimumCommitmentMonths: Int?
    var introPrice: Double?
    var introMonths: Int?
    var taxExcludedPercent: Double?
    var cancellationFee: Double?
    var autoRenews: Bool?
    var evidence: [TermEvidence] = []

    enum CodingKeys: String, CodingKey {
        case currency
        case advertisedPrice = "advertised_price"
        case billingPeriod = "billing_period"
        case minimumCommitmentMonths = "minimum_commitment_months"
        case introPrice = "intro_price"
        case introMonths = "intro_months"
        case taxExcludedPercent = "tax_excluded_percent"
        case cancellationFee = "cancellation_fee"
        case autoRenews = "auto_renews"
        case evidence
    }

    init(
        currency: Currency? = nil, advertisedPrice: Double? = nil, billingPeriod: BillingPeriod? = nil,
        minimumCommitmentMonths: Int? = nil, introPrice: Double? = nil, introMonths: Int? = nil,
        taxExcludedPercent: Double? = nil, cancellationFee: Double? = nil, autoRenews: Bool? = nil,
        evidence: [TermEvidence] = []
    ) {
        self.currency = currency
        self.advertisedPrice = advertisedPrice
        self.billingPeriod = billingPeriod
        self.minimumCommitmentMonths = minimumCommitmentMonths
        self.introPrice = introPrice
        self.introMonths = introMonths
        self.taxExcludedPercent = taxExcludedPercent
        self.cancellationFee = cancellationFee
        self.autoRenews = autoRenews
        self.evidence = evidence
    }

    /// Lenient decoding: models sometimes drop a key or use an unknown enum value. Both become `nil`.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        currency = (try? c.decodeIfPresent(Currency.self, forKey: .currency)) ?? nil
        advertisedPrice = (try? c.decodeIfPresent(Double.self, forKey: .advertisedPrice)) ?? nil
        billingPeriod = (try? c.decodeIfPresent(BillingPeriod.self, forKey: .billingPeriod)) ?? nil
        minimumCommitmentMonths = (try? c.decodeIfPresent(Int.self, forKey: .minimumCommitmentMonths)) ?? nil
        introPrice = (try? c.decodeIfPresent(Double.self, forKey: .introPrice)) ?? nil
        introMonths = (try? c.decodeIfPresent(Int.self, forKey: .introMonths)) ?? nil
        taxExcludedPercent = (try? c.decodeIfPresent(Double.self, forKey: .taxExcludedPercent)) ?? nil
        cancellationFee = (try? c.decodeIfPresent(Double.self, forKey: .cancellationFee)) ?? nil
        autoRenews = (try? c.decodeIfPresent(Bool.self, forKey: .autoRenews)) ?? nil
        evidence = (try? c.decodeIfPresent([TermEvidence].self, forKey: .evidence)) ?? []
    }

    /// False for a scan where nothing was found, such as text that isn't an offer.
    var hasAnyValue: Bool { TermField.allCases.contains(where: hasValue) }

    func hasValue(_ field: TermField) -> Bool {
        switch field {
        case .currency: currency != nil
        case .advertisedPrice: advertisedPrice != nil
        case .billingPeriod: billingPeriod != nil
        case .minimumCommitmentMonths: minimumCommitmentMonths != nil
        case .introPrice: introPrice != nil
        case .introMonths: introMonths != nil
        case .taxExcludedPercent: taxExcludedPercent != nil
        case .cancellationFee: cancellationFee != nil
        case .autoRenews: autoRenews != nil
        }
    }

    mutating func clear(_ field: TermField) {
        switch field {
        case .currency: currency = nil
        case .advertisedPrice: advertisedPrice = nil
        case .billingPeriod: billingPeriod = nil
        case .minimumCommitmentMonths: minimumCommitmentMonths = nil
        case .introPrice: introPrice = nil
        case .introMonths: introMonths = nil
        case .taxExcludedPercent: taxExcludedPercent = nil
        case .cancellationFee: cancellationFee = nil
        case .autoRenews: autoRenews = nil
        }
    }

    func quote(for field: TermField) -> String {
        evidence.first { $0.field == field.rawValue }?.quote.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }
}
