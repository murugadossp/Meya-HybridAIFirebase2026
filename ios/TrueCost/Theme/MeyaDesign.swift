import SwiftUI

enum MeyaDesign {
    static let background = Color(hex: 0x0B110D)
    static let panel = Color(hex: 0x171F19)
    static let raised = Color(hex: 0x202D23)
    static let line = Color(hex: 0x304036)
    static let muted = Color(hex: 0xAFBFB2)
    static let chartColors = [Color.tcLime, Color(hex: 0xB1DB90), Color(hex: 0xFFBD67), Color(hex: 0x6EB69B),
                              Color(hex: 0x9DBEE6), Color(hex: 0xD9B6E6), Color(hex: 0xE79785), Color(hex: 0xA3AC9D)]
    static let hero = LinearGradient(colors: [Color(hex: 0x223A28), Color(hex: 0x14221A)],
                                     startPoint: .topLeading, endPoint: .bottomTrailing)
}

extension View {
    func meyaPanel(padding: CGFloat = 18, fill: Color = MeyaDesign.panel) -> some View {
        self.padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(fill, in: .rect(cornerRadius: 22))
            .overlay {
                RoundedRectangle(cornerRadius: 22).strokeBorder(MeyaDesign.line)
                    .allowsHitTesting(false)
            }
    }

    func meyaPage() -> some View {
        frame(maxWidth: 560, alignment: .leading)
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .center)
    }
}

struct MeyaWordmark: View {
    var body: some View {
        HStack(spacing: 7) {
            Image(systemName: "sparkle")
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(.tcLime)
                .accessibilityHidden(true)
            Text("meya")
                .font(.system(.title2, design: .rounded, weight: .bold))
                .tracking(-0.7)
        }
        .accessibilityLabel("Meya")
    }
}

struct MeyaSpeechButton: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var dictation = LocalDictation()
    @Binding var text: String
    var onDictationChange: (Bool) -> Void = { _ in }
    /// When set, tapping the mic with nothing typed opens Talk to Meya instead of dictation.
    var onTalkWhenEmpty: (() -> Void)?

    private var talksInstead: Bool {
        onTalkWhenEmpty != nil && !dictation.isListening && !dictation.isStarting
            && text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        Button {
            if dictation.isListening || dictation.isStarting {
                dictation.stop()
            } else if talksInstead, let onTalkWhenEmpty {
                onTalkWhenEmpty()
            } else {
                Task { await dictation.start() }
            }
        } label: {
            Image(systemName: dictation.isListening ? "stop.fill" : talksInstead ? "waveform" : "mic")
                .font(.body.weight(.semibold))
                .frame(width: 44, height: 44)
                .foregroundStyle(dictation.isListening ? Color.tcBlack : Color.tcLime)
                .background(dictation.isListening ? Color.tcLime : MeyaDesign.raised, in: .circle)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(dictation.isListening || dictation.isStarting ? "Stop dictation" : talksInstead ? "Talk to Meya" : "Dictate")
        .onChange(of: dictation.transcript) { _, value in
            if !value.isEmpty { text = value }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { dictation.stop() }
        }
        .onChange(of: dictation.isListening || dictation.isStarting) { _, active in
            onDictationChange(active)
        }
        .onDisappear {
            dictation.stop()
            onDictationChange(false)
        }
        .alert("Dictation unavailable", isPresented: Binding(
            get: { dictation.message != nil },
            set: { if !$0 { dictation.message = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(dictation.message ?? "")
        }
    }
}
