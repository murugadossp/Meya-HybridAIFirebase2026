import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Reads a long contract on this phone, in parts, and compares it with the offer you scanned.
struct DeepAuditView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var showResults = false
    @State private var document: LoadedDocument?
    @State private var result: AuditResult?
    @State private var auditedOffer: ScanRecord?
    @State private var compareID: UUID?
    @State private var progress: (done: Int, total: Int)?
    /// True while the approved text is with the cloud, so the screen says so instead of showing the on-device state.
    @State private var runningInCloud = false
    @State private var message: String?
    @State private var isLoading = false
    @State private var photoItem: PhotosPickerItem?
    @State private var showPhotos = false
    @State private var showFiles = false
    @State private var showCamera = false
    @State private var showConsent = false

    init(compareID: UUID? = nil) {
        _compareID = State(initialValue: compareID)
    }

    /// An offer without terms cannot be used for comparison.
    private var compareRecord: ScanRecord? {
        model.history.first { $0.id == compareID && $0.terms.hasAnyValue }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "Deep audit", subtitle: "Check the full contract", titleSize: 24) {
                        if runningInCloud { SourceBadge(kind: .cloud) }
                        else if progress != nil { SourceBadge(kind: .onDevice) }
                    }
                }

                if let document {
                    fileCard(document)
                    compareCard
                    actions(document)
                } else {
                    chooser
                }

                if isLoading {
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small).tint(.tcLime)
                        Text("Reading the file on your phone…").font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                    }
                }
                if let message {
                    Text(message).font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcAmber)
                }

                MetaNote(systemImage: "lock", text: runningInCloud
                    ? "Sent through Firebase AI Logic to Gemini, with your approval."
                    : "Contracts are read on this phone unless you choose the cloud, and you review what is sent first.")
                    .padding(.top, 8)
            }
            .padding(.horizontal, TCMetric.screenPadding)
            .padding(.top, 8)
            .padding(.bottom, 24)
        }
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .navigationDestination(isPresented: $showResults) {
            if let result, let document {
                AuditResultsView(result: result, documentName: document.name, offer: auditedOffer)
            }
        }
        .photosPicker(isPresented: $showPhotos, selection: $photoItem, matching: .images)
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            photoItem = nil
            Task { await load {
                guard let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else { throw DocumentLoader.LoadError.unreadable }
                return try await DocumentLoader.load(image: image, name: "Photo of terms")
            } }
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.pdf, .plainText, .image]) { picked in
            guard case .success(let url) = picked else { return }
            Task { await load { try await DocumentLoader.load(url) } }
        }
        .fullScreenCover(isPresented: $showCamera) {
            DocumentCameraView(onScan: { images in
                showCamera = false
                Task {
                    await load {
                        var pages: [String] = []
                        for image in images { pages.append(try await TextRecognizer.recognize(image)) }
                        guard pages.contains(where: { !$0.isEmpty }) else { throw DocumentLoader.LoadError.empty }
                        return LoadedDocument(name: "Scanned contract", pages: pages)
                    }
                }
            }, onCancel: { showCamera = false })
            .ignoresSafeArea()
        }
        .sheet(isPresented: $showConsent) {
            if let document {
                CloudConsentSheet(
                    original: document.text,
                    onAllow: { approved in
                        showConsent = false
                        Task { await runCloud(document, approved: approved) }
                    },
                    onKeepOnDevice: { showConsent = false }
                )
            }
        }
    }

    // MARK: Choose a file

    private var chooser: some View {
        VStack(alignment: .leading, spacing: 12) {
            IconCircle(systemImage: "doc.text.magnifyingglass")
            Text("Add a contract").font(.display(20, relativeTo: .title3)).tracking(-0.4)
            Text("Choose the full terms to find prices, fees and renewal clauses. Link an offer if you want to see what the ad left out.")
                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)
            Button("Choose the contract PDF") { showFiles = true }.buttonStyle(.tcPrimary)
            HStack(spacing: 8) {
                smallButton("Photos", systemImage: "photo") { showPhotos = true }
                if DocumentCameraView.isSupported { smallButton("Camera", systemImage: "camera") { showCamera = true } }
                smallButton("Try a sample", systemImage: "text.badge.plus") { document = SampleContract.document; result = nil; message = nil }
            }
        }
        .tcCard()
    }

    private func smallButton(_ title: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.inter(13, weight: .medium, relativeTo: .footnote))
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(Color.tcChar2, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func fileCard(_ document: LoadedDocument) -> some View {
        HStack(spacing: 14) {
            IconCircle(systemImage: "doc")
            VStack(alignment: .leading, spacing: 2) {
                Text(document.name).font(.inter(16, weight: .medium)).lineLimit(1)
                Text("\(document.pages.count) page\(document.pages.count == 1 ? "" : "s") · \(document.wordCount.formatted()) words")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
            }
            Spacer(minLength: 8)
            Button("Change") {
                self.document = nil; result = nil; message = nil
            }
            .disabled(progress != nil)
            .font(.inter(13, weight: .medium, relativeTo: .footnote))
            .foregroundStyle(.tcLime)
        }
        .tcCard()
    }

    private var compareCard: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("Compare with").font(.inter(13, relativeTo: .footnote)).foregroundStyle(.tcGrey)
                Text(compareRecord?.name ?? "No offer linked").font(.inter(15, weight: .medium))
                if let record = compareRecord {
                    Text(record.advertisedText).font(.caption).foregroundStyle(.tcGrey)
                }
            }
            Spacer(minLength: 8)
            if model.history.contains(where: { $0.terms.hasAnyValue }) {
                Menu {
                    Picker("Compare with", selection: $compareID) {
                        Text("No offer").tag(UUID?.none)
                        ForEach(model.history.filter { $0.terms.hasAnyValue }) { Text($0.name).tag(Optional($0.id)) }
                    }
                } label: {
                    Image(systemName: "chevron.right").foregroundStyle(.tcGrey).frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Choose an offer to compare with")
                .disabled(progress != nil)
            }
        }
        .tcCard(radius: TCMetric.rowRadius, padding: 16)
    }

    private func actions(_ document: LoadedDocument) -> some View {
        VStack(spacing: 8) {
            if let progress {
                HStack(spacing: 10) {
                    ProgressView().controlSize(.small).tint(.tcLime)
                    Text(runningInCloud ? "Sending to the cloud…" : "Reading part \(progress.done) of \(progress.total)…")
                        .font(.inter(14, relativeTo: .subheadline))
                }
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Color.tcChar, in: Capsule())
                .accessibilityElement(children: .combine)
                Text(runningInCloud
                     ? "Only the text you approved is sent. Gemini usually answers within 20 seconds."
                     : "Reading on this phone. Nothing is sent.")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
            } else {
                if model.cloudAllowed && CloudConfig.isConfigured {
                    Button("Continue to cloud review") { showConsent = true }
                        .buttonStyle(.tcPrimary)
                    Button("Audit on this phone") { Task { await run(document) } }
                        .buttonStyle(.tcGhost)
                } else {
                    Button("Audit on this phone") { Task { await run(document) } }
                        .buttonStyle(.tcPrimary)
                }
            }
        }
    }

    // MARK: Work

    private func load(_ read: () async throws -> LoadedDocument) async {
        isLoading = true; message = nil
        defer { isLoading = false }
        do {
            document = try await read()
            result = nil
        } catch {
            message = error.localizedDescription
        }
    }

    /// Sends the text the user approved as one request. Gemini takes whole contracts, so no splitting is needed.
    private func runCloud(_ document: LoadedDocument, approved: String) async {
        guard model.cloudAllowed else { return }
        message = nil
        progress = (1, 1)
        runningInCloud = true
        defer { progress = nil; runningInCloud = false }
        // Pages are kept so findings can still say which page a quote is on. Only approved text is used.
        let approvedDocument = LoadedDocument(name: document.name, pages: [approved])
        let offer = compareRecord
        let maskedPages = LoadedDocument(name: document.name, pages: document.pages.map { PersonalInfoRedactor.redact($0).clean })
        let auditor = ContractAuditor(extractor: CloudExtractor(), chunkWords: 20_000)
        do {
            var audit = try await auditor.audit(approvedDocument, against: offer?.terms, adText: offer?.text)
            guard !Task.isCancelled else { return }
            audit.pageCount = document.pages.count
            if audit.renewalNotice != nil {
                audit.renewalNotice = ContractClauses.notice(in: approvedDocument, sourcePages: maskedPages)
            }
            let findings = ContractAuditor.findings(for: audit.terms, in: maskedPages, against: offer?.terms)
            let supplemental = ContractAuditor.supplementalFindings(
                in: approvedDocument, sourcePages: maskedPages, adText: offer?.text,
                notice: audit.renewalNotice, adRenewal: offer?.terms.autoRenews, hasAd: offer != nil,
                alreadyHasRenewal: findings.contains { $0.field == .autoRenews }
            )
            audit.findings = (findings + supplemental).sorted { $0.isNewInformation && !$1.isNewInformation }
            auditedOffer = offer
            result = audit
            showResults = true
        } catch {
            message = error.localizedDescription
        }
    }

    private func run(_ document: LoadedDocument) async {
        message = nil
        progress = (0, 1)
        defer { progress = nil }
        let auditor = ContractAuditor(extractor: ModeExtractor(mode: .private, useDebugAnswers: model.useDebugAnswers))
        let offer = compareRecord
        do {
            let audit = try await auditor.audit(document, against: offer?.terms, adText: offer?.text) { done, total in progress = (done, total) }
            guard !Task.isCancelled else { return }
            auditedOffer = offer
            result = audit
            showResults = true
        } catch let error as ExtractionError {
            message = error.localizedDescription
        } catch {
            message = error.localizedDescription
        }
    }
}
