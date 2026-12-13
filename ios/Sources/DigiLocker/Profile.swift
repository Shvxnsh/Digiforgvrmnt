import PhotosUI
import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct LockerMenu: View {
    @EnvironmentObject private var library: LockerLibrary
    let open: (LockerRoute) -> Void
    let selectIssued: () -> Void
    let unavailable: () -> Void

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                Button { open(.profile) } label: {
                    HStack(spacing: 12) {
                        LockerAvatar(photo: library.portrait, name: library.profile.displayName, size: 55,
                                     stroke: 0, cornerRadius: 7)
                        Text(library.profile.displayName).font(LockerStyle.font(16, .bold))
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Image(systemName: "chevron.right").foregroundStyle(.secondary)
                    }.padding(10)
                }
                .buttonStyle(.plain)
                .lockerGroup()
                .accessibilityLabel("My Profile, \(library.profile.displayName)")

                VStack(spacing: 0) {
                    LockerMenuRow("Drive", "externaldrive", action: selectIssued)
                    Divider()
                    LockerMenuRow("My Account", "person", action: { open(.profile) })
                    Divider()
                    LockerMenuRow("Nominee", "person.badge.plus", action: unavailable)
                    Divider()
                    LockerMenuRow("Settings", "gearshape.2", action: { open(.settings) })
                }.padding(.horizontal, 16).lockerGroup()
                VStack(spacing: 0) {
                    LockerMenuRow("Scan QR", "qrcode.viewfinder", action: unavailable)
                    Divider()
                    LockerMenuRow("My Activity", "waveform.path.ecg", action: unavailable)
                }.padding(.horizontal, 16).lockerGroup()
                VStack(spacing: 0) {
                    LockerMenuRow("Need Help", "info.circle", action: unavailable)
                    Divider()
                    LockerMenuRow("About", "info.circle", action: { open(.about) })
                }.padding(.horizontal, 16).lockerGroup()
                VStack(spacing: 0) {
                    LockerMenuRow("Switch Account", "arrow.triangle.swap", action: unavailable)
                    Divider()
                    LockerMenuRow("Logout", "rectangle.portrait.and.arrow.right", tint: .red, action: unavailable)
                }.padding(.horizontal, 16).lockerGroup()
                Text("APP VERSION : \(appVersion)").font(LockerStyle.font(12))
            }
            .padding(16)
        }
        .scrollIndicators(.hidden)
        .background(LockerStyle.surface)
    }
}

private var appVersion: String {
    Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.3.1"
}

struct LockerMenuRow: View {
    let title: String
    let symbol: String
    let tint: Color
    let action: () -> Void

    init(_ title: String, _ symbol: String, tint: Color = LockerStyle.purple, action: @escaping () -> Void) {
        self.title = title
        self.symbol = symbol
        self.tint = tint
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 15) {
                Image(systemName: symbol).font(.system(size: 18)).foregroundStyle(tint).frame(width: 24)
                Text(title).font(LockerStyle.font(16)).foregroundStyle(tint == .red ? .red : LockerStyle.ink)
                Spacer(minLength: 0)
            }
            .frame(minHeight: 55)
            .contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

struct LockerSettings: View {
    @EnvironmentObject private var library: LockerLibrary
    let open: (LockerRoute) -> Void
    @State private var pickedPhoto: PhotosPickerItem?
    @State private var portraitDraft: PortraitDraft?
    @State private var removePhoto = false
    @State private var loading = false

