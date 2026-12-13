import CoreText
import SwiftUI
import UIKit

enum LockerStyle {
    static let purple = Color(red: 65 / 255, green: 35 / 255, blue: 208 / 255)
    static let accent = Color(red: 85 / 255, green: 52 / 255, blue: 242 / 255)
    static let surface = Color(red: 250 / 255, green: 250 / 255, blue: 250 / 255)
    static let lavender = Color(red: 238 / 255, green: 233 / 255, blue: 1)
    static let ice = Color(red: 219 / 255, green: 246 / 255, blue: 1)
    static let ring = Color(red: 0.28, green: 0.67, blue: 0.47)
    static let orange = Color(red: 245 / 255, green: 131 / 255, blue: 34 / 255)
    static let ink = Color(red: 0.11, green: 0.10, blue: 0.14)

    static func activateFonts() {
        for name in ["metropolis_regular", "metropolis_semi_bold", "metropolis_bold"] {
            guard let url = Bundle.module.url(forResource: name, withExtension: "otf", subdirectory: "Artwork") else {
                continue
            }
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
    }

    static func font(_ size: CGFloat, _ weight: Font.Weight = .regular,
                     relativeTo textStyle: Font.TextStyle = .body) -> Font {
        let name = weight == .bold ? "Metropolis-Bold"
            : weight == .semibold ? "Metropolis-SemiBold" : "Metropolis-Regular"
        return UIFont(name: name, size: size) != nil
            ? .custom(name, size: size, relativeTo: textStyle)
            : .system(size: UIFontMetrics.default.scaledValue(for: size), weight: weight)
    }
}

struct LockerCurve: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.move(to: .zero)
            path.addLine(to: CGPoint(x: rect.width, y: 0))
            path.addLine(to: CGPoint(x: rect.width, y: rect.height * 0.71))
            path.addCurve(to: CGPoint(x: 0, y: rect.height * 0.94),
                          control1: CGPoint(x: rect.width * 0.69, y: rect.height),
                          control2: CGPoint(x: rect.width * 0.38, y: rect.height * 1.05))
            path.closeSubpath()
        }
    }
}

struct LockerArt: View {
    let name: String
    var tint: Color?
    var fallback = "doc.text"

    private static let cache = NSCache<NSString, UIImage>()

    private func artwork() -> UIImage? {
        guard !name.isEmpty else { return nil }
        let key = name as NSString
        if let cached = Self.cache.object(forKey: key) { return cached }
        guard let url = Bundle.module.url(forResource: name, withExtension: "png", subdirectory: "Artwork"),
              let image = UIImage(contentsOfFile: url.path) else { return nil }
        Self.cache.setObject(image, forKey: key)
        return image
    }

    var body: some View {
        if let image = artwork() {
            if let tint {
                Image(uiImage: image).renderingMode(.template).resizable().scaledToFit().foregroundStyle(tint)
            } else {
                Image(uiImage: image).resizable().scaledToFit()
            }
        } else {
            Image(systemName: fallback).resizable().scaledToFit().foregroundStyle(tint ?? LockerStyle.accent)
        }
    }
}

struct IssuerArt: View {
    let type: DocumentType
    var body: some View {
        LockerArt(name: type.art ?? "", fallback: "person.text.rectangle")
            .accessibilityHidden(true)
    }
}

struct LockerWordmark: View {
    var body: some View {
        HStack(spacing: 5) {
            LockerArt(name: "india_emblem_white").frame(width: 14, height: 23)
            LockerArt(name: "brand_mark_white").frame(width: 23, height: 23)
            Text("DigiLocker").font(LockerStyle.font(19, .bold))
        }
        .foregroundStyle(.white)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("DigiLocker")
    }
}

