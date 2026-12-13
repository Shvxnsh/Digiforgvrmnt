import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

struct LockerIssued: View {
    @Binding var query: String
    let open: (LockerRoute) -> Void

    var body: some View {
        VStack(spacing: 0) {
            Text("Issued Documents").font(LockerStyle.font(18, .bold, relativeTo: .headline))
                .foregroundStyle(.white).frame(maxWidth: .infinity, minHeight: 52, alignment: .leading)
                .padding(.horizontal, 18).background(LockerStyle.purple)
                .accessibilityAddTraits(.isHeader)
            ScrollView {
                VStack(spacing: 10) {
                    LockerSearchBar(placeholder: "Search Issued Documents", query: $query)
                    Button { open(.addDocument) } label: {
                        Label("Add document", systemImage: "plus")
                            .font(LockerStyle.font(14, .semibold))
                            .frame(maxWidth: .infinity, minHeight: 44).foregroundStyle(.white)
                            .background(LockerStyle.accent, in: Capsule())
                    }.buttonStyle(.plain)
                    LockerDocumentResults(query: query, open: open, showOptions: true)
                }.padding(16)
            }.scrollDismissesKeyboard(.interactively)
        }
        .background(LockerStyle.surface)
    }
}

struct LockerDocumentResults: View {
    @EnvironmentObject private var library: LockerLibrary
    let query: String
    let open: (LockerRoute) -> Void
    let showOptions: Bool

    private var results: [LockerDocument] { library.documents.filter { $0.matches(query) } }

