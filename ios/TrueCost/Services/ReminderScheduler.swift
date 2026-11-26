import Foundation
import UserNotifications

/// Local reminders only. They are scheduled on this phone and nothing is sent anywhere.
enum ReminderScheduler {
    private static let prefix = "commitment."

    static func requestPermission() async -> Bool {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        switch settings.authorizationStatus {
        case .authorized, .provisional, .ephemeral: return true
        case .notDetermined: return (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
        default: return false
        }
    }

    /// A reminder three days before the cancel-by date, and one the day before the next payment.
    static func schedule(_ commitment: TrackedCommitment, calendar: Calendar = .current) async {
        await cancel(commitment)
        guard commitment.remindersOn, let schedule = commitment.schedule else { return }
        let center = UNUserNotificationCenter.current()

        if let cancelBy = schedule.cancelBy, let when = reminderDate(for: cancelBy, daysBefore: 3, calendar: calendar) {
            let content = UNMutableNotificationContent()
            content.title = "Cancel \(commitment.name) soon?"
            content.body = "It renews automatically on \(cancelBy.formatted(.dateTime.day().month(.wide))). Cancel before then to avoid another term."
            content.sound = .default
            try? await center.add(request("\(prefix)\(commitment.id).cancel", content, when, calendar))
        }
        if let next = schedule.nextPayment(), let when = reminderDate(for: next.date, daysBefore: 1, calendar: calendar) {
            let content = UNMutableNotificationContent()
            content.title = "\(commitment.name) payment tomorrow"
            content.body = "\(Money.format(next.paise)) is due on \(next.date.formatted(.dateTime.day().month(.wide)))."
            content.sound = .default
            try? await center.add(request("\(prefix)\(commitment.id).payment", content, when, calendar))
        }
    }

    static func cancel(_ commitment: TrackedCommitment) async {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [
            "\(prefix)\(commitment.id).cancel", "\(prefix)\(commitment.id).payment",
        ])
    }

    /// 9:00 in the morning, `daysBefore` days ahead of the date. Dates already past give `nil`.
    static func reminderDate(for date: Date, daysBefore: Int, now: Date = .now, calendar: Calendar = .current) -> Date? {
        guard let day = calendar.date(byAdding: .day, value: -daysBefore, to: calendar.startOfDay(for: date)),
              let nineAM = calendar.date(bySettingHour: 9, minute: 0, second: 0, of: day), nineAM > now else { return nil }
        return nineAM
    }

    private static func request(_ id: String, _ content: UNNotificationContent, _ date: Date, _ calendar: Calendar) -> UNNotificationRequest {
        let parts = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: date)
        return UNNotificationRequest(identifier: id, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: parts, repeats: false))
    }
}
