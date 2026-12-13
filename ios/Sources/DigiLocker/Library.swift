import CryptoKit
import Foundation
import ImageIO
import PDFKit
import SwiftUI
import UIKit

enum DocumentType: String, Codable, CaseIterable, Identifiable, Sendable {
    case aadhaar = "Aadhaar Card"
    case licence = "Driving Licence"
    case pan = "PAN Card"
    case passport = "Passport"
    case voter = "Voter ID"
    case registration = "Vehicle Registration"
    case marksheet = "Marksheet"
    case other = "Other"

    var id: Self { self }
    var issuer: String {
        switch self {
        case .aadhaar: return "Unique Identification Authority of India (UIDAI)"
        case .licence: return "Motor Vehicle Department, Maharashtra"
        case .pan: return "Income Tax Department"
        case .passport: return "Ministry of External Affairs"
        case .voter: return "Election Commission of India"
        case .registration: return "Motor Vehicles Department"
        default: return rawValue
        }
    }
    var art: String? {
        switch self {
        case .aadhaar: return "issuer_aadhaar"
        case .licence: return "issuer_maharashtra_transport"
        case .pan: return "issuer_income_tax"
        default: return nil
        }
    }
    var numberLabel: String? {
        switch self {
        case .aadhaar: return "Aadhaar number"
        case .licence: return "Driving Licence number"
        case .pan: return "PAN number"
        default: return nil
        }
    }

    var numberMask: String {
        switch self {
        case .aadhaar: return "xxxxxxxx"
        case .licence: return "xxxxxxxxxxx"
        case .pan: return "xxxxxx"
        default: return ""
        }
    }

    var hasPersonalDetails: Bool { self == .aadhaar || self == .licence || self == .pan }

    var order: Int { Self.allCases.firstIndex(of: self) ?? Self.allCases.count }
}

struct LockerPersonalDetails: Codable, Sendable {
    var holder = ""
    var birthDate = ""
    var address = ""
    var extra = ""
    var portrait: Data?

    func normalized(for type: DocumentType) -> Self? {
        guard type.hasPersonalDetails else { return nil }
        func clean(_ text: String, limit: Int) -> String {
            String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(limit))
        }
        let fields = Self(holder: clean(holder, limit: 120), birthDate: clean(birthDate, limit: 30),
                          address: type == .pan ? "" : clean(address, limit: 400),
                          extra: type == .aadhaar ? "" : clean(extra, limit: 120),
                          portrait: portrait.flatMap { $0.count <= 128 * 1024 ? $0 : nil })
        return fields.holder.isEmpty && fields.birthDate.isEmpty && fields.address.isEmpty &&
            fields.extra.isEmpty && fields.portrait == nil ? nil : fields
    }

    static func extraLabel(for type: DocumentType) -> String {
        type == .licence ? "Valid until" : "Parent or guardian"
    }
}

struct LockerDocument: Codable, Identifiable, Sendable {
    let id: UUID
    let folder: UUID
    let type: DocumentType
    var name: String
    let filenames: [String]
    var lastFour: String
    var fullNumber: String? = nil
    var personalDetails: LockerPersonalDetails? = nil

    var isPDF: Bool { filenames.first?.hasSuffix(".pdf") == true }
    var maskedNumber: String? {
        guard type.numberLabel != nil else { return nil }
        return type.numberMask + (lastFour.isEmpty ? "xxxx" : lastFour)
    }

    var displayNumber: String? {
        fullNumber ?? (lastFour.isEmpty ? nil : maskedNumber)
    }

    var subtitle: String { displayNumber ?? maskedNumber ?? (isPDF ? "PDF document" : "Photo document") }

