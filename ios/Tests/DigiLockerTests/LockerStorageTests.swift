import CryptoKit
import XCTest
import UIKit
@testable import DigiLocker

final class LockerStorageTests: XCTestCase {
    func testLegacyRecordsAndPortraitSurviveLoad() async throws {
        let root = try newRoot()
        defer { try? FileManager.default.removeItem(at: root) }
        let folder = UUID()
        let folderURL = root.appendingPathComponent(folder.uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: folderURL, withIntermediateDirectories: true)
        let photo = samplePhoto()
        let file = folderURL.appendingPathComponent("1.png")
        try photo.write(to: file)
        try photo.write(to: root.appendingPathComponent("profile.jpg"))
        let legacy = """
        [{"id":"\(UUID())","folder":"\(folder)","type":"Aadhaar Card","name":"Aadhaar Card",
          "filenames":["1.png"],"lastFour":"0123"}]
        """
        try Data(legacy.utf8).write(to: root.appendingPathComponent("documents.json"))
        let profile = LockerProfile(name: "Alex Example", dob: "01-01-2000")
        try JSONEncoder().encode(profile).write(to: root.appendingPathComponent("profile.json"))

        let storage = LockerStorage(root: root)
        let restored = try await storage.restoreDocuments()
        let savedProfile = try await storage.profile()
        XCTAssertEqual(restored.first?.subtitle, "xxxxxxxx0123")
        XCTAssertEqual(savedProfile.0.name, profile.name)
        XCTAssertEqual(savedProfile.1, photo)
        XCTAssertEqual(try Data(contentsOf: file), photo)
    }

    func testOptionalNumbersAndEditingKeepOriginalFiles() async throws {
        let root = try newRoot()
        defer { try? FileManager.default.removeItem(at: root) }
        let storage = LockerStorage(root: root)
        let source = ImportSource.photo(samplePhoto())
        let pan = try await storage.save([source], as: .pan, name: "", number: "123a", replacing: nil)
        let saved = try XCTUnwrap(pan.first)
        XCTAssertEqual(saved.maskedNumber, "xxxxxx123A")
        let file = root.appendingPathComponent(saved.folder.uuidString).appendingPathComponent("1.png")
        let original = try Data(contentsOf: file)
        XCTAssertEqual(original, samplePhoto())
        let notes = LockerPersonalDetails(holder: "Sample Holder", birthDate: "2000-01-01", extra: "Sample Parent")
        let details = try await storage.editDetails(id: saved.id, name: "  Sample PAN  ", number: "", personalDetails: notes)
        XCTAssertEqual(details.first?.personalDetails?.holder, "Sample Holder")
        XCTAssertEqual(details.first?.name, "Sample PAN")
        XCTAssertEqual(details.first?.lastFour, "")
        XCTAssertEqual(details.first?.folder, saved.folder)
        XCTAssertEqual(try Data(contentsOf: file), original)

        let licence = try await storage.save([source, source], as: .licence, name: "", number: "4321", replacing: nil)
        XCTAssertEqual(licence.first?.maskedNumber, "xxxxxxxxxxx4321")
        XCTAssertEqual(licence.first?.filenames, ["1.png", "2.png"])
        let reopened = try await LockerStorage(root: root).restoreDocuments()
        XCTAssertEqual(reopened.first?.lastFour, "4321")
        do {
            _ = try await storage.editDetails(id: try XCTUnwrap(licence.first?.id), name: "Bad edit", number: "123A")
            XCTFail("A Driving Licence suffix must contain four digits")
        } catch LockerError.invalidLicence {}
        let afterFailure = try await storage.documents()
        XCTAssertEqual(afterFailure.first?.name, DocumentType.licence.rawValue)
        XCTAssertEqual(afterFailure.first?.lastFour, "4321")
    }

    func testPDFReplaceInvalidImportAndDelete() async throws {
        let root = try newRoot()
        defer { try? FileManager.default.removeItem(at: root) }
        let storage = LockerStorage(root: root)
        let pdfURL = root.appendingPathComponent("fixture.pdf")
        let page = CGRect(x: 0, y: 0, width: 100, height: 140)
        let renderer = UIGraphicsPDFRenderer(bounds: page)
        try renderer.writePDF(to: pdfURL) { context in
            for _ in 0..<2 {
                context.beginPage()
                context.cgContext.fill(CGRect(x: 10, y: 10, width: 20, height: 20))
            }
        }
        let rows = try await storage.save([.file(pdfURL)], as: .aadhaar, name: "", number: "0012", replacing: nil)
        let first = try XCTUnwrap(rows.first)
        XCTAssertTrue(first.isPDF)
        let originalPDF = root.appendingPathComponent(first.folder.uuidString).appendingPathComponent("1.pdf")
        XCTAssertEqual(try Data(contentsOf: originalPDF), try Data(contentsOf: pdfURL))
        do {
            _ = try await storage.save([.file(pdfURL), .photo(samplePhoto())], as: .aadhaar,
                                       name: "", number: "", replacing: first.id)
            XCTFail("A PDF cannot be combined with photos")
        } catch LockerError.invalidFiles {}
        let unchanged = try await storage.documents()
        XCTAssertEqual(unchanged.first?.folder, first.folder)
        let replaced = try await storage.save([.photo(samplePhoto())], as: .aadhaar, name: "",
                                               number: "0009", replacing: first.id)
        XCTAssertEqual(replaced.first?.id, first.id)
        XCTAssertEqual(replaced.first?.isPDF, false)
        XCTAssertFalse(FileManager.default.fileExists(atPath: root.appendingPathComponent(first.folder.uuidString).path))
        let empty = try await storage.remove(id: first.id)
        XCTAssertTrue(empty.isEmpty)
    }

