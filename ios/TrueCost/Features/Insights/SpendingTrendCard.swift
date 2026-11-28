import Charts
import SwiftUI

struct SpendingTrendCard: View {
    var summary: SpendingSummary
    var compact = false

    var body: some View {
        VStack(alignment: .leading, spacing: compact ? 7 : 12) {
            Text(compact ? "LAST FOUR WEEKS" : "Spending trend")
                .font(compact ? .caption2.weight(.bold) : .headline)
                .tracking(compact ? 1.2 : 0)
                .foregroundStyle(compact ? MeyaDesign.muted : Color.tcWhite)

            Text(Money.format(summary.total, trimmed: true))
                .font(.display(compact ? 40 : 36, relativeTo: .largeTitle))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.65)
                .accessibilityLabel("\(Money.format(summary.total, trimmed: true)) recorded spending")

            if compact {
                Text(summary.entries.count == 1 ? "1 expense recorded" : "\(summary.entries.count) expenses recorded")
                    .font(.caption)
                    .foregroundStyle(MeyaDesign.muted)
            } else {
                Text("Last four weeks")
                    .font(.subheadline)
                    .foregroundStyle(MeyaDesign.muted)
            }

            if !summary.entries.isEmpty {
                chart
            }

            if let comparison = summary.comparison {
                Text(comparison)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.tcLime)
            } else if summary.entries.isEmpty {
                Text("Add an expense to see your spending trend.")
                    .font(.caption)
                    .foregroundStyle(MeyaDesign.muted)
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(MeyaDesign.hero, in: .rect(cornerRadius: 24))
        .overlay { RoundedRectangle(cornerRadius: 24).strokeBorder(MeyaDesign.line).allowsHitTesting(false) }
    }

    private var chart: some View {
        ZStack {
            Chart(Array(summary.weeks.enumerated()), id: \.element.id) { index, week in
                let label = "Week \(index + 1)"
                let rupees = Double(week.total) / 100
                AreaMark(x: .value("Week", label), y: .value("Rupees", rupees))
                    .interpolationMethod(.monotone)
                    .foregroundStyle(.linearGradient(colors: [.tcLime.opacity(0.34), .tcLime.opacity(0.02)],
                                                    startPoint: .top, endPoint: .bottom))
                LineMark(x: .value("Week", label), y: .value("Rupees", rupees))
                    .interpolationMethod(.monotone)
                    .foregroundStyle(.tcLime)
                    .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round))
                if !compact {
                    PointMark(x: .value("Week", label), y: .value("Rupees", rupees))
                        .foregroundStyle(.tcLime)
                }
            }
            .chartXAxis(compact ? .hidden : .automatic)
            .chartYAxis(.hidden)
            .frame(height: compact ? 38 : 126)
            .accessibilityHidden(true)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Spending by week")
        .accessibilityValue(summary.weeks.enumerated().map { index, week in
            "Week \(index + 1): \(Money.format(week.total, trimmed: true))"
        }.joined(separator: ", "))
    }
}