    static func cleanName(_ name: String, for type: DocumentType) -> String {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? type.rawValue : trimmed
    }
    func matches(_ query: String) -> Bool {
        let key = Self.normalize(query).trimmingCharacters(in: .whitespacesAndNewlines)
        return key.isEmpty || Self.normalize("\(name) \(type.rawValue) \(type.issuer)").contains(key)
    }
    private static func normalize(_ text: String) -> String {
        text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: .current)
            .replacingOccurrences(of: "aadhar", with: "aadhaar")
            .replacingOccurrences(of: "license", with: "licence")
            .replacingOccurrences(of: "pan verification record", with: "pan card")
            .replacingOccurrences(of: "degree / diploma marksheet", with: "marksheet")
    }
}

struct LockerProfile: Codable, Sendable {
    var name = ""
    var dob = ""
    var gender = ""
    var mobile = ""
    var email = ""

    var displayName: String {
        name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "DigiLocker User" : name
    }

    var vCard: String {
        func escaped(_ value: String) -> String {
            value.replacingOccurrences(of: "\\", with: "\\\\")
                .replacingOccurrences(of: "\r\n", with: "\\n")
                .replacingOccurrences(of: "\n", with: "\\n")
                .replacingOccurrences(of: "\r", with: "\\n")
                .replacingOccurrences(of: ";", with: "\\;")
                .replacingOccurrences(of: ",", with: "\\,")
        }
        var lines = ["BEGIN:VCARD", "VERSION:3.0", "N:\(escaped(name));;;;", "FN:\(escaped(name))"]
        if !mobile.isEmpty { lines.append("TEL;TYPE=CELL:\(escaped(mobile))") }
        if !email.isEmpty { lines.append("EMAIL;TYPE=INTERNET:\(escaped(email))") }
        return (lines + ["END:VCARD", ""]).joined(separator: "\r\n")
    }
}

enum LockerError: LocalizedError {
    case fileCount, fileSize, invalidFiles, lastFour, invalidPAN, invalidLicence, missingDocument, portrait
    var errorDescription: String? {
        switch self {
        case .fileCount: return "Choose one PDF or up to 12 photos."
        case .fileSize: return "Choose files totaling 30 MB or less."
        case .invalidFiles: return "Choose an unlocked PDF or readable JPEG or PNG photos."
        case .lastFour: return "Enter exactly four letters or digits as indicated, or leave the field blank."
        case .invalidPAN: return "Enter five letters, four digits, then one letter, or leave PAN blank."
        case .invalidLicence: return "Enter the licence number using letters, digits, spaces or hyphens."
        case .missingDocument: return "This document is no longer available."
        case .portrait: return "Couldn’t read that profile photo."
        }
    }
}

enum ImportSource: Sendable {
    case file(URL)
    case photo(Data)
}

