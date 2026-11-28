import SwiftUI

/// Reads the offer with the chosen extractor while the steps and the scan line animate.
struct ScanningView: View {
    @Environment(AppModel.self) private var model
    let text: String
    let onClose: () -> Void
    let onFinished: (ExtractionResult) -> Void
    let onUnavailable: (OnDeviceStatus.Reason) -> Void

    /// 1 = text captured, 2 = reading, 3 = done.
    @State private var stage = 1
    @State private var readingInCloud = false
    @State private var attempt = 0
    @State private var failure: ExtractionError?
    @State private var consent: ConsentRequest?

    struct ConsentRequest: Identifiable {
        let id = UUID()
        let reason: String?
    }

    private let steps = ["Text captured on your phone", "Reading the fine print…", "Calculating the real cost"]

    var body: some View {
        VStack(spacing: 14) {
            HStack {
                RoundIconButton(systemImage: "xmark", label: "Close", size: 44, action: onClose)
                Spacer()
                if readingInCloud {
                    SourceBadge(kind: .cloud)
                } else if model.mode != .cloud {
                    SourceBadge(kind: .onDeviceOffline)
                }
            }

            viewfinder

            if let failure {
                failureCard(failure)
            } else {
                stepsCard
            }

            MetaNote(systemImage: "lock", text: model.mode == .private ? "Nothing leaves this phone" : "Nothing is sent until you approve it")
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.vertical, 12)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .task(id: attempt) { await read() }
        .sheet(item: $consent) { request in
            CloudConsentSheet(
                title: model.mode == .cloud ? "Send to the cloud?" : "Use the cloud for this offer?",
                reason: request.reason,
                original: PromptInjectionFilter.clean(text).cleaned,
                onAllow: { approved in
                    consent = nil
                    Task { await read(approved: approved) }
                },
                onKeepOnDevice: {
                    consent = nil
                    failure = .failed("Nothing was sent. This offer stays on your phone, so it wasn't read.")
                }
            )
        }
        .sensoryFeedback(.impact, trigger: stage)
        .sensoryFeedback(.error, trigger: failure != nil)
    }

    private func read(approved: String? = nil) async {
        failure = nil
        stage = 1
        readingInCloud = approved != nil
        if readingInCloud && !model.cloudAllowed {
            failure = .failed("Cloud AI is turned off in Settings.")
            return
        }
        try? await Task.sleep(for: .seconds(0.4))
        guard !Task.isCancelled else { return }
        withAnimation(.smooth) { stage = 2 }
        do {
            let result = try await OfferReader().read(text: text, mode: model.cloudAllowed ? model.mode : .private, useDebugAnswers: model.useDebugAnswers, approvedCloudText: approved)
            guard !Task.isCancelled else { return }
            withAnimation(.smooth) { stage = 3 }
            try? await Task.sleep(for: .seconds(0.5))
            guard !Task.isCancelled else { return }
            onFinished(result)
        } catch let error as ExtractionError {
            guard !Task.isCancelled else { return }
            if case .cloudConsentNeeded(let reason) = error {
                stage = 1
                consent = ConsentRequest(reason: reason)
            } else if case .onDeviceUnavailable(let reason) = error, model.mode == .private {
                onUnavailable(reason)
            } else {
                failure = error
            }
        } catch {
            guard !Task.isCancelled else { return }
            failure = .failed(error.localizedDescription)
        }
    }

    private var stepsCard: some View {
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
    }

    private func failureCard(_ error: ExtractionError) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Couldn't read this offer").font(.display(20, relativeTo: .title3)).tracking(-0.4)
            Text(error.localizedDescription)
                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)
            Button("Try again") { attempt += 1 }
                .buttonStyle(.tcPrimary)
            Button("Back", action: onClose)
                .buttonStyle(.tcGhost)
        }
        .tcCard()
    }

    private func state(for index: Int) -> StepDot.State {
        if index < stage { return .done }
        return index == stage ? .running : .waiting
    }

    private var viewfinder: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 28, style: .continuous)
                .fill(RadialGradient(colors: [Color(hex: 0x2B2A26), Color(hex: 0x121212)], center: UnitPoint(x: 0.5, y: 0.4), startRadius: 0, endRadius: 320))

            OfferPaper(text: text, lineLimit: 9)
                .frame(width: 270)
                .rotationEffect(.degrees(-3))
                .shadow(color: .black.opacity(0.6), radius: 20, y: 20)

            if failure == nil { ScanLine(width: 280, travel: 110) }
        }
        .frame(maxHeight: .infinity)
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        .accessibilityHidden(true)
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
