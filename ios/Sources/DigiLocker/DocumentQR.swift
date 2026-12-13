import CoreImage
import ImageIO
import PDFKit
import SwiftUI
import Vision

struct DocumentQRRegion: Identifiable, Sendable {
    let id = UUID()
    let bounds: CGRect

    init(bounds: CGRect) { self.bounds = bounds }
}

struct DocumentQRPage: Sendable {
    let image: CGImage
    let regions: [DocumentQRRegion]
    static let canvas = CGRect(x: 0, y: 0, width: 1, height: 1)

    static func load(url: URL, pdfPage: Int?) -> Self? {
        let image: CGImage?
        if let pdfPage {
            image = renderPDF(url: url, index: pdfPage)
        } else if let source = CGImageSourceCreateWithURL(url as CFURL, nil) {
            let options: [CFString: Any] = [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: 3600
            ]
            image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
        } else {
            image = nil
        }
        guard let image, !Task.isCancelled else { return nil }
        return Self(image: image)
    }

    init(image: CGImage) {
        self.image = image
        let imageRect = CGRect(x: 0, y: 0, width: CGFloat(image.width), height: CGFloat(image.height))
        let request = VNDetectBarcodesRequest()
        request.symbologies = [.qr]
        let detected: [CGRect]
        do {
            try VNImageRequestHandler(cgImage: image, orientation: .up).perform([request])
            detected = (request.results ?? []).map(\.boundingBox)
        } catch {
            detected = []
        }
        let boxes: [CGRect]
        if detected.isEmpty {
            let context = CIContext(options: [.useSoftwareRenderer: true])
            let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: context,
                                      options: [CIDetectorAccuracy: CIDetectorAccuracyHigh])
            boxes = (detector?.features(in: CIImage(cgImage: image)) ?? []).compactMap { feature in
                guard feature is CIQRCodeFeature else { return nil }
                let box = feature.bounds
                return CGRect(x: box.minX / imageRect.width, y: box.minY / imageRect.height,
                              width: box.width / imageRect.width, height: box.height / imageRect.height)
            }
        } else {
            boxes = detected
        }
        regions = boxes.compactMap { rect in
            let bounds = CGRect(x: rect.minX, y: 1 - rect.maxY, width: rect.width, height: rect.height)
                .intersection(Self.canvas)
            return bounds.isEmpty ? nil : DocumentQRRegion(bounds: bounds)
        }
        .sorted { ($0.bounds.minY, $0.bounds.minX) < ($1.bounds.minY, $1.bounds.minX) }
    }

    func crop(_ region: DocumentQRRegion, padding: CGFloat = 0.20) -> CGImage? {
        let rect = region.bounds
        let expanded = rect.insetBy(dx: -rect.width * padding, dy: -rect.height * padding)
            .intersection(Self.canvas)
        let pixels = CGRect(x: expanded.minX * CGFloat(image.width), y: expanded.minY * CGFloat(image.height),
                            width: expanded.width * CGFloat(image.width), height: expanded.height * CGFloat(image.height))
            .integral
        guard !pixels.isEmpty else { return nil }
        return image.cropping(to: pixels)
    }

    static func region(at point: CGPoint, in rect: CGRect, among regions: [DocumentQRRegion]) -> DocumentQRRegion? {
        guard rect.width > 0, rect.height > 0, rect.contains(point) else { return nil }
        let normalized = CGPoint(x: (point.x - rect.minX) / rect.width, y: (point.y - rect.minY) / rect.height)
        return regions
            .filter { $0.bounds.insetBy(dx: -min(10 / rect.width, 0.035), dy: -min(10 / rect.height, 0.035))
                .contains(normalized) }
            .min { distance(from: normalized, to: $0.bounds) < distance(from: normalized, to: $1.bounds) }
    }

    private static func distance(from point: CGPoint, to rect: CGRect) -> CGFloat {
        hypot(point.x - rect.midX, point.y - rect.midY)
    }

    static func aspectFit(_ size: CGSize, in bounds: CGRect) -> CGRect {
        guard size.width > 0, size.height > 0, bounds.width > 0, bounds.height > 0 else { return .zero }
        let scale = min(bounds.width / size.width, bounds.height / size.height)
        let w = size.width * scale
        let h = size.height * scale
        return CGRect(x: bounds.midX - w / 2, y: bounds.midY - h / 2, width: w, height: h)
    }

    private static func renderPDF(url: URL, index: Int) -> CGImage? {
        guard let pdf = CGPDFDocument(url as CFURL), !pdf.isEncrypted || pdf.isUnlocked,
              let page = pdf.page(at: index + 1) else { return nil }
        let box = page.getBoxRect(.cropBox).standardized
        guard box.width.isFinite, box.height.isFinite, box.width > 0, box.height > 0 else { return nil }
        let rotated = abs(page.rotationAngle) % 180 == 90
        let scale = 3600 / max(box.width, box.height)
        let w = max(1, Int(((rotated ? box.height : box.width) * scale).rounded()))
        let h = max(1, Int(((rotated ? box.width : box.height) * scale).rounded()))
        let rect = CGRect(x: 0, y: 0, width: CGFloat(w), height: CGFloat(h))
        guard let context = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8,
                                      bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
                                      bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return nil }
        context.setFillColor(gray: 1, alpha: 1)
        context.fill(rect)
        context.concatenate(page.getDrawingTransform(.cropBox, rect: rect, rotate: 0, preserveAspectRatio: true))
        context.drawPDFPage(page)
        return context.makeImage()
    }
}