actor LockerStorage {
    static let maximumPhotos = 12
    static let maximumBytes = 30 * 1024 * 1024
    private static let protection: Data.WritingOptions = [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
    private let manager = FileManager.default
    private let root: URL

    init(root: URL) { self.root = root }

    private var indexURL: URL { root.appendingPathComponent("documents.json") }
    private var profileURL: URL { root.appendingPathComponent("profile.json") }
    private var photoURL: URL { root.appendingPathComponent("profile.jpg") }

    private func prepare() throws {
        try manager.createDirectory(at: root, withIntermediateDirectories: true)
        var url = root
        var options = URLResourceValues()
        options.isExcludedFromBackup = true
        try url.setResourceValues(options)
    }

    func documents() throws -> [LockerDocument] {
        guard manager.fileExists(atPath: indexURL.path) else { return [] }
        return try JSONDecoder().decode([LockerDocument].self, from: Data(contentsOf: indexURL))
    }

    func restoreDocuments() throws -> [LockerDocument] {
        let records = try documents()
        guard manager.fileExists(atPath: root.path) else { return records }
        let live = Set(records.map(\.folder))
        for item in try manager.contentsOfDirectory(at: root, includingPropertiesForKeys: [.isDirectoryKey]) {
            guard try item.resourceValues(forKeys: [.isDirectoryKey]).isDirectory == true else { continue }
            let name = item.lastPathComponent
            if let id = UUID(uuidString: name), !live.contains(id) {
                try? manager.removeItem(at: item)
            } else if name.hasPrefix(".import-"), UUID(uuidString: String(name.dropFirst(8))) != nil {
                try? manager.removeItem(at: item)
            }
        }
        return records
    }

    func profile() throws -> (LockerProfile, Data?) {
        let profile = manager.fileExists(atPath: profileURL.path)
            ? try JSONDecoder().decode(LockerProfile.self, from: Data(contentsOf: profileURL))
            : LockerProfile()
        let portrait = manager.fileExists(atPath: photoURL.path) ? try Data(contentsOf: photoURL) : nil
        return (profile, portrait)
    }

    func saveProfile(_ value: LockerProfile) throws {
        try prepare()
        try JSONEncoder().encode(value).write(to: profileURL, options: Self.protection)
    }

    func savePortrait(_ data: Data?) throws -> Data? {
        try prepare()
        guard let data else {
            if manager.fileExists(atPath: photoURL.path) { try manager.removeItem(at: photoURL) }
            return nil
        }
        guard let result = Self.jpeg(data, maxDimension: 900) else { throw LockerError.portrait }
        try result.write(to: photoURL, options: Self.protection)
        return result
    }

    func save(_ sources: [ImportSource], as type: DocumentType, name: String,
              number: String, personalDetails: LockerPersonalDetails? = nil, replacing id: UUID?) throws -> [LockerDocument] {
        guard (1...Self.maximumPhotos).contains(sources.count) else { throw LockerError.fileCount }
        let normalized = try Self.validateNumber(number, for: type)
        try prepare()
        var current = try documents()
        let existing = current.firstIndex { $0.id == id }
        if id != nil && existing == nil { throw LockerError.missingDocument }

        let folder = UUID()
        let staging = root.appendingPathComponent(".import-\(folder.uuidString)", isDirectory: true)
        let destination = root.appendingPathComponent(folder.uuidString, isDirectory: true)
        try manager.createDirectory(at: staging, withIntermediateDirectories: false)
        var saved = false
        defer {
            if !saved {
                try? manager.removeItem(at: staging)
                try? manager.removeItem(at: destination)
            }
        }

        var filenames: [String] = []
        var remaining = Self.maximumBytes
        for (index, source) in sources.enumerated() {
            let bytes: Data
            let suffix: String
            switch source {
            case .file(let url):
                let raw = try Self.readFile(url, limit: remaining)
                bytes = raw
                suffix = try Self.validate(raw, single: sources.count == 1)
            case .photo(let raw):
                guard raw.count <= remaining else { throw LockerError.fileSize }
                if let format = try? Self.validate(raw, single: false) {
                    bytes = raw
                    suffix = format
                } else {
                    guard let jpeg = Self.jpeg(raw, maxDimension: 3000) else { throw LockerError.invalidFiles }
                    bytes = jpeg
                    suffix = "jpg"
                }
            }
            guard bytes.count <= remaining else { throw LockerError.fileSize }
            remaining -= bytes.count
            let filename = "\(index + 1).\(suffix)"
            try bytes.write(to: staging.appendingPathComponent(filename), options: Self.protection)
            filenames.append(filename)
        }

        try manager.moveItem(at: staging, to: destination)
        let document = LockerDocument(
            id: id ?? UUID(), folder: folder, type: type, name: LockerDocument.cleanName(name, for: type),
            filenames: filenames, lastFour: normalized.suffix, fullNumber: normalized.full,
            personalDetails: personalDetails?.normalized(for: type)
        )
        var previousFolder: UUID?
        if let index = existing {
            previousFolder = current[index].folder
            current[index] = document
        } else {
            current.insert(document, at: 0)
        }
        try writeIndex(current)
        saved = true
        if let previousFolder { removeFolder(previousFolder) }
        return current
    }

    func editDetails(id: UUID, name: String, number: String, personalDetails: LockerPersonalDetails? = nil) throws -> [LockerDocument] {
        var current = try documents()
        guard let index = current.firstIndex(where: { $0.id == id }) else { throw LockerError.missingDocument }
        let type = current[index].type
        let normalized = try Self.validateNumber(number, for: type)
        current[index].name = LockerDocument.cleanName(name, for: type)
        current[index].lastFour = normalized.suffix
        current[index].fullNumber = normalized.full
        current[index].personalDetails = personalDetails?.normalized(for: type)
        try writeIndex(current)
        return current
    }

    func remove(id: UUID) throws -> [LockerDocument] {
        var current = try documents()
        guard let index = current.firstIndex(where: { $0.id == id }) else { throw LockerError.missingDocument }
        let document = current.remove(at: index)
        try writeIndex(current)
        removeFolder(document.folder)
        return current
    }

    private func removeFolder(_ id: UUID) {
        try? manager.removeItem(at: root.appendingPathComponent(id.uuidString, isDirectory: true))
    }

    private func writeIndex(_ value: [LockerDocument]) throws {
        try JSONEncoder().encode(value).write(to: indexURL, options: Self.protection)
    }

    private static func validateNumber(_ value: String, for type: DocumentType) throws -> (suffix: String, full: String?) {
        let number = value.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard type.numberLabel != nil, !number.isEmpty else { return ("", nil) }
        if number.utf8.count == 4, number.utf8.allSatisfy({ byte in
            (48...57).contains(byte) || (type == .pan && (65...90).contains(byte))
        }) {
            return (number, nil)
        }
        switch type {
        case .pan:
            guard number.range(of: #"\A[A-Z]{5}[0-9]{4}[A-Z]\z"#, options: .regularExpression) != nil else {
                throw LockerError.invalidPAN
            }
            return (String(number.suffix(4)), number)
        case .licence:
            let compact = number.filter { $0 != " " && $0 != "-" }
            guard number.utf8.count <= 24,
                  number.range(of: #"\A[A-Z0-9]+(?:[ -][A-Z0-9]+)*\z"#, options: .regularExpression) != nil,
                  (5...20).contains(compact.utf8.count) else { throw LockerError.invalidLicence }
            let suffix = compact.suffix(4)
            return (suffix.utf8.allSatisfy { (48...57).contains($0) } ? String(suffix) : "", number)
        default:
            throw LockerError.lastFour
        }
    }

    private static func readFile(_ url: URL, limit: Int) throws -> Data {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var data = Data()
        while let part = try handle.read(upToCount: min(65536, limit - data.count + 1)), !part.isEmpty {
            data.append(part)
            if data.count > limit { throw LockerError.fileSize }
        }
        return data
    }

    private static func validate(_ data: Data, single: Bool) throws -> String {
        if data.starts(with: Data("%PDF-".utf8)) {
            guard single, let pdf = PDFDocument(data: data), !pdf.isLocked, pdf.pageCount > 0 else {
                throw LockerError.invalidFiles
            }
            return "pdf"
        }
        guard let source = CGImageSourceCreateWithData(data as CFData, nil), CGImageSourceGetCount(source) > 0 else {
            throw LockerError.invalidFiles
        }
        if data.starts(with: [0xff, 0xd8, 0xff]) { return "jpg" }
        if data.starts(with: [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]) { return "png" }
        throw LockerError.invalidFiles
    }

    static func jpeg(_ data: Data, maxDimension: Int) -> Data? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxDimension
        ]
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: image).jpegData(compressionQuality: 0.88)
    }
}

