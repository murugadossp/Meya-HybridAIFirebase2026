import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

enum InputStart: Hashable {
    case none, paste, photo
}

/// Where the offer text comes from: pasted, read from a screenshot or PDF, or scanned with the camera.
/// Text read from an image stays editable so mistakes can be fixed before reading the offer.
struct OfferInputView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @FocusState private var focused: Bool

    @State private var text = ""
    @State private var photoItem: PhotosPickerItem?
    @State private var showPhotos = false
    @State private var showFiles = false
    @State private var showCamera = false
    @State private var isReading = false
    @State private var importError: String?
    @State private var importNote: String?
    @State private var requiresReview = false
    let start: InputStart
    let onSubmit: (String, Bool) -> Void

    private var words: Int { OfferPrompt.wordCount(text) }
    private var tooLong: Bool { model.mode == .private && words > OfferPrompt.maxOnDeviceWords }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 12) {
                    RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                    ScreenHeader(title: "Scan an offer") { EmptyView() }
                }

                if DocumentCameraView.isSupported {
                    Button { showCamera = true } label: {
                        sourceRow("Scan with camera", note: "Text is read on your iPhone", icon: "viewfinder")
                    }
                    .buttonStyle(.plain)
                    .disabled(isReading)
                }

                Menu {
                    Button("Choose a photo", systemImage: "photo") { showPhotos = true }
                    Button("Choose a PDF or text file", systemImage: "folder") { showFiles = true }
                } label: {
                    sourceRow("Import a photo, PDF or text file", icon: "square.and.arrow.down")
                }
                .buttonStyle(.plain)
                .disabled(isReading)

                textInput
                readingStatus
                scanMode

                Button("Read the fine print") {
                    focused = false
                    onSubmit(text.trimmingCharacters(in: .whitespacesAndNewlines), requiresReview)
                }
                .buttonStyle(.tcPrimary)
                .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || tooLong || isReading)

                MetaNote(systemImage: "lock", text: model.mode == .private ? "Nothing leaves this phone" : "Only what you approve is sent")
            }
            .meyaPage()
        }
        .scrollDismissesKeyboard(.interactively)
        .tcScreen()
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .onAppear {
            switch start {
            case .none: break
            case .paste: paste()
            case .photo: showPhotos = true
            }
        }
        .photosPicker(isPresented: $showPhotos, selection: $photoItem, matching: .images)
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            photoItem = nil
            Task { await readPhoto(item) }
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.pdf, .plainText, .image]) { result in
            guard case .success(let url) = result else { return }
            Task { await readFile(url) }
        }
        .fullScreenCover(isPresented: $showCamera) {
            DocumentCameraView(onScan: { images in
                showCamera = false
                Task { await readImages(images, name: "Scan") }
            }, onCancel: { showCamera = false })
            .ignoresSafeArea()
        }
    }

    private var textInput: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Paste or type the offer").font(.headline)
            TextEditor(text: $text)
                .font(.inter(15))
                .scrollContentBackground(.hidden)
                .focused($focused)
                .frame(minHeight: 104, maxHeight: 180)
                .padding(.horizontal, 6)
                .background(Color.tcBlack, in: .rect(cornerRadius: 10))
                .accessibilityLabel("Offer text")

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) { pasteAction; sampleAction }
                VStack(alignment: .leading, spacing: 4) { pasteAction; sampleAction }
            }
        }
        .tcCard(radius: 22, padding: 14)
    }

    private var pasteAction: some View {
        Button("Paste", systemImage: "doc.on.clipboard", action: paste)
            .font(.subheadline)
            .frame(minHeight: 44)
    }

    private var sampleAction: some View {
        Button("Try a sample", systemImage: "text.badge.plus") {
            text = ScanRecord.fitZoneSample.text
            requiresReview = false
            importNote = nil
            importError = nil
        }
        .font(.subheadline)
        .frame(minHeight: 44)
    }

    private var readingStatus: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                if isReading {
                    ProgressView().controlSize(.small).tint(.tcLime)
                    Text("Reading the document on your phone…").foregroundStyle(.tcGrey)
                } else if let importError {
                    Text(importError).foregroundStyle(.tcAmber)
                } else if let importNote {
                    Text(importNote).foregroundStyle(.tcAmber)
                }
                Spacer(minLength: 0)
                if !text.isEmpty {
                    Text("\(words) words").foregroundStyle(tooLong ? Color.tcAmber : Color.tcGrey)
                }
            }

            if tooLong {
                Text("Use a shorter excerpt for a private scan. Open Deep audit for a full contract.")
                    .foregroundStyle(.tcAmber)
            }
        }
        .font(.footnote)
    }

    @ViewBuilder
    private var scanMode: some View {
        if model.cloudAllowed {
            @Bindable var settings = model
            VStack(alignment: .leading, spacing: 6) {
                Text("How should Meya read it?").font(.subheadline.weight(.semibold))
                ModeSelector(selection: $settings.mode)
                Text(model.mode.summary).font(.footnote).foregroundStyle(.tcGrey)
            }
        }
    }

    private func sourceRow(_ title: String, note: String? = nil, icon: String) -> some View {
        HStack(spacing: 12) {
            IconCircle(systemImage: icon, size: 39)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.semibold))
                if let note { Text(note).font(.caption).foregroundStyle(.tcGrey) }
            }
            Spacer(minLength: 4)
            Image(systemName: "chevron.right").font(.caption).foregroundStyle(.tcGrey).accessibilityHidden(true)
        }
        .tcCard(radius: 20, padding: 12)
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
    }

    // MARK: Import

    private func readPhoto(_ item: PhotosPickerItem) async {
        isReading = true; importError = nil; importNote = nil
        defer { isReading = false }
        guard let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else {
            importError = "That photo couldn't be opened."
            return
        }
        await readImages([image], name: "Screenshot")
    }

    private func readImages(_ images: [UIImage], name: String) async {
        isReading = true; importError = nil
        defer { isReading = false }
        var pieces: [String] = []
        for image in images {
            if let page = try? await TextRecognizer.recognize(image), !page.isEmpty { pieces.append(page) }
        }
        guard !pieces.isEmpty else { importError = "No text was found in the image."; return }
        text = pieces.joined(separator: "\n\n")
        requiresReview = true
        importNote = Self.checkAmountsNote
    }

    private func readFile(_ url: URL) async {
        isReading = true; importError = nil; importNote = nil
        defer { isReading = false }
        do {
            text = try await DocumentLoader.load(url).text
            requiresReview = url.pathExtension.lowercased() != "txt"
            importNote = requiresReview ? "Check the amounts and currency before you continue." : nil
        } catch {
            importError = error.localizedDescription
        }
    }

    private static let checkAmountsNote = "Read from an image. Check the amounts and the ₹ signs before you continue."

    private func paste() {
        if let string = UIPasteboard.general.string, !string.isEmpty {
            text = string
            requiresReview = false
            importNote = nil
            importError = nil
        }
    }
}
