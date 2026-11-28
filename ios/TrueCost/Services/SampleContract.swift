import Foundation

enum SampleContract {
    static let name = "FitZone_Terms.pdf"

    /// Four pages of a made-up membership contract, for trying the audit without a real file.
    static let document = LoadedDocument(name: name, pages: [
        "FitZone Membership Agreement\n\nWelcome to FitZone. This agreement sets out the terms of your membership. Please read it carefully before you sign.\n\nMembership fee: ₹999/month for the standard plan. Facilities include the gym floor, group classes and locker rooms.",
        "Fees and tax\n\nAll prices are exclusive of 18% GST, which is added to every invoice. Members who join agree to a minimum commitment of 12 months from the date of joining.\n\nAn annual facility maintenance fee of ₹1,500 is payable at joining. Payment is taken on the same date each month by standing instruction.",
        "Renewal\n\nAt the end of the commitment, membership renews automatically for a further 12 months unless cancelled in writing 30 days before expiry.\n\nCancellation before the end of the commitment attracts an additional ₹2,000 fee.",
        "General\n\nFreeze requests are limited to 30 days in any year. FitZone may change class timetables without notice. This agreement is governed by the laws of India.",
    ])
}