@MainActor
final class LockerLibrary: ObservableObject {
    @Published private(set) var documents: [LockerDocument] = []
    @Published private(set) var profile = LockerProfile()
    @Published private(set) var portrait: UIImage?
    @Published var error: String?
    private let root: URL
    let storage: LockerStorage

    init() {
        let root = URL.applicationSupportDirectory.appendingPathComponent("DigiLocker", isDirectory: true)
        self.root = root
        storage = LockerStorage(root: root)
    }

    func load() async {
        do {
            documents = try await storage.restoreDocuments()
            try await readProfile()
        } catch { self.error = error.localizedDescription }
    }

    func refreshProfile() async {
        do { try await readProfile() }
        catch { self.error = error.localizedDescription }
    }

    private func readProfile() async throws {
        let (value, data) = try await storage.profile()
        profile = value
        portrait = data.flatMap { UIImage(data: $0) }
    }

    func files(for document: LockerDocument) -> [URL] {
        let directory = root.appendingPathComponent(document.folder.uuidString, isDirectory: true)
        return document.filenames.map { directory.appendingPathComponent($0) }
    }

    func save(_ sources: [ImportSource], as type: DocumentType, name: String,
              number: String, personalDetails: LockerPersonalDetails? = nil, replacing id: UUID?) async throws {
        documents = try await storage.save(sources, as: type, name: name, number: number, personalDetails: personalDetails, replacing: id)
    }

