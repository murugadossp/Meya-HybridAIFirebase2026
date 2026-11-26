import SwiftUI

struct SettingsView: View {
    @Environment(AppModel.self) private var model
    @AppStorage("hasSeenWelcome") private var hasSeenWelcome = true
    @State private var confirmDelete = false

    var body: some View {
        @Bindable var model = model
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                ScreenHeader(title: "Settings", subtitle: "Choose where your offers are read", titleSize: 24) { EmptyView() }

                VStack(alignment: .leading, spacing: 12) {
                    Text("Scan mode").font(.inter(16, weight: .medium))
                    ModeSelector(selection: $model.mode)
                    Text(model.mode.summary)
                        .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                }
                .tcCard()

                HStack(spacing: 12) {
                    IconCircle(systemImage: CloudConfig.isConfigured ? "checkmark.icloud" : "icloud.slash")
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Cloud AI").font(.inter(14, weight: .medium, relativeTo: .subheadline))
                        Text(CloudConfig.isConfigured ? "Connected to the TrueCost Firebase project." : "Not set up in this build. Smart and Cloud scans need it.")
                            .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    }
                    Spacer(minLength: 8)
                    StatusLabel(text: CloudConfig.isConfigured ? "Ready" : "Off", kind: CloudConfig.isConfigured ? .matched : .question)
                }
                .tcCard(radius: TCMetric.rowRadius, padding: 16)
                .accessibilityElement(children: .combine)

                VStack(alignment: .leading, spacing: 8) {
                    Toggle(isOn: $model.simulateUnsupportedDevice) {
                        Text("Preview a phone without on-device AI").font(.inter(14, relativeTo: .subheadline))
                    }
                    .tint(.tcLime)
                    Text("Shows the fallback screen when you start a Private scan.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                }
                .tcCard(padding: 16)

                VStack(alignment: .leading, spacing: 10) {
                    Text("Your data").font(.inter(16, weight: .medium))
                    Text("\(model.history.count) saved scan\(model.history.count == 1 ? "" : "s") · \(model.commitments.count) tracked commitment\(model.commitments.count == 1 ? "" : "s")")
                        .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    Text("Everything is stored only on this phone. TrueCost has no account and uploads nothing.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                    Button("Delete everything on this phone", role: .destructive) { confirmDelete = true }
                        .font(.inter(14, weight: .medium, relativeTo: .subheadline))
                        .foregroundStyle(.tcAmber)
                        .padding(.top, 4)
                        .confirmationDialog("Delete all saved scans and commitments?", isPresented: $confirmDelete, titleVisibility: .visible) {
                            Button("Delete everything", role: .destructive) { Task { await model.deleteAllData() } }
                        } message: {
                            Text("This can't be undone.")
                        }
                }
                .tcCard(padding: 16)

                #if DEBUG
                VStack(alignment: .leading, spacing: 8) {
                    Toggle(isOn: $model.useDebugAnswers) {
                        Text("Developer: skip the AI").font(.inter(14, relativeTo: .subheadline))
                    }
                    .tint(.tcLime)
                    Text("Debug builds only. Answers from built-in examples so the screens can be tried where Apple Intelligence isn't available.")
                        .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                }
                .tcCard(padding: 16)
                #endif

                Button("Show the welcome screens again") { hasSeenWelcome = false }
                    .buttonStyle(.tcGhost)

                MetaNote(systemImage: "lock", text: "Private scans never leave this phone")
                    .padding(.top, 8)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.top, 8)
            .padding(.bottom, 24)
        }
        .tcScreen()
    }
}

/// Three segments with the selected one in lime (DESIGN.md mode selector).
struct ModeSelector: View {
    @Binding var selection: ScanMode

    var body: some View {
        HStack(spacing: 6) {
            ForEach(ScanMode.allCases) { mode in
                Button { selection = mode } label: {
                    Text(mode.rawValue)
                        .font(.inter(13, weight: selection == mode ? .semibold : .medium, relativeTo: .footnote))
                        .foregroundStyle(selection == mode ? Color.tcBlack : Color.tcWhite)
                        .frame(maxWidth: .infinity, minHeight: 40)
                        .background(selection == mode ? Color.tcLime : Color.tcChar2, in: Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selection == mode ? .isSelected : [])
            }
        }
        .sensoryFeedback(.selection, trigger: selection)
    }
}
