import SwiftUI

struct AuditResultsView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                ScreenHeader(title: "Audit results") { SourceBadge(kind: .cloud) }

                HeroCard {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("FitZone_Terms.pdf · 4 pages")
                            .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                        Text("3 terms not in the ad")
                            .font(.display(30, relativeTo: .title)).tracking(-0.6)
                        Text("Compared against the ₹999/month offer you scanned")
                            .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    }
                }

                ForEach(AuditFinding.samples) { finding in
                    FindingCard {
                        HStack {
                            Text(finding.title).font(.inter(16, weight: .medium))
                            Spacer(minLength: 8)
                            Text("Page \(finding.page)").font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                        }
                        if let quote = finding.quote {
                            QuoteBlock(before: finding.before, highlight: quote, after: finding.after)
                        }
                    }
                }

                MetaNote(text: "Analysed in the cloud by Gemini · via Firebase AI Logic · sent with your approval")
                    .padding(.top, 8)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
        }
        .tcScreen()
        .toolbar(.hidden, for: .tabBar)
    }
}
