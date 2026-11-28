import SwiftUI

/// The Talk to Meya sheet: a pulsing orb, the voice in use, live transcripts, and any offer waiting for confirmation.
struct MeyaLiveTalkSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    /// Nil where the sheet can't open a Reveal, so the card hides that button.
    var onOpenReveal: ((ScanRecord) -> Void)?

    var body: some View {
        NavigationStack {
            ScrollView {
                if let agent = model.liveTalk {
                    VStack(alignment: .leading, spacing: 18) {
                        SpeechBadge(text: agent.voiceLabel)
                        orb(agent)
                        Text(statusText(agent.phase))
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .accessibilityAddTraits(.updatesFrequently)
                        if let toolName = agent.toolName {
                            Label("Swift tool: \(toolName)", systemImage: "bolt.fill")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(.tcLime)
                                .padding(.horizontal, 10).padding(.vertical, 5)
                                .background(MeyaDesign.raised, in: .capsule)
                                .frame(maxWidth: .infinity)
                        }
                        transcript(agent)
                        if let offer = agent.tools.pendingOffer {
                            PendingOfferCard(
                                offer: offer,
                                onConfirm: { Task { await agent.tools.savePendingOfferFromTap() } },
                                onOpenReveal: revealAction(offer)
                            )
                        }
                        Button(agent.isActive ? "End live talk" : "Close", systemImage: agent.isActive ? "stop.fill" : "xmark") {
                            dismiss()
                        }
                        .buttonStyle(.tcPrimary)
                    }
                    .meyaPage()
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(.top, 80)
                }
            }
            .background(MeyaDesign.background.ignoresSafeArea())
            .navigationTitle("Talk to Meya")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .task {
            model.startLiveTalk()
            await model.liveTalk?.start()
        }
        .onDisappear { model.endLiveTalk() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { model.liveTalk?.end(reason: "Talk ended when Meya went to the background.") }
        }
    }

    private func revealAction(_ offer: PendingLiveOffer) -> (() -> Void)? {
        guard let onOpenReveal else { return nil }
        return { onOpenReveal(offer.record) }
    }

    private func orb(_ agent: MeyaLiveVoiceAgent) -> some View {
        ZStack {
            Circle()
                .fill(MeyaDesign.raised)
                .frame(width: 180, height: 180)
            Image(systemName: "waveform")
                .font(.system(size: 60, weight: .semibold))
                .foregroundStyle(.tcLime)
                .symbolEffect(.variableColor.iterative, isActive: agent.phase == .listening || agent.phase == .speaking)
                .accessibilityHidden(true)
        }
        .frame(maxWidth: .infinity)
        .scaleEffect(agent.phase == .speaking ? 1.06 : 1)
        .animation(.bouncy, value: agent.phase)
    }

    @ViewBuilder private func transcript(_ agent: MeyaLiveVoiceAgent) -> some View {
        if !agent.userLine.isEmpty || !agent.meyaLine.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                if !agent.userLine.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("You").font(.caption.weight(.semibold)).foregroundStyle(MeyaDesign.muted)
                        Text(agent.userLine)
                    }
                }
                if !agent.meyaLine.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Meya").font(.caption.weight(.semibold)).foregroundStyle(.tcLime)
                        Text(agent.meyaLine)
                    }
                }
            }
            .meyaPanel()
        }
    }

    private func statusText(_ phase: MeyaLiveVoiceAgent.Phase) -> String {
        switch phase {
        case .connecting: "Connecting…"
        case .listening: "Listening"
        case .speaking: "Meya is speaking"
        case .ended(let reason), .failed(let reason): reason
        }
    }
}
