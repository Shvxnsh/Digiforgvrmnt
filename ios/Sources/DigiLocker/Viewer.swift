import ImageIO
import PDFKit
import SwiftUI
import UIKit

struct LockerViewer: View {
    @EnvironmentObject private var library: LockerLibrary
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let document: LockerDocument
    @State private var page = 0
    @State private var pdfPages = 0
    @State private var reset = 0
    @State private var profile = false
    @State private var details = false
    @State private var qrPage: DocumentQRPage?
    @State private var qrPageIndex: Int?
    @State private var qrImage: CGImage?
    @State private var qrVisible = false
    @State private var qrLoading = true
    @State private var selectingQR = false
    @State private var choosingQR = false
    @State private var qrUnavailable = false

    private var urls: [URL] { library.files(for: document) }
    private var count: Int { document.isPDF ? pdfPages : urls.count }
    private var qrSupported: Bool { document.type.hasPersonalDetails }
    private var qrURL: URL? { document.isPDF ? urls.first : (urls.indices.contains(page) ? urls[page] : nil) }
    private var qrRegions: [DocumentQRRegion] { qrPageIndex == page ? qrPage?.regions ?? [] : [] }
    private var flipAngle: Double { qrVisible ? 180 : 0 }

    var body: some View {
        ZStack {
            VStack(spacing: 0) {
                LockerHeader("\(document.name)", titleAlignment: .leading) {
                    Button { setProfile(true) } label: {
                        LockerAvatar(photo: library.portrait, name: library.profile.displayName,
                                     size: 39, ring: LockerStyle.ring, stroke: 2)
                            .frame(width: 48, height: 48)
                    }.accessibilityLabel("Open profile card")
                }
                ZStack {
                    documentSurface
                        .modifier(DocumentQRFlip(degrees: flipAngle, isBack: false))
                        .accessibilityHidden(qrVisible).allowsHitTesting(!qrVisible)
                    if let qrImage {
                        qrSurface(qrImage)
                            .modifier(DocumentQRFlip(degrees: flipAngle, isBack: true))
                            .accessibilityHidden(!qrVisible).allowsHitTesting(qrVisible)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(.white, in: RoundedRectangle(cornerRadius: 8))
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(.black.opacity(0.07)))
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                if count > 1 { pager.disabled(qrVisible) }
                actions
            }
            .background(LockerStyle.surface)
            .accessibilityHidden(profile)
            .allowsHitTesting(!profile)

            if profile {
                LockerDocumentProfile(close: { setProfile(false) })
                    .transition(.opacity.combined(with: .scale(scale: reduceMotion ? 1 : 0.98)))
                    .zIndex(1)
            }
        }
        #if targetEnvironment(simulator)
        .task {
            if ProcessInfo.processInfo.environment["LOCKER_SMOKE_SCREEN"] == "portrait" {
                setProfile(true)
            }
        }
        #endif
        .task(id: page) { await loadQRPage() }
        .sheet(isPresented: $selectingQR) {
            if let qrPage {
                DocumentQRRegionPicker(page: qrPage, select: showQR)
            }
        }
        .confirmationDialog("Choose a QR code", isPresented: $choosingQR, titleVisibility: .visible) {
            ForEach(Array(qrRegions.enumerated()), id: \.element.id) { index, region in
                Button("QR code \(index + 1)") { showQR(region) }
            }
            Button("Select area manually") { selectingQR = true }
        }
        .alert("QR preview unavailable", isPresented: $qrUnavailable) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("This page couldn’t be read. Try another page or import a clearer original.")
        }
        .sheet(isPresented: $details) {
            LockerSavedDetails(document: document)
        }
    }

