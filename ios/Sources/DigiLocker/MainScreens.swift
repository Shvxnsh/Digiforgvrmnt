import SwiftUI

struct LockerHome: View {
    @EnvironmentObject private var library: LockerLibrary
    let selectIssued: () -> Void
    let selectSearch: () -> Void
    let open: (LockerRoute) -> Void
    let unavailable: () -> Void
    @State private var banner = 0

    private let utilities: [(String, String, String?)] = [
        ("Authenticator", "lock.shield", nil), ("Drive", "folder.fill", nil),
        ("Verifiable Credential", "person.text.rectangle", "ref_credential"),
        ("Govt. Employee", "building.columns", "india_emblem_dark"),
        ("Nominee", "person.2", "ref_nominee"), ("My Consent", "checkmark.shield", nil),
        ("My Activity", "waveform.path.ecg", "ref_activity"), ("Scan QR", "qrcode.viewfinder", nil),
        ("UMANG", "hand.tap", nil), ("ABHA", "cross.circle", "ref_abha")
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                hero
                banners.padding(.horizontal, 15)
                LockerHeading(title: "DigiLocker Utility").padding(.horizontal, 15)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: 3), spacing: 12) {
                    ForEach(utilities.indices, id: \.self) { index in utility(index) }
                }
                .padding(.horizontal, 15)
                LockerHeading(title: "Document you might need").padding(.horizontal, 15)
                suggestions.padding(.horizontal, 12)
            }
            .padding(.bottom, 18)
        }
        .background(LockerStyle.surface)
        .scrollIndicators(.hidden)
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 16) {
            LockerWordmark().padding(.horizontal, 20).frame(height: 48, alignment: .leading)
            HStack(alignment: .center) {
                Text("Welcome, \(library.profile.displayName)")
                    .font(LockerStyle.font(24, .bold, relativeTo: .title2))
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                Spacer(minLength: 12)
                Button { open(.profile) } label: {
                    LockerAvatar(photo: library.portrait, name: library.profile.displayName, size: 51)
                }
                .buttonStyle(.plain).accessibilityLabel("My Profile")
            }
            .padding(.horizontal, 20)
            Text("Access your identity cards and documents in one place.")
                .font(LockerStyle.font(14)).padding(.horizontal, 20)
            HStack {
                LockerHeading(title: "Issued Document")
                Spacer()
                Button(action: selectIssued) {
                    LockerAction(title: "See All", tint: LockerStyle.purple, fill: Color(red: 0.85, green: 0.82, blue: 1))
                }.buttonStyle(.plain)
            }
            .padding(.horizontal, 16)
            ScrollView(.horizontal) {
                HStack(spacing: 18) {
                    if library.documents.isEmpty {
                        Button(action: selectIssued) {
                            VStack(spacing: 10) {
                                Image(systemName: "rosette").font(.largeTitle).foregroundStyle(LockerStyle.accent)
                                Text("No documents yet").font(LockerStyle.font(16, .semibold))
                            }
                            .foregroundStyle(LockerStyle.ink)
                            .frame(width: 261, height: 155)
                            .background(.white, in: RoundedRectangle(cornerRadius: 10))
                        }.buttonStyle(.plain)
                    }
                    ForEach(library.documents.sorted { $0.type.order < $1.type.order }) { document in
                        Button { open(.document(document.id)) } label: {
                            LockerDocumentCard(document: document)
                        }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 8)
            }
            .scrollIndicators(.hidden)
        }
        .foregroundStyle(.white)
        .background(alignment: .top) {
            LockerCurve().fill(LockerStyle.purple).padding(.bottom, 78)
        }
    }

    private var banners: some View {
        VStack(spacing: 1) {
            TabView(selection: $banner) {
                bannerCard("Your Credentials Wallet", description: "All your identity cards in one place",
                           action: "View All Credentials", symbol: "person.text.rectangle",
                           background: LockerStyle.lavender, accent: LockerStyle.accent, tap: selectIssued)
                    .tag(0)
                bannerCard("Access UMANG in DigiLocker", description: "Your one-stop destination for government services.",
                           action: "Access UMANG", symbol: "hand.tap",
                           background: .white, accent: LockerStyle.orange, tap: unavailable)
                    .tag(1)
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 136)
            HStack(spacing: 0) {
                ForEach(0..<2) { index in
                    Button { withAnimation { banner = index } } label: {
                        Circle().fill(banner == index ? LockerStyle.accent : LockerStyle.accent.opacity(0.2))
                            .frame(width: 6, height: 6).frame(width: 44, height: 34)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(index == 0 ? "Credentials Wallet banner" : "UMANG banner")
                }
            }
        }
    }

    private func bannerCard(_ title: String, description: String, action: String, symbol: String,
                            background: Color, accent: Color, tap: @escaping () -> Void) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                Text(title).font(LockerStyle.font(16, .bold)).foregroundStyle(LockerStyle.purple)
                Text(description).font(.subheadline).foregroundStyle(LockerStyle.ink)
                Button(action: tap) { LockerAction(title: action, fill: accent) }.buttonStyle(.plain)
            }
            Spacer(minLength: 0)
            Image(systemName: symbol).font(.system(size: 42)).foregroundStyle(accent).accessibilityHidden(true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(background, in: RoundedRectangle(cornerRadius: 11))
        .overlay(RoundedRectangle(cornerRadius: 11).strokeBorder(LockerStyle.accent.opacity(0.12)))
    }

    private func utility(_ index: Int) -> some View {
        let (name, icon, artwork) = utilities[index]
        return Button(action: name == "Drive" ? selectIssued : unavailable) {
            VStack(alignment: .leading, spacing: 9) {
                if let artwork {
                    LockerArt(name: artwork).frame(width: 31, height: 31)
                } else {
                    Image(systemName: icon).font(.system(size: 25)).foregroundStyle(index == 1 ? .orange : .blue)
                        .frame(width: 31, height: 31)
                }
                Spacer(minLength: 0)
                Text(name).font(LockerStyle.font(13)).foregroundStyle(LockerStyle.ink)
            }
            .frame(maxWidth: .infinity, minHeight: 70, alignment: .leading)
            .padding(10)
            .background(Color(red: 0.95, green: 0.95, blue: 0.95), in: RoundedRectangle(cornerRadius: 6))
            .shadow(color: .black.opacity(0.09), radius: 5, y: 3)
        }.buttonStyle(.plain)
    }

    private var suggestions: some View {
        HStack(alignment: .top) {
            ForEach(["Employees Provident Fund", "Ministry of Road Transport", "Food and Public Distribution"],
                    id: \.self) { title in
                Button(action: selectSearch) {
                    VStack(spacing: 10) {
                        Image(systemName: "doc.text").font(.system(size: 25)).foregroundStyle(LockerStyle.accent)
                            .frame(width: 58, height: 58)
                            .background(.white, in: Circle())
                            .shadow(color: .black.opacity(0.1), radius: 5, y: 3)
                        Text(title).font(LockerStyle.font(12)).multilineTextAlignment(.center)
                            .foregroundStyle(LockerStyle.ink)
                    }
                    .frame(maxWidth: .infinity)
                }.buttonStyle(.plain)
            }
        }
    }
}

