import SwiftUI

struct DeepAuditView: View {
    @State private var path: [AuditRoute] = []
    @State private var showConsent = false
    @State private var confirmed = false

    enum AuditRoute: Hashable { case results }

    var body: some View {
        NavigationStack(path: $path) {
            VStack(alignment: .leading, spacing: 14) {
                ScreenHeader(title: "Deep audit") { SourceBadge(kind: .cloud) }

                HStack(spacing: 14) {
                    IconCircle(systemImage: "doc")
                    VStack(alignment: .leading, spacing: 2) {
                        Text("FitZone_Terms.pdf").font(.inter(16, weight: .medium))
                        Text("4 pages · too long for on-device AI")
                            .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    }
                }
                .tcCard()
                .accessibilityElement(children: .combine)

                Text("Long contracts need the cloud model. Nothing is sent until you allow it.")
                    .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

                Spacer(minLength: 0)

                Button("Review what will be sent") { showConsent = true }
                    .buttonStyle(.tcPrimary)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.vertical, 12)
            .tcScreen()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: AuditRoute.self) { _ in AuditResultsView() }
            .sheet(isPresented: $showConsent, onDismiss: {
                if confirmed {
                    confirmed = false
                    path.append(.results)
                }
            }) {
                ConsentSheet(
                    onAllow: { confirmed = true; showConsent = false },
                    onKeepOnDevice: { showConsent = false }
                )
            }
        }
    }
}

private struct ConsentSheet: View {
    let onAllow: () -> Void
    let onKeepOnDevice: () -> Void
    @State private var allowed = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Send to cloud for a deep audit?")
                .font(.display(20, relativeTo: .title3)).tracking(-0.4)
            Text("We flagged details that look personal. Check this preview and remove anything else before sending.")
                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

            VStack(alignment: .leading, spacing: 4) {
                (Text("Member: ") + Text("Priya M.").strikethrough().foregroundStyle(Color(hex: 0x666666)) + Text(" [removed]"))
                (Text("Phone: ") + Text("98•••••210").strikethrough().foregroundStyle(Color(hex: 0x666666)) + Text(" [removed]"))
                Text("Contract text: 4 pages, 2,940 words")
            }
            .font(.inter(13, relativeTo: .footnote))
            .lineSpacing(4)
            .foregroundStyle(.tcGrey)
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.tcBlack, in: RoundedRectangle(cornerRadius: 18, style: .continuous))

            Button("Allow and audit") {
                allowed = true
                onAllow()
            }
            .buttonStyle(.tcPrimary)
            .sensoryFeedback(.success, trigger: allowed)

            Button("Keep on device", action: onKeepOnDevice)
                .buttonStyle(.tcGhost)
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.top, 28)
        .padding(.bottom, 12)
        .frame(maxHeight: .infinity, alignment: .top)
        .foregroundStyle(.tcWhite)
        .font(.inter(16))
        .presentationBackground(Color.tcChar)
        .presentationCornerRadius(32)
        .presentationDetents([.height(440)])
        .presentationDragIndicator(.visible)
    }
}