    func remove(_ document: LockerDocument) async {
        do { documents = try await storage.remove(id: document.id) }
        catch { self.error = error.localizedDescription }
    }

    func editDetails(_ document: LockerDocument, name: String, number: String, personalDetails: LockerPersonalDetails? = nil) async throws {
        documents = try await storage.editDetails(id: document.id, name: name, number: number, personalDetails: personalDetails)
    }

    func saveProfile(_ value: LockerProfile) async throws {
        try await storage.saveProfile(value)
        profile = value
    }

    func savePortrait(_ data: Data?) async {
        do { portrait = try await storage.savePortrait(data).flatMap { UIImage(data: $0) } }
        catch { self.error = error.localizedDescription }
    }
}

private struct BackupEntry: Codable {
    let document: LockerDocument
    let pages: [Data]
}

private struct LockerBackup: Codable {
    let version: Int
    let documents: [BackupEntry]
    let profile: BackupProfile?
}

private struct BackupProfile: Codable {
    let details: LockerProfile
    let photo: Data?
}

enum BackupError: LocalizedError {
    case tooLarge, invalid, invalidKey, empty
    var errorDescription: String? {
        switch self {
        case .tooLarge: return "This backup supports up to 60 MB of document files."
        case .invalid: return "Choose a valid DigiLocker backup. For an older encrypted file, use the legacy restore option."
        case .invalidKey: return "Check the recovery key and backup file."
        case .empty: return "Add a document or profile before exporting."
        }
    }
}

extension LockerStorage {
    private static let backupLimit = 60 * 1024 * 1024
    private static let archiveLimit = 68 * 1024 * 1024

    func makeBackup() throws -> Data {
        let records = try documents()
        let hasProfile = manager.fileExists(atPath: profileURL.path) || manager.fileExists(atPath: photoURL.path)
        guard !records.isEmpty || hasProfile else { throw BackupError.empty }
        var remaining = Self.backupLimit
        var entries = [BackupEntry]()
        for record in records {
            let directory = root.appendingPathComponent(record.folder.uuidString)
            var pages = [Data]()
            for name in record.filenames {
                let file = directory.appendingPathComponent(name)
                let size = try file.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
                guard size <= remaining else { throw BackupError.tooLarge }
                let data = try Data(contentsOf: file, options: .mappedIfSafe)
                guard data.count <= remaining else { throw BackupError.tooLarge }
                remaining -= data.count
                pages.append(data)
            }
            entries.append(BackupEntry(document: record, pages: pages))
        }
        let snapshot: BackupProfile?
        if hasProfile {
            let (details, photo) = try profile()
            snapshot = BackupProfile(details: details, photo: photo)
        } else {
            snapshot = nil
        }
        let encoder = PropertyListEncoder()
        encoder.outputFormat = .binary
        let data = try encoder.encode(LockerBackup(version: 2, documents: entries, profile: snapshot))
        guard data.count <= Self.archiveLimit else { throw BackupError.tooLarge }
        return data
    }