struct LockerAvatar: View {
    var photo: UIImage?
    let name: String
    let size: CGFloat
    var ring = Color.white
    var stroke: CGFloat = 3
    var cornerRadius: CGFloat?

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius ?? size / 2)
        Group {
            if let photo {
                Image(uiImage: photo).resizable().scaledToFill()
            } else {
                Text(String(name.first ?? "D").uppercased())
                    .font(LockerStyle.font(size * 0.42, .bold))
                    .foregroundStyle(LockerStyle.purple)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(LockerStyle.lavender)
            }
        }
        .frame(width: size, height: size)
        .clipShape(shape)
        .overlay(shape.strokeBorder(ring, lineWidth: stroke))
        .accessibilityHidden(true)
    }
}

struct LockerHeader<Trailing: View>: View {
    @Environment(\.dismiss) private var dismiss
    let title: String
    var color = Color.white
    var tint = LockerStyle.ink
    let titleAlignment: Alignment
    let trailing: Trailing

    init(_ title: String, color: Color = .white, tint: Color = LockerStyle.ink,
         titleAlignment: Alignment = .center, @ViewBuilder trailing: () -> Trailing) {
        self.title = title
        self.color = color
        self.tint = tint
        self.titleAlignment = titleAlignment
        self.trailing = trailing()
    }

    var body: some View {
        ZStack(alignment: titleAlignment) {
            Text(title)
                .font(LockerStyle.font(18, .semibold, relativeTo: .headline))
                .lineLimit(1)
                .padding(.leading, titleAlignment == .leading ? 56 : 97)
                .padding(.trailing, titleAlignment == .leading ? 62 : 97)
                .accessibilityAddTraits(.isHeader)
            HStack {
                Button { dismiss() } label: {
                    Image(systemName: "arrow.left").font(.system(size: 20, weight: .medium))
                        .frame(width: 48, height: 48)
                }
                .accessibilityLabel("Back")
                Spacer()
                trailing
            }
            .padding(.trailing, 10)
        }
        .buttonStyle(.plain)
        .foregroundStyle(tint)
        .frame(minHeight: 52)
        .background(color)
    }
}

extension LockerHeader where Trailing == EmptyView {
    init(_ title: String, color: Color = .white, tint: Color = LockerStyle.ink) {
        self.init(title, color: color, tint: tint) { EmptyView() }
    }
}

struct LockerSearchBar: View {
    let placeholder: String
    @Binding var query: String
    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass").foregroundStyle(.secondary).accessibilityHidden(true)
            TextField(placeholder, text: $query)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.search)
            if !query.isEmpty {
                Button { query = "" } label: {
                    Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary).frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.leading, 17)
        .padding(.trailing, query.isEmpty ? 17 : 3)
        .frame(minHeight: 46)
        .background(.white, in: Capsule())
        .overlay(Capsule().strokeBorder(.black.opacity(0.09)))
    }
}

struct LockerAction: View {
    let title: String
    var icon: String? = nil
    var tint: Color = .white
    var fill = LockerStyle.accent

    var body: some View {
        HStack(spacing: 7) {
            if let icon { Image(systemName: icon) }
            Text(title).font(LockerStyle.font(14, .semibold)).multilineTextAlignment(.center)
        }
        .foregroundStyle(tint)
        .padding(.horizontal, 16)
        .frame(minHeight: 42)
        .background(fill, in: Capsule())
    }
}

struct LockerGroup: ViewModifier {
    func body(content: Content) -> some View {
        content
            .background(.white, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(.black.opacity(0.19)))
    }
}

extension View {
    func lockerGroup() -> some View { modifier(LockerGroup()) }
}

struct LockerHeading: View {
    let title: String
    var body: some View {
        Text(title).font(LockerStyle.font(17, .bold, relativeTo: .headline)).accessibilityAddTraits(.isHeader)
    }
}

extension View {
    func lockerKeyboard() -> some View {
        scrollDismissesKeyboard(.interactively)
            .toolbar {
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button("Done") {
                        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder),
                                                        to: nil, from: nil, for: nil)
                    }
                }
            }
    }
}

struct ImportedLabel: View {
    var body: some View {
        Label("Imported copy", systemImage: "tray.and.arrow.down")
            .font(.caption.weight(.medium))
            .foregroundStyle(LockerStyle.purple)
            .fixedSize(horizontal: false, vertical: true)
    }
}
