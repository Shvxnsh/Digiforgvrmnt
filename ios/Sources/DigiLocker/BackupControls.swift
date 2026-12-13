import SwiftUI
import UniformTypeIdentifiers

private struct BackupFile: FileDocument {
    static var readableContentTypes: [UTType] { [.data] }
    let data: Data
    init(_ data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        guard let bytes = configuration.file.regularFileContents else { throw BackupError.invalid }
        data = bytes
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

struct BackupControls: View {
    @EnvironmentObject private var library: LockerLibrary
    @State private var exporting = false
    @State private var importing = false
    @State private var confirmingRestore = false
    @State private var busy = false
    @State private var backup: BackupFile?
    @State private var restoreFile: URL?
    @State private var legacy = false
    @State private var legacyKey = ""
    @State private var message = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Backup & restore").font(.headline)
            Text("Save your profile, photos and documents in one file. The file is unencrypted. Store it somewhere private.")
                .font(.footnote).foregroundStyle(.secondary)
            if busy { ProgressView() }
            Button("Export backup", action: createBackup)
            Button("Import backup") {
                legacy = false
                importing = true
            }
            DisclosureGroup("Restore an older encrypted backup") {
                SecureField("Paste old recovery key", text: $legacyKey)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .textFieldStyle(.roundedBorder).padding(.vertical, 6)
                Button("Choose older backup") {
                    legacy = true
                    importing = true
                }
                .disabled(legacyKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .font(.footnote)
            if !message.isEmpty { Text(message).font(.footnote) }
        }
        .padding(16).lockerGroup().disabled(busy)
        .fileExporter(isPresented: $exporting, document: backup, contentType: .data,
                      defaultFilename: "DigiLocker-backup.locker") { result in
            backup = nil
            switch result {
            case .success: message = "Backup saved."
            case .failure(let error): message = error.localizedDescription
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.data]) { result in
            switch result {
            case .success(let url):
                restoreFile = url
                confirmingRestore = true
            case .failure(let error): message = error.localizedDescription
            }
        }
        .confirmationDialog("Import this backup?", isPresented: $confirmingRestore, titleVisibility: .visible) {
            Button("Import backup", action: restoreBackup)
            Button("Cancel", role: .cancel) { restoreFile = nil }
        } message: {
            Text(legacy ? "Documents already on this device will be kept."
                 : "Existing documents are kept. If the backup contains a profile, it replaces your current profile and photo.")
        }
    }

    private func createBackup() {
        busy = true
        message = ""
        Task {
            defer { busy = false }
            do {
                let data = try await library.storage.makeBackup()
                backup = BackupFile(data)
                exporting = true
            } catch { message = error.localizedDescription }
        }
    }

    private func restoreBackup() {
        guard let url = restoreFile else { return }
        restoreFile = nil
        busy = true
        message = ""
        let key = legacy ? legacyKey : nil
        Task {
            defer { busy = false }
            do {
                let count: Int
                if let key {
                    count = try await library.storage.restoreLegacyBackup(from: url, key: key)
                } else {
                    count = try await library.storage.restoreBackup(from: url)
                }
                await library.load()
                legacyKey = ""
                message = "Backup imported. \(count) new document\(count == 1 ? "" : "s")."
            } catch { message = error.localizedDescription }
        }
    }
}
