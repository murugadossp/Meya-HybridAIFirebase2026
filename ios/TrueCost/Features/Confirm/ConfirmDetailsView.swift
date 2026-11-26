import SwiftUI

struct ConfirmDetailsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let onContinue: () -> Void

    var body: some View {
        @Bindable var model = model
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "Check 2 details") { SourceBadge(kind: model.mode.badge) }
                }

                Text("We found these, but the offer isn't clear. Confirm them so the total stays accurate.")
                    .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

                FindingCard {
                    HStack {
                        Text("Does it renew automatically?").font(.inter(16, weight: .medium))
                        Spacer(minLength: 8)
                        StatusLabel(text: "Unclear", kind: .question)
                    }
                    QuoteBlock(before: "…", highlight: "Plan may be renewed on expiry.")
                    TriSegment(label: "Auto renews", selection: $model.autoRenews)
                }

                FindingCard {
                    HStack {
                        Text("Is GST charged on the cancellation fee?").font(.inter(16, weight: .medium))
                        Spacer(minLength: 8)
                        StatusLabel(text: "Not found", kind: .question)
                    }
                    Text("The offer doesn't say. We'll show the fee without GST.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    TriSegment(label: "GST on fee", selection: $model.gstOnFee)
                }

                HStack {
                    Text("Price, lock-in, GST, cancellation fee").font(.inter(14, relativeTo: .subheadline))
                    Spacer(minLength: 8)
                    StatusLabel(text: "4 matched")
                }
                .tcCard(radius: TCMetric.rowRadius, padding: 16)

                Button("See the real cost", action: onContinue)
                    .buttonStyle(.tcPrimary)
                    .padding(.top, 12)

                MetaNote(text: "Unknown details stay unknown. We never guess them.")
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }
}