    @ViewBuilder
    private var documentSurface: some View {
        if document.isPDF, let url = urls.first {
            PDFPageView(url: url, page: $page, count: $pdfPages, reset: reset,
                        qrRegions: qrRegions, onQR: showQR)
        } else if urls.indices.contains(page) {
            TabView(selection: $page) {
                ForEach(urls.indices, id: \.self) { index in
                    ZoomPhoto(url: urls[index], reset: reset,
                              qrRegions: index == page ? qrRegions : [], onQR: showQR).tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
        } else {
            Text("This page could not be opened.").foregroundStyle(.secondary)
        }
    }

    private func qrSurface(_ image: CGImage) -> some View {
        ScrollView {
            VStack(spacing: 15) {
                Text("Document QR").font(LockerStyle.font(20, .bold, relativeTo: .title2))
                    .accessibilityAddTraits(.isHeader)
                Image(decorative: image, scale: 1).resizable().interpolation(.none).scaledToFit()
                    .padding(18).background(.white)
                    .frame(maxWidth: 420)
                    .accessibilityLabel("Enlarged code from the imported document")
                Button { setQRVisible(false) } label: {
                    LockerAction(title: "Back to document", icon: "arrow.uturn.backward")
                }
                .buttonStyle(.plain)
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 12).padding(.vertical, 26)
        }
        .background(.white)
        .accessibilityAction(.escape) { setQRVisible(false) }
    }

    private func loadQRPage() async {
        qrPage = nil
        qrImage = nil
        qrVisible = false
        qrLoading = true
        guard qrSupported, let url = qrURL else { qrLoading = false; return }
        let index = document.isPDF ? page : nil
        let worker = Task.detached(priority: .userInitiated) { DocumentQRPage.load(url: url, pdfPage: index) }
        let result = await withTaskCancellationHandler(operation: { await worker.value },
                                                      onCancel: { worker.cancel() })
        guard !Task.isCancelled else { return }
        qrPage = result
        qrPageIndex = page
        qrLoading = false
        #if targetEnvironment(simulator)
        if ProcessInfo.processInfo.environment["LOCKER_SMOKE_SCREEN"] == "qr",
           let region = result?.regions.first {
            showQR(region)
        }
        #endif
    }

    private func showQR(_ region: DocumentQRRegion) {
        guard qrPageIndex == page, let image = qrPage?.crop(region) else { qrUnavailable = true; return }
        qrImage = image
        setQRVisible(true)
    }

    private func openQR() {
        if qrVisible { setQRVisible(false); return }
        guard qrPageIndex == page, qrPage != nil else { qrUnavailable = true; return }
        switch qrRegions.count {
        case 0: selectingQR = true
        case 1:
            if let region = qrRegions.first { showQR(region) }
        default: choosingQR = true
        }
    }

    private func setQRVisible(_ visible: Bool) {
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.40)) { qrVisible = visible }
    }

    private func setProfile(_ visible: Bool) {
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.22)) { profile = visible }
    }

    private var pager: some View {
        HStack {
            Button { turnPage(-1) } label: {
                Image(systemName: "chevron.left").frame(width: 48, height: 44)
            }.disabled(page == 0).accessibilityLabel("Previous page")
            Spacer()
            Text("\(page + 1) / \(count)").font(.subheadline).monospacedDigit()
                .accessibilityLabel("Page \(page + 1) of \(count)")
            Spacer()
            Button { turnPage(1) } label: {
                Image(systemName: "chevron.right").frame(width: 48, height: 44)
            }.disabled(page >= count - 1).accessibilityLabel("Next page")
        }
        .background(.white)
        .overlay(alignment: .top) { Divider() }
    }

    private func turnPage(_ direction: Int) {
        let next = page + direction
        guard (0..<count).contains(next) else { return }
        page = next
        UISelectionFeedbackGenerator().selectionChanged()
    }

    private var actions: some View {
        HStack(spacing: 0) {
            Button { details = true } label: {
                LockerArt(name: "brand_mark_white", tint: LockerStyle.ink).frame(width: 24, height: 24)
                    .frame(maxWidth: .infinity, minHeight: 53)
            }.accessibilityLabel("Document details")
            ShareLink(items: urls) {
                Image(systemName: "square.and.arrow.up").font(.system(size: 22))
                    .frame(maxWidth: .infinity, minHeight: 53)
            }.accessibilityLabel("Share document")
            if qrSupported {
                Button(action: openQR) {
                    Image(systemName: qrVisible ? "arrow.uturn.backward" : "qrcode")
                        .font(.system(size: 22)).frame(maxWidth: .infinity, minHeight: 53)
                }
                .accessibilityLabel(qrVisible ? "Back to document" : "Show document QR")
                .disabled(qrLoading)
            }
            Button { reset += 1 } label: {
                Image(systemName: "rectangle.expand.vertical").font(.system(size: 22))
                    .frame(maxWidth: .infinity, minHeight: 53)
            }.accessibilityLabel("Fit document to screen").disabled(qrVisible)
        }
        .foregroundStyle(LockerStyle.ink)
        .buttonStyle(.plain)
        .background(.white)
        .overlay(alignment: .top) { Divider() }
        .background(Color.white.ignoresSafeArea(edges: .bottom))
    }
}