struct DocumentQRFlip: AnimatableModifier {
    var degrees: Double
    let isBack: Bool

    var animatableData: Double {
        get { degrees }
        set { degrees = newValue }
    }

    func body(content: Content) -> some View {
        let showBack = degrees >= 90
        content
            .rotation3DEffect(.degrees(isBack ? degrees - 180 : degrees), axis: (x: 0, y: 1, z: 0), perspective: 0.45)
            .opacity(showBack == isBack ? 1 : 0)
    }
}

struct DocumentQRRegionPicker: View {
    @Environment(\.dismiss) private var dismiss
    let page: DocumentQRPage
    let select: (DocumentQRRegion) -> Void
    @State private var selection: CGRect?
    @GestureState private var liveSelection: CGRect?

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Text("Drag a box around the QR on the original page.").font(.subheadline)
                    .multilineTextAlignment(.center).padding(.horizontal)
                GeometryReader { geometry in
                    let bounds = CGRect(origin: .zero, size: geometry.size)
                    let rect = DocumentQRPage.aspectFit(CGSize(width: CGFloat(page.image.width), height: CGFloat(page.image.height)), in: bounds)
                    ZStack(alignment: .topLeading) {
                        Image(decorative: page.image, scale: 1).resizable()
                            .frame(width: rect.width, height: rect.height).position(x: rect.midX, y: rect.midY)
                        if let selected = liveSelection ?? selection {
                            let size = CGSize(width: selected.width * rect.width, height: selected.height * rect.height)
                            Rectangle().strokeBorder(LockerStyle.accent, lineWidth: 2)
                                .background(LockerStyle.accent.opacity(0.13))
                                .frame(width: size.width, height: size.height)
                                .position(x: rect.minX + selected.midX * rect.width,
                                          y: rect.minY + selected.midY * rect.height)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .contentShape(Rectangle())
                    .gesture(DragGesture(minimumDistance: 6)
                        .updating($liveSelection) { value, state, _ in state = normalized(value, in: rect) }
                        .onEnded { selection = normalized($0, in: rect) })
                }
            }
            .padding(.vertical)
            .navigationTitle("Select QR area").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Enlarge") {
                        if let selection {
                            select(DocumentQRRegion(bounds: selection))
                            dismiss()
                        }
                    }.disabled(selection == nil)
                }
            }
        }
    }

    private func normalized(_ drag: DragGesture.Value, in rect: CGRect) -> CGRect? {
        guard rect.width > 0, rect.height > 0 else { return nil }
        let raw = CGRect(x: min(drag.startLocation.x, drag.location.x), y: min(drag.startLocation.y, drag.location.y),
                         width: abs(drag.translation.width), height: abs(drag.translation.height))
            .intersection(rect)
        guard raw.width >= 8, raw.height >= 8 else { return nil }
        return CGRect(x: (raw.minX - rect.minX) / rect.width, y: (raw.minY - rect.minY) / rect.height,
                      width: raw.width / rect.width, height: raw.height / rect.height)
    }
}

