import SwiftUI

/// Roadmap screen: not part of the MVP.
struct CommitmentsView: View {
    @Environment(AppModel.self) private var model
    @State private var path: [Commitment] = []
    @State private var filter = "All"
    @State private var remindersOn = false

    private let commitments = Commitment.samples

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(spacing: 12) {
                    ScreenHeader(title: "My commitments", subtitle: "Everything you've signed up for", titleSize: 24) {
                        Button {
                            remindersOn.toggle()
                        } label: {
                            Image(systemName: remindersOn ? "bell.fill" : "bell")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(remindersOn ? Color.tcLime : Color.tcWhite)
                                .frame(width: 44, height: 44)
                                .background(Color.tcChar2, in: Circle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Reminders")
                        .accessibilityValue(remindersOn ? "On" : "Off")
                        .sensoryFeedback(.selection, trigger: remindersOn)
                    }

                    HeroCard(trend: "1 cancel-by soon", trendIsAmber: true) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Real monthly cost").font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                            AmountText("₹3,933", size: 40).padding(.top, 2)
                            Text("₹47,193 / year · 4 active · incl. GST")
                                .font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                            HStack(spacing: 12) {
                                Menu {
                                    Picker("Category", selection: $filter) {
                                        ForEach(filterItems, id: \.self) { Text($0).tag($0) }
                                    }
                                } label: {
                                    Image(systemName: "line.3.horizontal.decrease")
                                        .font(.system(size: 20, weight: .semibold))
                                        .foregroundStyle(.tcWhite)
                                        .frame(width: 52, height: 52)
                                        .background(Color.tcChar2, in: Circle())
                                }
                                .accessibilityLabel("Filter")
                                Button("+ Scan an offer") {
                                    model.pendingScan = true
                                    model.selectedTab = .home
                                }
                                .buttonStyle(.tcPrimary)
                            }
                            .padding(.top, 16)
                        }
                    }
                    .padding(.top, 6)

                    FilterTabs(items: filterItems, counts: counts, selection: $filter)

                    HStack {
                        Text("Coming up").font(.inter(15, relativeTo: .subheadline))
                        Spacer()
                        Image(systemName: "star").foregroundStyle(.tcGrey).accessibilityHidden(true)
                    }

                    VStack(spacing: 8) {
                        ForEach(visible) { item in
                            Button { path.append(item) } label: { CommitmentRow(item: item) }
                                .buttonStyle(.plain)
                        }
                    }
                }
                .padding(.horizontal, TCMetric.screenPadding)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .tcScreen()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: Commitment.self) { CommitmentDetailView(item: $0) }
        }
    }

    private var filterItems: [String] {
        var seen: [String] = []
        for category in commitments.map(\.category) where !seen.contains(category) { seen.append(category) }
        return ["All"] + seen
    }

    private var counts: [String: Int] {
        var result = ["All": commitments.count]
        for item in commitments { result[item.category, default: 0] += 1 }
        return result
    }

    private var visible: [Commitment] {
        filter == "All" ? commitments : commitments.filter { $0.category == filter }
    }
}

private struct CommitmentRow: View {
    let item: Commitment

    var body: some View {
        HStack(spacing: 14) {
            IconCircle(systemImage: item.symbol)
            VStack(alignment: .leading, spacing: 2) {
                Text(item.name).font(.inter(15, relativeTo: .subheadline))
                Text(item.listNote)
                    .font(.inter(11, relativeTo: .caption2))
                    .foregroundStyle(item.urgent ? Color.tcAmber : Color.tcGrey)
                    .multilineTextAlignment(.leading)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text(Money.format(item.amountPaise, trimmed: true))
                    .font(.inter(15, relativeTo: .subheadline)).monospacedDigit()
                Text(item.dueLabel).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
            }
        }
        .tcSubRow(borderColor: item.urgent ? Color.tcAmber.opacity(0.5) : Color(hex: 0x262728))
        .accessibilityElement(children: .combine)
    }
}