    var body: some View {
        if results.isEmpty {
            VStack(spacing: 8) {
                Image(systemName: "rosette").font(.system(size: 32)).foregroundStyle(LockerStyle.accent)
                Text(query.isEmpty ? "No documents yet" : "No matching documents")
                    .font(LockerStyle.font(16, .bold))
                Text(query.isEmpty ? "Add a PDF or photos from Issued." : "Try a different name or document type.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity).padding(21)
            .background(.white, in: RoundedRectangle(cornerRadius: 11))
        } else {
            LazyVStack(spacing: 8) {
                ForEach(results) { document in
                    LockerDocumentRow(document: document, open: open, showOptions: showOptions)
                }
            }
        }
    }
}

private struct LockerDocumentRow: View {
    @EnvironmentObject private var library: LockerLibrary
    let document: LockerDocument
    let open: (LockerRoute) -> Void
    let showOptions: Bool
    @State private var details = false
    @State private var removal = false


    var body: some View {
        HStack(spacing: 0) {
            Button { open(.document(document.id)) } label: {
                HStack(spacing: 11) {
                    IssuerArt(type: document.type).frame(width: 44, height: 44)
                    VStack(alignment: .leading, spacing: 5) {
                        Text(document.name).font(LockerStyle.font(15, .semibold))
                        ImportedLabel()
                        if let number = document.maskedNumber, !document.lastFour.isEmpty {
                            Text(number).font(LockerStyle.font(13)).foregroundStyle(.secondary)
                                .monospacedDigit()
                        }
                        Text(document.type.issuer).font(.subheadline).foregroundStyle(.secondary)
                            .lineLimit(2)
                    }
                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.leading, 12).padding(.vertical, 11)
                .contentShape(Rectangle())
            }.buttonStyle(.plain)
            if showOptions {
                Menu {
                    Button { open(.document(document.id)) } label: { Label("View", systemImage: "doc.text") }
                    ShareLink(items: library.files(for: document))
                    Button { details = true } label: { Label("Details", systemImage: "info.circle") }
                    Button { open(.replace(document.id)) } label: {
                        Label("Replace", systemImage: "arrow.triangle.2.circlepath")
                    }
                    Button { open(.editDocument(document.id)) } label: {
                        Label("Edit details", systemImage: "square.and.pencil")
                    }
                    Button(role: .destructive) { removal = true } label: {
                        Label("Remove", systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "ellipsis").rotationEffect(.degrees(90)).font(.title3)
                        .frame(width: 46, height: 46).foregroundStyle(LockerStyle.ink)
                }
                .accessibilityLabel("Options for \(document.name)")
            }
        }
        .background(.white, in: RoundedRectangle(cornerRadius: 10))
        .alert(document.name, isPresented: $details) { Button("Close", role: .cancel) {} } message: {
            Text(document.sourceDetails)
        }
        .alert("Remove \(document.name)?", isPresented: $removal) {
            Button("Cancel", role: .cancel) {}
            Button("Remove", role: .destructive) { Task { await library.remove(document) } }
        } message: { Text("This removes the saved copy from this app.") }
    }
}

struct LockerImport: View {
    @EnvironmentObject private var library: LockerLibrary
    @Environment(\.dismiss) private var dismiss
    let replacing: LockerDocument?
    let editsDetails: Bool
    @State private var type: DocumentType
    @State private var name: String
    @State private var lastFour: String
    @State private var showFiles = false
    @State private var showPhotos = false
    @State private var selection: [PhotosPickerItem] = []
    @State private var saving = false
    @State private var importError: String?

    init(replacing: LockerDocument?, editsDetails: Bool = false) {
        self.replacing = replacing
        self.editsDetails = editsDetails
        _type = State(initialValue: replacing?.type ?? .aadhaar)
        _name = State(initialValue: replacing?.name ?? "")
        _lastFour = State(initialValue: replacing?.lastFour ?? "")
    }

    var body: some View {
        VStack(spacing: 0) {
            LockerHeader(editsDetails ? "Edit details" : (replacing == nil ? "Add document" : "Replace document")) {
                if editsDetails {
                    Button("Save", action: saveDetails).font(.headline).padding(.trailing, 8)
                }
            }
            Form {
                Section("Document details") {
                    Picker("Document type", selection: $type) {
                        ForEach(DocumentType.allCases) { item in Text(item.rawValue).tag(item) }
                    }
                    .disabled(editsDetails)
                    .onChange(of: type) { _ in lastFour = "" }
                    TextField("Document name (optional)", text: $name)
                    if let label = type.numberLabel {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(label).font(.subheadline)
                            TextField(type == .pan ? "Last four characters" : "Last four digits", text: $lastFour)
                                .accessibilityLabel("Last four characters of \(label)")
                                .keyboardType(type == .pan ? .asciiCapable : .numberPad)
                                .textInputAutocapitalization(.characters)
                                .autocorrectionDisabled()
                        }
                    }
                }
                Section {
                    if editsDetails {
                        ImportedLabel()
                    } else {
                        Button { showFiles = true } label: { Label("Choose files", systemImage: "folder") }
                        Button {
                            selection = []
                            showPhotos = true
                        } label: { Label("Choose photos", systemImage: "photo.on.rectangle") }
                    }
                    if saving { ProgressView("Saving document") }
                } footer: {
                    if !editsDetails {
                        Text("Choose one PDF or up to 12 photos, up to 30 MB total.")
                    }
                }
            }
        }
        .lockerKeyboard()
        .disabled(saving)
        .interactiveDismissDisabled(saving)
        .background(LockerStyle.surface)
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.pdf, .jpeg, .png],
                      allowsMultipleSelection: true) { result in
            do { importFiles(try result.get().map(ImportSource.file)) }
            catch { importError = error.localizedDescription }
        }
        .photosPicker(isPresented: $showPhotos, selection: $selection, maxSelectionCount: LockerStorage.maximumPhotos,
                      selectionBehavior: .ordered, matching: .images)
        .onChange(of: selection) { items in
            guard !items.isEmpty, !saving else { return }
            saving = true
            Task {
                do {
                    var sources: [ImportSource] = []
                    var remaining = LockerStorage.maximumBytes
                    for item in items {
                        guard let data = try await item.loadTransferable(type: Data.self) else {
                            throw LockerError.invalidFiles
                        }
                        guard data.count <= remaining else { throw LockerError.fileSize }
                        remaining -= data.count
                        sources.append(.photo(data))
                    }
                    try await save(sources)
                } catch { importError = error.localizedDescription }
                saving = false
            }
        }
        .alert(editsDetails ? "Couldn’t save details" : "Couldn’t import document", isPresented: Binding(
            get: { importError != nil }, set: { if !$0 { importError = nil } }
        )) { Button("Close", role: .cancel) { importError = nil } } message: {
            Text(importError ?? "")
        }
    }

    private func saveDetails() {
        guard let replacing, !saving else { return }
        saving = true
        Task {
            do {
                try await library.editDetails(replacing, name: name, lastFour: lastFour)
                dismiss()
            } catch { importError = error.localizedDescription }
            saving = false
        }
    }

    private func importFiles(_ sources: [ImportSource]) {
        guard !saving, !sources.isEmpty else { return }
        saving = true
        Task {
            do { try await save(sources) }
            catch { importError = error.localizedDescription }
            saving = false
        }
    }

    private func save(_ sources: [ImportSource]) async throws {
        try await library.save(sources, as: type, name: name, lastFour: lastFour, replacing: replacing?.id)
        dismiss()
    }
}