private struct LockerDocumentProfile: View {
    @EnvironmentObject private var library: LockerLibrary
    @AccessibilityFocusState private var focused: Bool
    let close: () -> Void

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                Color.black.opacity(0.51).ignoresSafeArea()
                    .onTapGesture(perform: close)
                    .accessibilityHidden(true)
                ViewThatFits(in: .vertical) {
                    panel.padding(5)
                    ScrollView {
                        panel.padding(5)
                    }
                    .scrollBounceBehaviorIfAvailable()
                }
                .frame(maxWidth: min(400, geometry.size.width - 35))
                .frame(maxHeight: geometry.size.height - 24)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape, close)
    }

    private var panel: some View {
        VStack(spacing: 0) {
            Color.white.frame(height: 68)
            VStack(spacing: 14) {
                Text(library.profile.displayName)
                    .font(LockerStyle.font(24, .bold, relativeTo: .title2))
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                if !profileDetails.isEmpty {
                    Text(profileDetails).font(.body).multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 20).padding(.top, 85).padding(.bottom, 36)
            .background(LockerStyle.ice, in: RoundedRectangle(cornerRadius: 10))
        }
        .background(.white, in: RoundedRectangle(cornerRadius: 10))
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(alignment: .top) {
            LockerAvatar(photo: library.portrait, name: library.profile.displayName, size: 109,
                         ring: LockerStyle.ring, stroke: 3)
                .padding(4).background(LockerStyle.ice, in: Circle()).padding(.top, 20)
        }
        .overlay(alignment: .topTrailing) {
            Button(action: close) {
                Image(systemName: "xmark.circle.fill")
                    .font(.system(size: 21)).foregroundStyle(.gray)
                    .frame(width: 48, height: 48)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close profile card")
            .accessibilityFocused($focused)
            .onAppear { focused = true }
        }
        .overlay(alignment: .bottom) { poweredBy.offset(y: 16) }
        .padding(.bottom, 18)
    }

    private var profileDetails: String {
        let profile = library.profile
        return [profile.dob.isEmpty ? nil : "DOB : \(profile.dob)",
                profile.gender.isEmpty ? nil : "Gender : \(profile.gender)"]
            .compactMap { $0 }.joined(separator: " | ")
    }

    private var poweredBy: some View {
        let purple = Color(red: 0.41, green: 0.25, blue: 0.99)
        return HStack(spacing: -7) {
            LockerArt(name: "brand_mark_white", tint: purple).frame(width: 24, height: 24)
                .frame(width: 39, height: 39).background(.white, in: Circle())
                .overlay(Circle().strokeBorder(purple, lineWidth: 3))
                .zIndex(1)
            VStack(alignment: .leading, spacing: 0) {
                Text("Powered by").font(.system(size: 6).italic())
                Text("DigiLocker").font(.system(size: 11, weight: .bold))
            }
            .foregroundStyle(.white).padding(.leading, 11).padding(.trailing, 6)
            .frame(height: 27).background(purple, in: RoundedRectangle(cornerRadius: 4))
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Powered by DigiLocker")
    }
}

private extension View {
    @ViewBuilder
    func scrollBounceBehaviorIfAvailable() -> some View {
        if #available(iOS 16.4, *) { scrollBounceBehavior(.basedOnSize) }
        else { self }
    }
}

private struct PDFPageView: UIViewRepresentable {
    let url: URL
    @Binding var page: Int
    @Binding var count: Int
    let reset: Int
    let qrRegions: [DocumentQRRegion]
    let onQR: (DocumentQRRegion) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> PDFView {
        let view = PDFView()
        view.backgroundColor = .white
        view.displayMode = .singlePage
        view.displayDirection = .horizontal
        view.autoScales = true
        view.usePageViewController(true)
        let doubleTap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.zoomPDF(_:)))
        doubleTap.numberOfTapsRequired = 2
        view.addGestureRecognizer(doubleTap)
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tapQR(_:)))
        tap.require(toFail: doubleTap)
        tap.delegate = context.coordinator
        view.addGestureRecognizer(tap)
        context.coordinator.observer = NotificationCenter.default.addObserver(
            forName: .PDFViewPageChanged, object: view, queue: .main
        ) { [weak view, weak coordinator = context.coordinator] _ in
            DispatchQueue.main.async {
                guard let view, let current = view.currentPage, let document = view.document else { return }
                let index = document.index(for: current)
                guard index < document.pageCount else { return }
                guard let coordinator, coordinator.owner.page != index else { return }
                coordinator.lastPage = index
                coordinator.owner.page = index
            }
        }
        return view
    }

    func updateUIView(_ view: PDFView, context: Context) {
        let coordinator = context.coordinator
        coordinator.owner = self
        if coordinator.url != url {
            coordinator.url = url
            view.document = PDFDocument(url: url)
            let pageCount = view.document?.pageCount ?? 0
            DispatchQueue.main.async {
                guard coordinator.url == url else { return }
                coordinator.owner.count = pageCount
            }
        }
        if coordinator.lastPage != page, let pdf = view.document,
           (0..<pdf.pageCount).contains(page), let target = pdf.page(at: page) {
            coordinator.lastPage = page
            view.go(to: target)
        }
        if coordinator.reset != reset {
            coordinator.reset = reset
            view.autoScales = true
            view.scaleFactor = view.scaleFactorForSizeToFit
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var owner: PDFPageView
        var lastPage = 0

        @objc func zoomPDF(_ gesture: UITapGestureRecognizer) {
            guard let view = gesture.view as? PDFView else { return }
            let fitted = view.scaleFactorForSizeToFit
            guard fitted.isFinite, fitted > 0 else { return }
            view.maxScaleFactor = max(view.maxScaleFactor, fitted * 3)
            view.scaleFactor = view.scaleFactor > fitted * 1.1 ? fitted : fitted * 2
        }

        func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            qrRegion(gestureRecognizer) != nil
        }

        @objc func tapQR(_ gesture: UITapGestureRecognizer) {
            if let region = qrRegion(gesture) { owner.onQR(region) }
        }

        private func qrRegion(_ gesture: UIGestureRecognizer) -> DocumentQRRegion? {
            guard !owner.qrRegions.isEmpty, let view = gesture.view as? PDFView, let page = view.currentPage,
                  view.document?.index(for: page) == owner.page else { return nil }
            let bounds = view.convert(page.bounds(for: .cropBox), from: page).standardized
            return DocumentQRPage.region(at: gesture.location(in: view), in: bounds, among: owner.qrRegions)
        }

        var observer: NSObjectProtocol?
        var url: URL?
        var reset = 0
        init(_ owner: PDFPageView) { self.owner = owner }
        deinit { if let observer { NotificationCenter.default.removeObserver(observer) } }
    }
}

