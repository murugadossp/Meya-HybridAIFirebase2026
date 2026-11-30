import SwiftUI
import UserNotifications

struct RemindersView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var denied = false
    var showsClose = false

    private var upcoming: [Upcoming] {
        model.commitments.flatMap { item -> [Upcoming] in
            guard let schedule = item.schedule else { return [] }
            var events: [Upcoming] = []
            if let next = schedule.nextPayment() {
                events.append(Upcoming(itemID: item.id, name: item.name, date: next.date,
                                       detail: "Payment · \(Money.format(next.paise, trimmed: true))",
                                       kind: .payment, enabled: item.remindersOn))
            }
            if let cancel = schedule.cancelBy, DayCount.days(to: cancel) >= 0 {
                events.append(Upcoming(itemID: item.id, name: item.name, date: cancel,
                                       detail: "Cancel-by date", kind: .cancellation, enabled: item.remindersOn))
            }
            return events
        }.sorted { $0.date < $1.date }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Payment and cancellation dates from your saved subscriptions.")
                    .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                if denied {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Notifications are off. You can still see upcoming dates here.")
                            .foregroundStyle(.tcAmber)
                        Button("Open notification settings", systemImage: "gearshape") {
                            if let url = URL(string: UIApplication.openNotificationSettingsURLString) { openURL(url) }
                        }
                    }
                    .meyaPanel()
                }
                if upcoming.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Label("Nothing coming up", systemImage: "bell")
                            .font(.headline)
                        Text("Save a subscription from a TrueCost reveal to see its dates here.")
                            .font(.subheadline).foregroundStyle(MeyaDesign.muted)
                    }
                    .meyaPanel()
                }

                ForEach(upcoming) { event in
                    NavigationLink {
                        CommitmentDetailView(id: event.itemID)
                    } label: {
                        HStack(spacing: 12) {
                            IconCircle(systemImage: event.kind == .payment ? "calendar" : "bell", size: 40)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(event.name).font(.headline)
                                Text(event.detail).font(.subheadline).foregroundStyle(MeyaDesign.muted)
                                Text(event.enabled ? "Reminders on" : "Reminders off")
                                    .font(.caption).foregroundStyle(MeyaDesign.muted)
                            }
                            Spacer(minLength: 4)
                            Text(event.date.formatted(.dateTime.day().month(.abbreviated)))
                                .font(.subheadline).foregroundStyle(event.kind == .payment ? Color.tcWhite : Color.tcAmber)
                        }
                        .meyaPanel(padding: 12)
                    }
                    .buttonStyle(.plain)
                }
            }
            .meyaPage()
        }
        .background(MeyaDesign.background.ignoresSafeArea())
        .navigationTitle("Reminders")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .toolbar {
            if showsClose {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
            }
        }
        .task {
            denied = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus == .denied
        }
    }
}

private struct Upcoming: Identifiable {
    enum Kind: String { case payment, cancellation }

    var itemID: UUID
    var name: String
    var date: Date
    var detail: String
    var kind: Kind
    var enabled: Bool
    var id: String { "\(itemID)-\(kind.rawValue)" }
}