    func restoreBackup(from url: URL) throws -> Int {
        let data = try Self.readFile(url, limit: Self.archiveLimit)
        guard let backup = try? PropertyListDecoder().decode(LockerBackup.self, from: data),
              backup.version == 2 else { throw BackupError.invalid }
        return try restoreEntries(backup.documents, profile: backup.profile)
    }

    func restoreLegacyBackup(from url: URL, key: String) throws -> Int {
        guard let bytes = Data(base64Encoded: key.trimmingCharacters(in: .whitespacesAndNewlines)),
              bytes.count == 32 else { throw BackupError.invalidKey }
        let data = try Self.readFile(url, limit: Self.backupLimit + 2 * 1024 * 1024)
        guard let box = try? AES.GCM.SealedBox(combined: data),
              let plain = try? AES.GCM.open(box, using: SymmetricKey(data: bytes)),
              let entries = try? PropertyListDecoder().decode([BackupEntry].self, from: plain),
              !entries.isEmpty else { throw BackupError.invalidKey }
        return try restoreEntries(entries, profile: nil)
    }

    private func restoreEntries(_ entries: [BackupEntry], profile snapshot: BackupProfile?) throws -> Int {
        guard (!entries.isEmpty || snapshot != nil), entries.count <= 2000,
              entries.lazy.flatMap(\.pages).reduce(0, { $0 + $1.count }) <= Self.backupLimit else {
            throw BackupError.invalid
        }
        if let photo = snapshot?.photo {
            guard photo.count <= 3 * 1024 * 1024,
                  let source = CGImageSourceCreateWithData(photo as CFData, nil),
                  CGImageSourceGetCount(source) > 0 else { throw BackupError.invalid }
        }
        try prepare()
        var current = try documents()
        var ids = Set(current.map(\.id))
        var created = [UUID]()
        var committed = false
        defer {
            if !committed { for folder in created { removeFolder(folder) } }
        }
        for entry in entries {
            let record = entry.document
            guard ids.insert(record.id).inserted else { continue }
            guard (1...Self.maximumPhotos).contains(entry.pages.count),
                  entry.pages.reduce(0, { $0 + $1.count }) <= Self.maximumBytes else { throw BackupError.invalid }
            let normalized = try Self.validateNumber(record.fullNumber ?? record.lastFour, for: record.type)
            let folder = UUID()
            let directory = root.appendingPathComponent(folder.uuidString)
            try manager.createDirectory(at: directory, withIntermediateDirectories: false)
            created.append(folder)
            var filenames = [String]()
            for (index, page) in entry.pages.enumerated() {
                let ext = try Self.validate(page, single: entry.pages.count == 1)
                let filename = "\(index + 1).\(ext)"
                try page.write(to: directory.appendingPathComponent(filename), options: Self.protection)
                filenames.append(filename)
            }
            current.append(LockerDocument(id: record.id, folder: folder, type: record.type, name: record.name,
                                          filenames: filenames, lastFour: normalized.suffix, fullNumber: normalized.full,
                                          personalDetails: record.personalDetails?.normalized(for: record.type)))
        }
        if let snapshot {
            let existingProfile = try existingBackupFile(profileURL)
            let existingPortrait = try existingBackupFile(photoURL)
            do {
                try setBackupFile(JSONEncoder().encode(snapshot.details), at: profileURL)
                try setBackupFile(snapshot.photo, at: photoURL)
                if !created.isEmpty { try writeIndex(current) }
            } catch {
                try? setBackupFile(existingProfile, at: profileURL)
                try? setBackupFile(existingPortrait, at: photoURL)
                throw error
            }
        } else if !created.isEmpty {
            try writeIndex(current)
        }
        committed = true
        return created.count
    }

    private func existingBackupFile(_ url: URL) throws -> Data? {
        try manager.fileExists(atPath: url.path) ? Data(contentsOf: url) : nil
    }

    private func setBackupFile(_ data: Data?, at url: URL) throws {
        if let data {
            try data.write(to: url, options: Self.protection)
        } else if manager.fileExists(atPath: url.path) {
            try manager.removeItem(at: url)
        }
    }
}
