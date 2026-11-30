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
                        #if DEBUG
                        Text("Debug: mic taps \(agent.micTapCalls) · convert failed \(agent.micConvertFailures) · mic chunks sent \(agent.sentMicChunks)\nserver messages \(agent.receivedMessages) · audio chunks played \(agent.playedChunks)\nengine running \(agent.engineRunning ? "yes" : "no") · restarts \(agent.engineRestarts)\nmic level \(String(format: "%.4f", agent.micPeak))\n\(agent.micFormatLabel)")
                            .font(.footnote.monospacedDigit())
                            .foregroundStyle(MeyaDesign.muted)
                            .frame(maxWidth: .infinity)
                        #endif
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
                } else if !model.liveTalkAllowed {
                    unavailable
                } else if !MeyaVoicePreferences.liveConsentGiven {
                    disclosure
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
            // The first session waits for the disclosure. Later ones start as soon as the sheet opens.
            guard model.liveTalkAllowed, MeyaVoicePreferences.liveConsentGiven else { return }
            await startSession()
        }
        .onDisappear { model.endLiveTalk() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { model.liveTalk?.end(reason: "Talk ended when Meya went to the background.") }
        }
    }

    private func startSession() async {
        model.startLiveTalk()
        await model.liveTalk?.start()
    }

    private var unavailable: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Talk live is off", systemImage: "waveform.slash")
                .font(.headline)
            Text("Turn on cloud AI and Gemini voice in Settings to talk with Meya. Your microphone stays off until then.")
                .font(.subheadline).foregroundStyle(MeyaDesign.muted)
        }
        .meyaPanel()
        .meyaPage()
    }

    /// Shown once before the first Live session: the microphone audio and the summaries Meya can read go to Gemini.
    private var disclosure: some View {
        VStack(alignment: .leading, spacing: 14) {
            Label("Before you talk", systemImage: "hand.raised")
                .font(.headline)
            Text("Talk to Meya streams your voice to Google’s Gemini service through Firebase AI Logic while you talk. Meya can also read your spending totals, saved subscriptions and cloud-scanned offers to answer. Private scans never leave this phone.")
                .font(.subheadline).foregroundStyle(MeyaDesign.muted)
            Text("This approval also covers Gemini voice for summaries. Each session ends after 3 minutes. You won’t be asked again. Withdraw it any time in Settings.")
                .font(.footnote).foregroundStyle(MeyaDesign.muted)
            Button("Allow and start talking", systemImage: "waveform") {
                // One approval covers Live Talk and summaries, so record both.
                MeyaVoicePreferences.liveConsentSeen = true
                MeyaVoicePreferences.cloudConsentSeen = true
                Task { await startSession() }
            }
            .buttonStyle(.tcPrimary)
            Button("Not now") { dismiss() }
                .frame(maxWidth: .infinity, minHeight: 44)
                .buttonStyle(.bordered)
        }
        .meyaPanel()
        .meyaPage()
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
