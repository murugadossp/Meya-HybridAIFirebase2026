import SwiftUI

struct TrackSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var date = Date.now
    @State private var paid = 0

    private let terms: OfferTerms
    private let onTrack: (String, Date, Int) -> Void

    init(record: ScanRecord, onTrack: @escaping (String, Date, Int) -> Void) {
        _name = State(initialValue: record.name)
        terms = record.terms
        self.onTrack = onTrack
    }

    private var paymentCount: Int { CommitmentSchedule(terms: terms, start: date)?.paymentCount ?? 1 }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Name", text: $name)
                    DatePicker("First payment", selection: $date, displayedComponents: .date)
                    Stepper("Payments made: \(paid)", value: $paid, in: 0...paymentCount)
                } footer: {
                    Text("Confirm the first billing date and how many payments you’ve already made.")
                }
            }
            .formStyle(.grouped)
            .navigationTitle("Save as Subscription")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        onTrack(trimmed.isEmpty ? "Subscription" : String(trimmed.prefix(120)), date, paid)
                    }
                    .fontWeight(.semibold)
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }
}
