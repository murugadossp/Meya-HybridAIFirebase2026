import SwiftUI

struct ScanningView: View {
    @Environment(AppModel.self) private var model
    let onClose: () -> Void
    let onFinished: () -> Void

    /// 1 = text captured, 2 = reading, 3 = done.
    @State private var stage = 1

    private let steps = ["Text captured on your phone", "Reading the fine print…", "Calculating the real cost"]

    var body: some View {
        VStack(spacing: 14) {
            HStack {
                RoundIconButton(systemImage: "xmark", label: "Close", size: 44, action: onClose)
                Spacer()
                SourceBadge(kind: model.mode == .private ? .onDeviceOffline : .cloud)
            }

            viewfinder

            VStack(alignment: .leading, spacing: 12) {
                ForEach(steps.indices, id: \.self) { index in
                    HStack(spacing: 12) {
                        StepDot(state: state(for: index))
                        Text(steps[index])
                            .font(.inter(14, relativeTo: .subheadline))
                            .foregroundStyle(state(for: index) == .waiting ? Color.tcGrey : Color.tcWhite)
                    }
                    .accessibilityElement(children: .combine)
                }
            }
            .tcCard()

            MetaNote(systemImage: "lock", text: model.mode == .private ? "Nothing leaves this phone" : "Only what you approve is sent")
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.vertical, 12)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .task {
            for next in 2...3 {
                try? await Task.sleep(for: .seconds(1.3))
                guard !Task.isCancelled else { return }
                withAnimation(.smooth) { stage = next }
            }
            try? await Task.sleep(for: .seconds(0.6))
            guard !Task.isCancelled else { return }
            onFinished()
        }
        .sensoryFeedback(.impact, trigger: stage)
    }

    private func state(for index: Int) -> StepDot.State {
        if index < stage { return .done }
        return index == stage ? .running : .waiting
    }

    private var viewfinder: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 28, style: .continuous)
                .fill(RadialGradient(colors: [Color(hex: 0x2B2A26), Color(hex: 0x121212)], center: UnitPoint(x: 0.5, y: 0.4), startRadius: 0, endRadius: 320))

            VStack(alignment: .leading, spacing: 4) {
                Text("₹999/month").font(.display(20, relativeTo: .title3)).tracking(-0.4)
                Text("Start your fitness journey today. Membership requires a minimum commitment of 12 months. Prices are exclusive of 18% GST. Cancellation before the end of the commitment attracts an additional ₹2,000 fee. Plan may be renewed on expiry.")
                    .font(.inter(11.5, relativeTo: .caption))
                    .lineSpacing(5)
            }
            .foregroundStyle(Color.tcPaperInk)
            .padding(16)
            .frame(width: 250)
            .background(Color(hex: 0xF1EDE4), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(alignment: .topLeading) {
                ZStack(alignment: .topLeading) {
                    box(width: 215, height: 40, amber: false).offset(x: 8, y: 62)
                    box(width: 165, height: 20, amber: true).offset(x: 8, y: 102)
                    box(width: 215, height: 40, amber: true).offset(x: 8, y: 122)
                }
            }
            .rotationEffect(.degrees(-3))
            .shadow(color: .black.opacity(0.6), radius: 20, y: 20)

            ScanLine(width: 260, travel: 110)
        }
        .frame(maxHeight: .infinity)
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        .accessibilityHidden(true)
    }

    private func box(width: CGFloat, height: CGFloat, amber: Bool) -> some View {
        RoundedRectangle(cornerRadius: 6, style: .continuous)
            .fill((amber ? Color.tcAmber : Color.tcLime).opacity(amber ? 0.14 : 0.10))
            .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).strokeBorder(amber ? Color.tcAmber : Color.tcLime, lineWidth: 2))
            .frame(width: width, height: height)
    }
}

private struct StepDot: View {
    enum State { case done, running, waiting }
    let state: State

    var body: some View {
        ZStack {
            switch state {
            case .done:
                Circle().fill(Color.tcLime)
                Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)).foregroundStyle(.tcBlack)
            case .running:
                ProgressView().controlSize(.small).tint(.tcLime)
            case .waiting:
                Circle().strokeBorder(Color(hex: 0x3A3B3C), lineWidth: 2)
            }
        }
        .frame(width: 24, height: 24)
        .accessibilityHidden(true)
    }
}
