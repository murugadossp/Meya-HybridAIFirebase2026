import SwiftUI

struct EvidenceView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                HStack {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    Spacer()
                    Text("Where it says that").font(.display(20, relativeTo: .title3)).tracking(-0.4)
                    Spacer()
                    Color.clear.frame(width: 44, height: 44)
                }

                OfferPaper(offer: model.offer, highlighted: [.lockIn, .gst, .cancellationFee], emphasised: .gst)

                VStack(spacing: 8) {
                    ForEach(model.offer.evidence) { item in
                        FindingCard(borderColor: item.emphasised ? .tcAmber : nil) {
                            HStack {
                                Text(item.title).font(.inter(16, weight: .medium))
                                Spacer(minLength: 8)
                                StatusLabel(text: "Source matched")
                            }
                            Text(item.detail).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                        }
                    }
                }

                MetaNote(text: "Read on-device by Apple Foundation Models · via Firebase AI Logic")
                    .padding(.top, 8)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }
}
