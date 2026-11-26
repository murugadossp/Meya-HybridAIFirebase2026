import Testing
@testable import TrueCost

struct RedactorTests {
    @Test func masksPhonesEmailsAndNames() {
        let text = "Member: Priya M. Phone 98765 43210, email priya.m@example.com. Plan ₹999/month."
        let result = PersonalInfoRedactor.redact(text)
        #expect(!result.clean.contains("Priya"))
        #expect(!result.clean.contains("98765"))
        #expect(!result.clean.contains("example.com"))
        #expect(result.clean.contains("Member: [removed]"))
        #expect(result.removed.map(\.kind).contains(.name))
        #expect(result.removed.map(\.kind).contains(.phone))
        #expect(result.removed.map(\.kind).contains(.email))
    }

    @Test func leavesPricesAndTermsAlone() {
        let text = "₹999/month. Minimum commitment of 12 months. Prices exclusive of 18% GST. Fee ₹2,000. Total ₹14,145.84."
        let result = PersonalInfoRedactor.redact(text)
        #expect(result.clean == text)
        #expect(result.removed.isEmpty)
    }

    @Test func masksIdNumbers() {
        let result = PersonalInfoRedactor.redact("PAN ABCDE1234F and Aadhaar 1234 5678 9012 and card 4111 1111 1111 1111.")
        #expect(!result.clean.contains("ABCDE1234F"))
        #expect(!result.clean.contains("5678"))
        #expect(!result.clean.contains("4111"))
    }

    @Test func keepsTheSampleOfferIntact() {
        let text = ScanRecord.fitZoneSample.text
        #expect(PersonalInfoRedactor.redact(text).clean == text)
    }

    @Test func masksAPartlyMaskedPhone() {
        #expect(!PersonalInfoRedactor.redact("Phone: 98•••••210").clean.contains("98•"))
    }
}