    func testSingleFileBackupRestoresDocumentsProfileAndPhotos() async throws {
        let root = try newRoot()
        defer { try? FileManager.default.removeItem(at: root) }
        let destination = try newRoot()
        defer { try? FileManager.default.removeItem(at: destination) }
        let storage = LockerStorage(root: root)
        let target = LockerStorage(root: destination)
        let photo = samplePhoto()
        let profile = LockerProfile(name: "Sample Person", dob: "2000-01-01")
        try await storage.saveProfile(profile)
        let profilePhoto = try await storage.savePortrait(photo)
        let notes = LockerPersonalDetails(holder: "Sample Person", birthDate: "2000-01-01", portrait: photo)
        let rows = try await storage.save([.photo(photo)], as: .pan, name: "Test", number: "ABCDE1234F",
                                          personalDetails: notes, replacing: nil)
        let original = try XCTUnwrap(rows.first)
        let data = try await storage.makeBackup()
        let url = root.appendingPathComponent("test.locker")
        try data.write(to: url)
        let restored = try await target.restoreBackup(from: url)
        let duplicates = try await target.restoreBackup(from: url)
        let records = try await target.restoreDocuments()
        let restoredProfile = try await target.profile()
        XCTAssertEqual(restored, 1)
        XCTAssertEqual(duplicates, 0)
        XCTAssertEqual(restoredProfile.0.name, profile.name)
        XCTAssertEqual(restoredProfile.1, profilePhoto)
        let record = try XCTUnwrap(records.first)
        XCTAssertEqual(record.id, original.id)
        XCTAssertEqual(record.displayNumber, "ABCDE1234F")
        XCTAssertEqual(record.personalDetails?.portrait, photo)
        let file = destination.appendingPathComponent(record.folder.uuidString).appendingPathComponent("1.png")
        XCTAssertEqual(try Data(contentsOf: file), photo)
    }

    func testOlderEncryptedBackupStillRestoresWithRecoveryKey() async throws {
        struct LegacyEntry: Encodable {
            let document: LockerDocument
            let pages: [Data]
        }
        let root = try newRoot()
        defer { try? FileManager.default.removeItem(at: root) }
        let storage = LockerStorage(root: root)
        let photo = samplePhoto()
        let doc = LockerDocument(id: UUID(), folder: UUID(), type: .aadhaar, name: "Test", filenames: ["1.png"], lastFour: "0123")
        let payload = try PropertyListEncoder().encode([LegacyEntry(document: doc, pages: [photo])])
        let key = SymmetricKey(size: .bits256)
        let sealed = try AES.GCM.seal(payload, using: key)
        let data = try XCTUnwrap(sealed.combined)
        let url = root.appendingPathComponent("legacy.locker")
        try data.write(to: url)
        do {
            _ = try await storage.restoreLegacyBackup(from: url, key: Data(repeating: 0, count: 32).base64EncodedString())
            XCTFail("Wrong key accepted")
        } catch BackupError.invalidKey {}
        let count = try await storage.restoreLegacyBackup(from: url, key: key.withUnsafeBytes { Data($0).base64EncodedString() })
        XCTAssertEqual(count, 1)
    }

    func testFullLicenceFormatAndClearing() async throws {
        let root = try newRoot()
        defer { try? FileManager.default.removeItem(at: root) }
        let storage = LockerStorage(root: root)
        let records = try await storage.save([.photo(samplePhoto())], as: .licence, name: "",
                                             number: "mh-01 2026 0000001", replacing: nil)
        let licence = try XCTUnwrap(records.first)
        XCTAssertEqual(licence.displayNumber, "MH-01 2026 0000001")
        let updated = try await storage.editDetails(id: licence.id, name: licence.name, number: "")
        XCTAssertNil(updated.first?.displayNumber)
        XCTAssertEqual(updated.first?.folder, licence.folder)
    }

    private func newRoot() throws -> URL {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        return root
    }

    private func samplePhoto() -> Data {
        UIGraphicsImageRenderer(size: CGSize(width: 32, height: 48)).pngData { context in
            context.cgContext.setFillColor(red: 0.15, green: 0.32, blue: 0.7, alpha: 1)
            context.fill(CGRect(x: 0, y: 0, width: 32, height: 48))
        }
    }
}
