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
    let start: InputStart
    let onSubmit: (String) -> Void

    private var words: Int { OfferPrompt.wordCount(text) }
    private var tooLong: Bool { model.mode == .private && words > OfferPrompt.maxOnDeviceWords }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                RoundIconButton(systemImage: "chevron.left", label: "Back", size: 44) { dismiss() }
                ScreenHeader(title: "Add the offer") { SourceBadge(kind: model.mode.badge) }
            }

            Text("Paste the offer or the terms you were shown. Nothing is guessed: details the text doesn't state stay unknown.")
                .font(.inter(14, relativeTo: .subheadline)).lineSpacing(4).foregroundStyle(.tcGrey)

            ZStack(alignment: .topLeading) {
                TextEditor(text: $text)
                    .font(.inter(15, relativeTo: .body))
                    .scrollContentBackground(.hidden)
                    .focused($focused)
                    .padding(12)
                    .accessibilityLabel("Offer text")
                if text.isEmpty {
                    Text("Paste the offer here…")
                        .font(.inter(15, relativeTo: .body)).foregroundStyle(.tcGrey)
                        .padding(.horizontal, 17).padding(.vertical, 20)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .frame(maxHeight: .infinity)
            .background(Color.tcChar, in: RoundedRectangle(cornerRadius: TCMetric.cardRadius, style: .continuous))

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    chip("Paste", systemImage: "doc.on.clipboard") { paste() }
                    chip("Screenshot", systemImage: "photo") { showPhotos = true }
                    chip("File", systemImage: "folder") { showFiles = true }
                    if DocumentCameraView.isSupported {
                        chip("Camera", systemImage: "camera") { showCamera = true }
                    }
                    chip("Sample", systemImage: "text.badge.plus") { text = ScanRecord.fitZoneSample.text }
                }
            }

            HStack {
                if isReading {
                    ProgressView().controlSize(.small).tint(.tcLime)
                    Text("Reading the image on your phone…").font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcGrey)
                } else if let importError {
                    Text(importError).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
                } else if let importNote {
                    Text(importNote).font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
                }
                Spacer()
                Text("\(words) words")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(tooLong ? Color.tcAmber : Color.tcGrey)
            }

            if tooLong {
                Text("This is long for on-device AI. Shorter excerpts work best, or use Deep audit for full contracts.")
                    .font(.inter(11, relativeTo: .caption2)).foregroundStyle(.tcAmber)
            }

            Button("Read the fine print") {
                focused = false
                onSubmit(text.trimmingCharacters(in: .whitespacesAndNewlines))
            }
            .buttonStyle(.tcPrimary)
            .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || tooLong)
            .opacity(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || tooLong ? 0.5 : 1)

            MetaNote(systemImage: "lock", text: model.mode == .private ? "Nothing leaves this phone" : "Only what you approve is sent")
        }
        .padding(.horizontal, TCMetric.screenPadding)
        .padding(.vertical, 12)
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
        importNote = Self.checkAmountsNote
    }

    private func readFile(_ url: URL) async {
        isReading = true; importError = nil; importNote = nil
        defer { isReading = false }
        do {
            text = try await DocumentLoader.load(url).text
            importNote = url.pathExtension.lowercased() == "txt" ? nil : Self.checkAmountsNote
        } catch {
            importError = error.localizedDescription
        }
    }

    private static let checkAmountsNote = "Read from an image. Check the amounts and the ₹ signs before you continue."

    private func paste() {
        if let string = UIPasteboard.general.string, !string.isEmpty { text = string }
    }

    private func chip(_ title: String, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.inter(13, weight: .medium, relativeTo: .footnote))
                .padding(.horizontal, 14).padding(.vertical, 9)
                .background(Color.tcChar2, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}
