import SwiftUI

struct SettingsView: View {
    @Environment(AppModel.self) private var model
    @AppStorage("hasSeenWelcome") private var hasSeenWelcome = true
    @AppStorage(SpeechVoiceCatalog.preferenceKey) private var voiceID = ""
    @State private var confirmDelete = false
    @State private var deleteError = false

    var body: some View {
        @Bindable var model = model
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    ScreenHeader(title: "Settings", subtitle: "Privacy and how Meya reads your offers", titleSize: 34) { EmptyView() }

                    VStack(alignment: .leading, spacing: 10) {
                        Toggle("Allow cloud AI", isOn: $model.cloudAllowed)
                            .font(.headline)
                        Text("You review the masked text and approve each cloud send. With this off, Meya reads only on this phone.")
                            .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                        if !CloudConfig.isConfigured {
                            Text("Cloud AI isn’t configured in this build.").font(.caption).foregroundStyle(.tcAmber)
                        }
                    }
                    .meyaPanel()

                    VStack(alignment: .leading, spacing: 8) {
                        Picker("Default scan", selection: $model.defaultMode) {
                            ForEach(model.availableModes) { Text($0.rawValue).tag($0) }
                        }
                        .font(.headline)
                        .pickerStyle(.menu)
                        .disabled(!model.cloudAllowed)
                        Text(model.defaultMode.summary).font(.subheadline).foregroundStyle(MeyaDesign.muted)
                    }
                    .meyaPanel()

                    NavigationLink {
                        VoiceSettingsView()
                    } label: {
                        settingRow("Spoken voice", subtitle: SpeechVoiceCatalog.selectedVoice(identifier: voiceID)?.name ?? "Automatic",
                                   icon: "speaker.wave.2")
                    }
                    .buttonStyle(.plain)

                    NavigationLink {
                        RemindersView()
                    } label: {
                        settingRow("Reminders", subtitle: "Payments and cancel-by dates", icon: "bell")
                    }
                    .buttonStyle(.plain)

                    NavigationLink {
                        TermsOfUseView()
                    } label: {
                        settingRow("Terms of use", subtitle: nil, icon: "doc.text")
                    }
                    .buttonStyle(.plain)

                    VStack(alignment: .leading, spacing: 10) {
                        Text("Your data").font(.headline)
                        Text("\(model.expenses.count) \(model.expenses.count == 1 ? "expense" : "expenses") · \(model.history.count) \(model.history.count == 1 ? "saved scan" : "saved scans") · \(model.commitments.count) \(model.commitments.count == 1 ? "commitment" : "commitments")")
                            .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                        Text("Meya has no account. Your saved records are stored on this phone.")
                            .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                        Button("Delete everything on this phone", role: .destructive) { confirmDelete = true }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.tcAmber)
                            .padding(.vertical, 6)
                            .confirmationDialog("Delete all saved scans, expenses and commitments?", isPresented: $confirmDelete, titleVisibility: .visible) {
                                Button("Delete everything", role: .destructive) {
                                    Task {
                                        do { try await model.deleteAllData() } catch { deleteError = true }
                                    }
                                }
                            } message: {
                                Text("This also removes their reminders. This can’t be undone.")
                            }
                    }
                    .meyaPanel()

                    #if DEBUG
                    VStack(alignment: .leading, spacing: 8) {
                        Toggle("Developer: skip the AI", isOn: $model.useDebugAnswers)
                        Text("Use built-in offer answers to try screens in the simulator.")
                            .font(.caption).foregroundStyle(MeyaDesign.muted)
                        Toggle("Preview a phone without on-device AI", isOn: $model.simulateUnsupportedDevice)
                    }
                    .meyaPanel()
                    #endif

                    Button("Show welcome again") {
                        model.selectedTab = .home
                        hasSeenWelcome = false
                    }
                    .buttonStyle(.tcGhost)
                }
                .meyaPage()
            }
            .background(MeyaDesign.background.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
            .alert("Couldn’t delete saved data", isPresented: $deleteError) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("Try again to remove your local records.")
            }
        }
    }

    private func settingRow(_ title: String, subtitle: String?, icon: String) -> some View {
        HStack(spacing: 12) {
            IconCircle(systemImage: icon, size: 38, fill: MeyaDesign.raised, tint: .tcLime)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline)
                if let subtitle { Text(subtitle).font(.subheadline).foregroundStyle(MeyaDesign.muted) }
            }
            Spacer()
            Image(systemName: "chevron.right").font(.caption).foregroundStyle(MeyaDesign.muted)
        }
        .meyaPanel(padding: 14)
    }
}

private struct TermsOfUseView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                section("Check the original",
                        "Meya helps read offers and organise your spending. Review the original document and confirm amounts and dates before making a purchase or cancelling an agreement.")
                section("Your records",
                        "Expenses, scans, and tracked commitments are stored on this phone. Remove them from Settings at any time.")
                section("When you use cloud AI",
                        "Meya shows the text for you to review and edit. If you approve, the selected text is sent to Gemini through Firebase AI Logic to perform the analysis.")
                section("Reminders",
                        "Payment and cancellation reminders use the dates in your saved commitments. Confirm the dates with the provider and make any changes directly with them.")
            }
            .meyaPage()
        }
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle("Terms of use")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
    }

    private func section(_ title: String, _ body: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.headline).accessibilityAddTraits(.isHeader)
            Text(body).font(.subheadline).foregroundStyle(MeyaDesign.muted)
        }
        .meyaPanel()
    }
}

/// Three segments with the selected one in lime (DESIGN.md mode selector).
struct ModeSelector: View {
    @Binding var selection: ScanMode
    var modes = ScanMode.allCases

    var body: some View {
        HStack(spacing: 6) {
            ForEach(modes) { mode in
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