    var body: some View {
        let photoTitle = library.portrait == nil ? "Choose profile photo" : "Change profile photo"
        VStack(spacing: 0) {
            LockerHeader("Settings")
            ScrollView {
                VStack(spacing: 16) {
                    LockerAvatar(photo: library.portrait, name: library.profile.displayName, size: 92)
                    VStack(spacing: 0) {
                        PhotosPicker(selection: $pickedPhoto, matching: .images) {
                            HStack(spacing: 15) {
                                Image(systemName: "photo").foregroundStyle(LockerStyle.purple).frame(width: 24)
                                Text(photoTitle)
                                    .font(LockerStyle.font(16))
                                Spacer(minLength: 0)
                                if loading { ProgressView() }
                            }.frame(minHeight: 53).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(loading)
                        Divider()
                        LockerMenuRow("Edit profile", "square.and.pencil", action: { open(.editProfile) })
                        if library.portrait != nil {
                            Divider()
                            LockerMenuRow("Remove photo", "trash", tint: .red, action: { removePhoto = true })
                                .disabled(loading)
                        }
                    }.padding(.horizontal, 16).lockerGroup()
                    BackupControls()
                    LockerMenuRow("About", "info.circle", action: { open(.about) })
                        .padding(.horizontal, 16).lockerGroup()
                }.padding(16)
            }
        }
        .background(LockerStyle.surface)
        .onChange(of: pickedPhoto) { item in
            guard let item, !loading else { return }
            loading = true
            Task {
                do {
                    guard let data = try await item.loadTransferable(type: Data.self),
                          data.count <= LockerStorage.maximumBytes else { throw LockerError.portrait }
                    let preview = await Task.detached(priority: .userInitiated) {
                        LockerStorage.jpeg(data, maxDimension: 1600)
                    }.value
                    guard let preview, let image = UIImage(data: preview) else { throw LockerError.portrait }
                    portraitDraft = PortraitDraft(image: image)
                } catch { library.error = error.localizedDescription }
                pickedPhoto = nil
                loading = false
            }
        }
        .sheet(item: $portraitDraft) { draft in
            PortraitCrop(image: draft.image) { data in
                Task { await library.savePortrait(data) }
            }
        }
        .alert("Remove profile photo?", isPresented: $removePhoto) {
            Button("Cancel", role: .cancel) {}
            Button("Remove", role: .destructive) { Task { await library.savePortrait(nil) } }
        }
    }
}

private struct PortraitDraft: Identifiable {
    let id = UUID()
    let image: UIImage
}

private struct PortraitCrop: View {
    @Environment(\.dismiss) private var dismiss
    let image: UIImage
    let save: (Data) -> Void
    @State private var x: CGFloat = 0
    @State private var y: CGFloat = 0
    @State private var zoom: CGFloat = 1
    @GestureState private var drag: CGSize = .zero

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 22) {
                    GeometryReader { geometry in
                        let size = geometry.size.width
                        let crop = imageRect(size, drag: drag)
                        Image(uiImage: image)
                            .resizable()
                            .frame(width: crop.width, height: crop.height)
                            .position(x: crop.midX, y: crop.midY)
                            .frame(width: size, height: size)
                            .clipShape(Circle())
                            .overlay(Circle().strokeBorder(LockerStyle.purple.opacity(0.35), lineWidth: 2))
                            .contentShape(Circle())
                            .gesture(
                                DragGesture()
                                    .updating($drag) { value, state, _ in state = value.translation }
                                    .onEnded { value in
                                        let final = imageRect(size, drag: value.translation)
                                        x = final.midX / size - 0.5
                                        y = final.midY / size - 0.5
                                    }
                            )
                            .accessibilityHidden(true)
                    }
                    .aspectRatio(1, contentMode: .fit)
                    .frame(maxWidth: 280)
                    LabeledContent("Zoom") { Slider(value: $zoom, in: 1...3).accessibilityLabel("Zoom") }
                    Button("Center photo") {
                        x = 0
                        y = 0
                        zoom = 1
                    }
                }
                .padding(24)
            }
            .navigationTitle("Crop profile photo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Use Photo") {
                        let size: CGFloat = 800
                        let format = UIGraphicsImageRendererFormat()
                        format.scale = 1
                        format.opaque = true
                        let renderer = UIGraphicsImageRenderer(size: CGSize(width: size, height: size), format: format)
                        let rect = imageRect(size)
                        let data = renderer.jpegData(withCompressionQuality: 0.9) { context in
                            UIColor.white.setFill()
                            context.fill(CGRect(x: 0, y: 0, width: size, height: size))
                            image.draw(in: rect)
                        }
                        save(data)
                        dismiss()
                    }
                }
            }
        }
        .preferredColorScheme(.light)
    }

    private func imageRect(_ side: CGFloat, drag: CGSize = .zero) -> CGRect {
        let scale = side / min(image.size.width, image.size.height) * zoom
        let w = image.size.width * scale
        let h = image.size.height * scale
        let dx = min(max(x * side + drag.width, (side - w) / 2), (w - side) / 2)
        let dy = min(max(y * side + drag.height, (side - h) / 2), (h - side) / 2)
        return CGRect(x: (side - w) / 2 + dx, y: (side - h) / 2 + dy, width: w, height: h)
    }
}


struct LockerEditProfile: View {
    @EnvironmentObject private var library: LockerLibrary
    @Environment(\.dismiss) private var dismiss
    @State var profile: LockerProfile
    @State private var saving = false

    var body: some View {
        VStack(spacing: 0) {
            LockerHeader("Edit profile") {
                Button("Save") {
                    guard !saving else { return }
                    saving = true
                    Task {
                        do {
                            try await library.saveProfile(profile)
                            dismiss()
                        } catch { library.error = error.localizedDescription }
                        saving = false
                    }
                }.font(.body.weight(.semibold)).padding(.trailing, 9).disabled(saving)
            }
            Form {
                TextField("Name", text: $profile.name)
                TextField("Date of birth", text: $profile.dob).keyboardType(.numbersAndPunctuation)
                TextField("Gender", text: $profile.gender)
                TextField("Mobile", text: $profile.mobile).keyboardType(.phonePad)
                TextField("Email", text: $profile.email)
                    .keyboardType(.emailAddress).autocorrectionDisabled().textInputAutocapitalization(.never)
            }
            .lockerKeyboard()
            .disabled(saving)
        }
    }
}