private struct LockerDocumentCard: View {
    let document: LockerDocument
    var body: some View {
        VStack(alignment: .leading, spacing: 13) {
            HStack(spacing: 12) {
                IssuerArt(type: document.type).frame(width: 65, height: 51)
                VStack(alignment: .leading, spacing: 8) {
                    Text(document.name).font(LockerStyle.font(16, .bold)).lineLimit(2)
                    Text(document.subtitle).font(LockerStyle.font(13)).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
            }
            Spacer(minLength: 0)
            Text(document.type.issuer).font(LockerStyle.font(12)).multilineTextAlignment(.center)
                .foregroundStyle(.secondary).frame(maxWidth: .infinity)
        }
        .padding(16)
        .frame(width: 261, height: 155)
        .background(.white)
        .overlay(alignment: .bottomTrailing) {
            if document.type.art != nil {
                IssuerArt(type: document.type).frame(width: 88, height: 66)
                    .opacity(0.10).padding(8).allowsHitTesting(false)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .shadow(color: .black.opacity(0.12), radius: 4, y: 2)
        .foregroundStyle(LockerStyle.ink)
    }
}

struct LockerSearch: View {
    @Binding var query: String
    let open: (LockerRoute) -> Void
    private var isFiltering: Bool { !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                VStack(alignment: .leading, spacing: 18) {
                    LockerWordmark().frame(height: 43)
                    Text("Find your documents in DigiLocker").font(LockerStyle.font(26, .bold, relativeTo: .title))
                        .accessibilityAddTraits(.isHeader)
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 20)
                .padding(.bottom, 25)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background {
                    LockerCurve().fill(LockerStyle.purple)
                }
                Section {
                    if isFiltering {
                        LockerDocumentResults(query: query, open: open, showOptions: false)
                            .padding(.horizontal, 16).padding(.top, 12)
                    } else {
                        browse
                    }
                } header: {
                    LockerSearchBar(placeholder: "Search for documents", query: $query)
                        .padding(.horizontal, 18).padding(.vertical, 6)
                        .background(LockerStyle.surface)
                }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .scrollIndicators(.hidden)
        .background(LockerStyle.surface)
    }

    private var browse: some View {
        VStack(alignment: .leading, spacing: 18) {
            ScrollView(.horizontal) {
                HStack(spacing: 9) {
                    ForEach(["PAN Verification Record", "UAN Card", "Aadhaar Card", "Driving Licence"], id: \.self) { text in
                        Button { query = text } label: {
                            Label(text, systemImage: "arrow.up.right")
                                .font(LockerStyle.font(12)).foregroundStyle(.secondary)
                                .padding(.horizontal, 13).frame(height: 40)
                                .overlay(Capsule().strokeBorder(.black.opacity(0.15)))
                        }.buttonStyle(.plain)
                    }
                }.padding(.horizontal, 15)
            }.scrollIndicators(.hidden)
            LockerHeading(title: "Most Popular Documents").padding(.horizontal, 15)
            ScrollView(.horizontal) {
                HStack(spacing: 9) {
                    browseCard("PAN Verification Record", art: "issuer_income_tax", fill: LockerStyle.lavender)
                    browseCard("UAN Card", art: "ref_fund", fill: Color(red: 0.89, green: 0.93, blue: 0.98))
                    browseCard("Aadhaar Card", art: "issuer_aadhaar", fill: Color(red: 0.99, green: 0.92, blue: 0.88))
                }.padding(.horizontal, 15)
            }.scrollIndicators(.hidden)
            LockerHeading(title: "New Added Documents").padding(.horizontal, 15)
            ScrollView(.horizontal) {
                HStack(spacing: 9) {
                    browseCard("Degree / Diploma Marksheet", art: "ref_credential", fill: .white, compact: true)
                    browseCard("Vehicle Registration", art: "issuer_maharashtra_transport", fill: .white, compact: true)
                }.padding(.horizontal, 15)
            }.scrollIndicators(.hidden)
            LockerHeading(title: "States").padding(.horizontal, 15)
            ScrollView(.horizontal) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(["Andaman and Nicobar", "Arunachal Pradesh", "Assam", "Bihar"], id: \.self) { state in
                        Button { query = state } label: {
                            VStack(spacing: 8) {
                                Image(systemName: "mappin").foregroundStyle(LockerStyle.accent).font(.title2)
                                    .frame(width: 52, height: 52).background(.white, in: Circle())
                                    .shadow(color: .black.opacity(0.11), radius: 4, y: 2)
                                Text(state).font(LockerStyle.font(12)).multilineTextAlignment(.center)
                            }.frame(width: 78)
                        }.buttonStyle(.plain)
                    }
                }.padding(15)
            }.scrollIndicators(.hidden)
        }
        .padding(.top, 12)
    }

    private func browseCard(_ title: String, art: String, fill: Color, compact: Bool = false) -> some View {
        Button { query = title } label: {
            HStack(spacing: 10) {
                LockerArt(name: art).frame(width: compact ? 33 : 54, height: 42)
                Text(title).font(LockerStyle.font(13, compact ? .regular : .bold))
                    .foregroundStyle(compact ? LockerStyle.ink : LockerStyle.purple)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 12).frame(width: compact ? 214 : 168, height: compact ? 57 : 103)
            .background(fill, in: RoundedRectangle(cornerRadius: compact ? 26 : 9))
            .overlay(RoundedRectangle(cornerRadius: compact ? 26 : 9).strokeBorder(.black.opacity(0.09)))
        }.buttonStyle(.plain)
    }
}
