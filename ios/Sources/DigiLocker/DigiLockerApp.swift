import SwiftUI

@main
@MainActor
struct DigiLockerApp: App {
    @StateObject private var library = LockerLibrary()
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var launching = true

    init() { LockerStyle.activateFonts() }

    var body: some Scene {
        WindowGroup {
            LockerRoot()
                .environmentObject(library)
                .overlay {
                    if launching {
                        LockerStyle.purple.ignoresSafeArea()
                            .overlay {
                                LockerArt(name: "brand_mark_white")
                                    .frame(width: 70, height: 70)
                            }
                            .transition(.opacity)
                            .accessibilityHidden(true)
                    }
                }
                .task {
                    await library.load()
                    withAnimation(reduceMotion ? nil : .easeOut(duration: 0.18)) { launching = false }
                }
        }
    }
}

enum LockerTab: String, CaseIterable {
    case home = "Home", search = "Search", issued = "Issued", menu = "Menu"
    var symbol: String {
        switch self {
        case .home: return "doc.fill"
        case .search: return "magnifyingglass"
        case .issued: return "rosette"
        case .menu: return "person"
        }
    }
}

enum LockerRoute: Hashable {
    case profile, settings, editProfile, about
    case document(UUID), addDocument, replace(UUID), editDocument(UUID)
}

struct LockerRoot: View {
    @EnvironmentObject private var library: LockerLibrary
    @State private var tab = LockerTab.home
    @State private var path: [LockerRoute] = []
    @State private var searchQuery = ""
    @State private var issuedQuery = ""
    @State private var unavailable = false

    private var lightStatusBar: Bool {
        if let route = path.last { return route == .profile }
        return tab != .menu
    }

    var body: some View {
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                Group {
                    switch tab {
                    case .home:
                        LockerHome(selectIssued: { tab = .issued }, selectSearch: { tab = .search },
                                   open: push, unavailable: showUnavailable)
                    case .search:
                        LockerSearch(query: $searchQuery, open: push)
                    case .issued:
                        LockerIssued(query: $issuedQuery, open: push)
                    case .menu:
                        LockerMenu(open: push, selectIssued: { tab = .issued }, unavailable: showUnavailable)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                tabBar
            }
            .background((tab == .home || tab == .search || tab == .issued ? LockerStyle.purple : LockerStyle.surface)
                .ignoresSafeArea(edges: .top))
            .background(LockerStyle.surface)
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: LockerRoute.self) { route in
                destination(route).toolbar(.hidden, for: .navigationBar)
            }
        }
        .tint(LockerStyle.purple)
        .environment(\.colorScheme, .light)
        .preferredColorScheme(lightStatusBar ? .dark : .light)
        .alert("Service unavailable", isPresented: $unavailable) {
            Button("OK", role: .cancel) {}
        }
        #if targetEnvironment(simulator)
        .task { await openSmokeScreen() }
        #endif
        .alert("DigiLocker", isPresented: Binding(
            get: { library.error != nil }, set: { if !$0 { library.error = nil } }
        )) {
            Button("Close", role: .cancel) { library.error = nil }
        } message: { Text(library.error ?? "") }
    }

    #if targetEnvironment(simulator)
    private func openSmokeScreen() async {
        switch ProcessInfo.processInfo.environment["LOCKER_SMOKE_SCREEN"] {
        case "search": tab = .search
        case "issued": tab = .issued
        case "menu": tab = .menu
        case "profile": push(.profile)
        case "about": push(.about)
        case "unavailable": showUnavailable()
        case "viewer", "portrait", "edit", "qr":
            tab = .issued
            for _ in 0..<60 {
                if let document = library.documents.first {
                    push(ProcessInfo.processInfo.environment["LOCKER_SMOKE_SCREEN"] == "edit"
                         ? .editDocument(document.id) : .document(document.id))
                    break
                }
                try? await Task.sleep(nanoseconds: 50_000_000)
            }
        default: break
        }
    }
    #endif

    private var tabBar: some View {
        HStack(spacing: 0) {
            ForEach(LockerTab.allCases, id: \.self) { item in
                Button { tab = item } label: {
                    VStack(spacing: 4) {
                        if item == .home {
                            LockerArt(name: "brand_mark_white", tint: tab == item ? LockerStyle.accent : .black)
                                .frame(width: 27, height: 26)
                        } else {
                            Image(systemName: item.symbol)
                                .font(.system(size: 23, weight: .medium)).frame(height: 24)
                        }
                        Text(item.rawValue).font(LockerStyle.font(11, .semibold))
                    }
                    .foregroundStyle(tab == item ? LockerStyle.accent : Color.black)
                    .frame(maxWidth: .infinity, minHeight: 56)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(tab == item ? .isSelected : [])
            }
            Button(action: showUnavailable) {
                Text("UMANG").font(LockerStyle.font(13, .bold)).foregroundStyle(.white)
                    .frame(width: 70, height: 47)
                    .background(alignment: .leading) {
                        RoundedRectangle(cornerRadius: 12).fill(LockerStyle.orange)
                            .padding(.trailing, -12)
                    }
                    .clipped()
            }
            .buttonStyle(.plain)
        }
        .background(.white)
        .overlay(alignment: .top) { Divider() }
        .background(Color.white.ignoresSafeArea(edges: .bottom))
    }

    private func push(_ route: LockerRoute) { path.append(route) }
    private func showUnavailable() { unavailable = true }

    @ViewBuilder
    private func destination(_ route: LockerRoute) -> some View {
        switch route {
        case .profile:
            LockerProfileScreen(open: push, unavailable: showUnavailable)
        case .settings:
            LockerSettings(open: push)
        case .editProfile:
            LockerEditProfile(profile: library.profile)
        case .about:
            LockerAbout()
        case .addDocument:
            LockerImport(replacing: nil)
        case .document(let id), .replace(let id), .editDocument(let id):
            if let document = library.documents.first(where: { $0.id == id }) {
                if case .replace = route {
                    LockerImport(replacing: document)
                } else if case .editDocument = route {
                    LockerImport(replacing: document, editsDetails: true)
                } else {
                    LockerViewer(document: document)
                }
            } else {
                VStack {
                    LockerHeader("Document")
                    Spacer()
                    Text("This document is no longer available.")
                    Spacer()
                }
            }
        }
    }
}