struct LockerContactFile: FileDocument {
    static var readableContentTypes: [UTType] { [.vCard] }
    var data: Data
    init(profile: LockerProfile) { data = Data(profile.vCard.utf8) }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

struct LockerProfileScreen: View {
    @EnvironmentObject private var library: LockerLibrary
    let open: (LockerRoute) -> Void
    let unavailable: () -> Void
    @State private var export = false
    @State private var visible = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(spacing: 0) {
            LockerHeader("My Profile · Beta", color: LockerStyle.purple, tint: .white) {
                HStack(spacing: 0) {
                    Button { Task { await library.refreshProfile() } } label: {
                        Image(systemName: "arrow.clockwise").frame(width: 39, height: 44)
                    }.accessibilityLabel("Refresh profile")
                    Button(action: exportContact) {
                        Image(systemName: "square.and.arrow.up").frame(width: 39, height: 44)
                    }.accessibilityLabel("Export contact")
                }
            }
            ScrollView {
                VStack(spacing: 13) {
                    LockerAvatar(photo: library.portrait, name: library.profile.displayName, size: 160, stroke: 9)
                        .scaleEffect(visible || reduceMotion ? 1 : 0.88)
                        .onAppear {
                            withAnimation(reduceMotion ? nil : .easeOut(duration: 0.26)) { visible = true }
                        }
                        .padding(.top, 34)
                        .frame(maxWidth: .infinity)
                        .background(alignment: .top) { LockerCurve().fill(LockerStyle.purple).frame(height: 153) }
                    Text(library.profile.displayName).font(LockerStyle.font(24, .bold, relativeTo: .title2))
                        .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 18)
                    Label("Verified", systemImage: "checkmark")
                        .font(.subheadline)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 4)
                        .background(LockerStyle.ring, in: Capsule())
                    Button(action: exportContact) {
                        LockerAction(title: "Generate vCard", icon: "qrcode", tint: LockerStyle.ink, fill: LockerStyle.ice)
                    }.buttonStyle(.plain)
                    details.padding(.horizontal, 16).padding(.top, 13)
                    VStack(alignment: .leading, spacing: 14) {
                        LockerHeading(title: "Quick Links").padding(.horizontal, 16)
                        ScrollView(.horizontal) {
                            HStack(spacing: 9) {
                                quickLink("My Account", "person", action: { open(.settings) })
                                quickLink("Nominee", "person.badge.plus", action: unavailable)
                                quickLink("My Activity", "waveform.path.ecg", action: unavailable)
                            }.padding(.horizontal, 16)
                        }.scrollIndicators(.hidden)
                    }.frame(maxWidth: .infinity, alignment: .leading)
                }.padding(.bottom, 18)
            }.background(LockerStyle.surface)
        }
        .background(LockerStyle.purple.ignoresSafeArea(edges: .top))
        .fileExporter(isPresented: $export, document: LockerContactFile(profile: library.profile),
                      contentType: .vCard, defaultFilename: "contact") { result in
            if case .failure(let error) = result { library.error = error.localizedDescription }
        }
    }

    private var details: some View {
        let items = [("DOB", library.profile.dob), ("Gender", library.profile.gender),
                     ("Mobile", library.profile.mobile), ("Email", library.profile.email)]
        return VStack(spacing: 0) {
            ForEach(items.indices, id: \.self) { index in
                if index > 0 { Divider() }
                HStack(alignment: .firstTextBaseline) {
                    Text(items[index].0).font(LockerStyle.font(15, .bold)).frame(width: 82, alignment: .leading)
                    Text(items[index].1.isEmpty ? "—" : items[index].1)
                        .font(.body).fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }.padding(.vertical, 15).padding(.horizontal, 6)
            }
        }.padding(.horizontal, 16)
            .background(.white, in: RoundedRectangle(cornerRadius: 10))
    }

    private func quickLink(_ title: String, _ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: icon)
                .font(LockerStyle.font(13, .semibold))
                .padding(.horizontal, 15).frame(minHeight: 44)
                .overlay(Capsule().strokeBorder(.black.opacity(0.24)))
        }.buttonStyle(.plain)
    }

    private func exportContact() {
        guard !library.profile.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            library.error = "Add your name in Settings first."
            return
        }
        export = true
    }
}

struct LockerAbout: View {
    var body: some View {
        VStack(spacing: 0) {
            LockerHeader("About")
            ScrollView {
                VStack(spacing: 12) {
                    LockerArt(name: "brand_mark_white", tint: LockerStyle.accent).frame(width: 56, height: 56)
                    LockerHeading(title: "DigiLocker Beta")
                    Text("iPhone demonstration build · v\(appVersion)").foregroundStyle(.secondary)
                    Text("Your profile and imported files are stored on this device. The profile badge demonstrates the interface. The beta does not verify identity or issue documents.")
                }
                .multilineTextAlignment(.center).padding(24).frame(maxWidth: .infinity)
            }
        }.background(LockerStyle.surface)
    }
}
