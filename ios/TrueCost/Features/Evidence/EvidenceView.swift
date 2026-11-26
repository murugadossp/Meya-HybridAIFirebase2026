import SwiftUI

struct EvidenceView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss

    private var session: ScanSession { model.session }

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

                OfferPaper(text: session.text, highlights: session.highlights, emphasised: .tax)

                VStack(spacing: 8) {
                    ForEach(session.evidenceRows) { row in
                        FindingCard(borderColor: row.emphasised ? .tcAmber : nil) {
                            HStack(alignment: .top) {
                                Text(row.title).font(.inter(16, weight: .medium))
                                Spacer(minLength: 8)
                                statusLabel(row.status)
                            }
                            Text(row.detail).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                            if !row.quote.isEmpty {
                                Text("“\(row.quote)”")
                                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                            }
                        }
                    }
                }

                MetaNote(text: footnote).padding(.top, 8)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
    }

    @ViewBuilder
    private func statusLabel(_ status: EvidenceStatus) -> some View {
        switch status {
        case .sourceMatched: StatusLabel(text: "Source matched")
        case .needsConfirmation: StatusLabel(text: "Needs confirmation", kind: .question)
        case .enteredByYou: StatusLabel(text: "Your entry")
        }
    }

    private var footnote: String {
        switch session.source {
        case .onDevice: "Read on-device by Apple Foundation Models"
        case .cloud: "Analysed in the cloud · sent with your approval"
        }
    }
}