private struct ZoomPhoto: UIViewRepresentable {
    let url: URL
    let reset: Int
    let qrRegions: [DocumentQRRegion]
    let onQR: (DocumentQRRegion) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> UIScrollView {
        let view = UIScrollView()
        view.minimumZoomScale = 1
        view.maximumZoomScale = 5
        view.delegate = context.coordinator
        view.showsHorizontalScrollIndicator = false
        view.showsVerticalScrollIndicator = false
        let doubleTap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.zoomPhoto(_:)))
        doubleTap.numberOfTapsRequired = 2
        view.addGestureRecognizer(doubleTap)
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tapQR(_:)))
        tap.require(toFail: doubleTap)
        tap.delegate = context.coordinator
        view.addGestureRecognizer(tap)
        let image = context.coordinator.image
        image.translatesAutoresizingMaskIntoConstraints = false
        image.contentMode = .scaleAspectFit
        image.isAccessibilityElement = true
        image.accessibilityLabel = "Document photo"
        view.addSubview(image)
        NSLayoutConstraint.activate([
            image.leadingAnchor.constraint(equalTo: view.contentLayoutGuide.leadingAnchor),
            image.trailingAnchor.constraint(equalTo: view.contentLayoutGuide.trailingAnchor),
            image.topAnchor.constraint(equalTo: view.contentLayoutGuide.topAnchor),
            image.bottomAnchor.constraint(equalTo: view.contentLayoutGuide.bottomAnchor),
            image.widthAnchor.constraint(equalTo: view.frameLayoutGuide.widthAnchor),
            image.heightAnchor.constraint(equalTo: view.frameLayoutGuide.heightAnchor)
        ])
        context.coordinator.load = Task { [weak image] in
            let decoded = await Task.detached(priority: .userInitiated) {
                let options: [CFString: Any] = [
                    kCGImageSourceCreateThumbnailFromImageAlways: true,
                    kCGImageSourceCreateThumbnailWithTransform: true,
                    kCGImageSourceThumbnailMaxPixelSize: 3200,
                    kCGImageSourceShouldCacheImmediately: true
                ]
                guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil as CGImage? }
                return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
            }.value
            guard !Task.isCancelled else { return }
            image?.image = decoded.map { UIImage(cgImage: $0) } ?? UIImage(systemName: "exclamationmark.triangle")
        }
        return view
    }

    func updateUIView(_ view: UIScrollView, context: Context) {
        let coordinator = context.coordinator
        coordinator.owner = self
        if coordinator.reset != reset {
            coordinator.reset = reset
            view.setZoomScale(1, animated: true)
        }
    }

    static func dismantleUIView(_ view: UIScrollView, coordinator: Coordinator) {
        coordinator.load?.cancel()
    }

    final class Coordinator: NSObject, UIScrollViewDelegate, UIGestureRecognizerDelegate {
        var owner: ZoomPhoto
        init(_ owner: ZoomPhoto) { self.owner = owner }
        let image = UIImageView()
        var load: Task<Void, Never>?
        var reset = 0

        func viewForZooming(in scrollView: UIScrollView) -> UIView? { image }

        func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            qrRegion(gestureRecognizer) != nil
        }

        @objc func tapQR(_ gesture: UITapGestureRecognizer) {
            if let region = qrRegion(gesture) { owner.onQR(region) }
        }

        private func qrRegion(_ gesture: UIGestureRecognizer) -> DocumentQRRegion? {
            guard !owner.qrRegions.isEmpty, let photo = image.image else { return nil }
            let bounds = DocumentQRPage.aspectFit(photo.size, in: image.bounds)
            return DocumentQRPage.region(at: gesture.location(in: image), in: bounds, among: owner.qrRegions)
        }

        @objc func zoomPhoto(_ gesture: UITapGestureRecognizer) {
            guard let view = gesture.view as? UIScrollView, image.image != nil else { return }
            if view.zoomScale > 1.1 {
                view.setZoomScale(1, animated: true)
                return
            }
            let point = gesture.location(in: image)
            let size = CGSize(width: view.bounds.width / 2, height: view.bounds.height / 2)
            let rect = CGRect(x: point.x - size.width / 2, y: point.y - size.height / 2,
                              width: size.width, height: size.height)
            view.zoom(to: rect, animated: true)
        }
    }
}
