import CoreImage.CIFilterBuiltins
import UIKit
import Vision
import XCTest
@testable import DigiLocker

final class DocumentQRTests: XCTestCase {
    private let payload = "Synthetic QR viewer test"

    func testDetectsAndCropsOriginalCodeInPhoto() throws {
        let image = try XCTUnwrap(makePage().cgImage)
        let page = DocumentQRPage(image: image)
        let region = try XCTUnwrap(page.regions.first, "Synthetic QR should be detected on the photo")
        XCTAssertGreaterThan(region.bounds.midX, 0.55)
        XCTAssertGreaterThan(region.bounds.midY, 0.45)
        let crop = try XCTUnwrap(page.crop(region))
        XCTAssertEqual(try decodedQR(crop), payload)
        let view = CGRect(x: 20, y: 100, width: 320, height: 200)
        let touch = CGPoint(x: view.minX + region.bounds.midX * view.width,
                            y: view.minY + region.bounds.midY * view.height)
        XCTAssertEqual(DocumentQRPage.region(at: touch, in: view, among: page.regions)?.id, region.id)
        XCTAssertNil(DocumentQRPage.region(at: view.origin, in: view, among: page.regions))
    }

    func testPDFQRUsesSelectedPageAndLeavesFileUnchanged() throws {
        let image = try makePage()
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".pdf")
        defer { try? FileManager.default.removeItem(at: url) }
        let bounds = CGRect(origin: .zero, size: image.size)
        try UIGraphicsPDFRenderer(bounds: bounds).writePDF(to: url) { context in
            context.beginPage()
            context.beginPage()
            image.draw(in: bounds)
        }
        let original = try Data(contentsOf: url)
        let blank = try XCTUnwrap(DocumentQRPage.load(url: url, pdfPage: 0))
        XCTAssertTrue(blank.regions.isEmpty)
        let result = try XCTUnwrap(DocumentQRPage.load(url: url, pdfPage: 1))
        let crop = try XCTUnwrap(result.regions.first.flatMap { result.crop($0) }, "Synthetic QR should be detected and cropped on PDF page 2")
        XCTAssertEqual(try decodedQR(crop), payload)
        XCTAssertEqual(try Data(contentsOf: url), original)
    }

    private func makePage() throws -> UIImage {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(payload.utf8)
        let output = try XCTUnwrap(filter.outputImage)
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 5, y: 5))
        let code = try XCTUnwrap(CIContext().createCGImage(scaled, from: scaled.extent))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: 440, height: 320), format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 440, height: 320))
            context.cgContext.interpolationQuality = .none
            UIImage(cgImage: code).draw(at: CGPoint(x: 260, y: 150))
        }
    }

    private func decodedQR(_ image: CGImage) throws -> String? {
        let request = VNDetectBarcodesRequest()
        request.symbologies = [.qr]
        if (try? VNImageRequestHandler(cgImage: image, orientation: .up).perform([request])) != nil,
           let value = request.results?.first?.payloadStringValue {
            return value
        }
        let context = CIContext(options: [.useSoftwareRenderer: true])
        let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: context,
                                  options: [CIDetectorAccuracy: CIDetectorAccuracyHigh])
        return detector?.features(in: CIImage(cgImage: image)).compactMap {
            ($0 as? CIQRCodeFeature)?.messageString
        }.first
    }
}

