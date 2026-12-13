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
    @State private var busy = false
    @State private var backup: BackupFile?
    @State private var recoveryKey = ""
    @State private var restoreKey = ""
    @State private var message = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Encrypted backup").font(.headline)
            Text("Documents only, up to 60 MB. Keep the recovery key separately. Restoring skips documents already saved here.")
                .font(.footnote).foregroundStyle(.secondary)
            if busy { ProgressView() }
            if let _ = backup {
                Text("Save this key before exporting. You’ll need it to restore your files.")
                    .font(.subheadline)
                Text(recoveryKey).font(.system(.caption, design: .monospaced)).textSelection(.enabled)
                Button("Save backup to Files") { exporting = true }
                Button("Cancel", role: .cancel) { clearBackup() }
            } else {
                Button("Create backup", action: createBackup)
                Divider()
                SecureField("Paste recovery key", text: $restoreKey)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().textFieldStyle(.roundedBorder)
                Button("Restore from Files") { importing = true }
                    .disabled(restoreKey.isEmpty)
            }
            if !message.isEmpty { Text(message).font(.footnote) }
        }
        .padding(16).lockerGroup().disabled(busy)
        .fileExporter(isPresented: $exporting, document: backup, contentType: .data,
                      defaultFilename: "Documents.locker") { result in
            switch result {
            case .success:
                clearBackup()
                message = "Backup saved."
            case .failure(let error): message = error.localizedDescription
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.data]) { result in
            busy = true
            Task {
                defer { busy = false }
                do {
                    let url = try result.get()
                    let count = try await library.storage.restoreBackup(from: url, key: restoreKey)
                    await library.load()
                    restoreKey = ""
                    message = "Restored \(count) new documents."
                } catch { message = error.localizedDescription }
            }
        }
    }

    private func createBackup() {
        busy = true
        message = ""
        Task {
            defer { busy = false }
            do {
                let (data, key) = try await library.storage.makeBackup()
                backup = BackupFile(data)
                recoveryKey = key
            } catch { message = error.localizedDescription }
        }
    }

    private func clearBackup() {
        backup = nil
        recoveryKey = ""
    }
}
