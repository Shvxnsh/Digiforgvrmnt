import PhotosUI
import SwiftUI
import UIKit

struct LockerPersonalDetailsFields: View {
    let type: DocumentType
    @Binding var details: LockerPersonalDetails
    @State private var pickedPhoto: PhotosPickerItem?
    @State private var photoError = false

    var body: some View {
        Section {
            TextField("Name on document", text: $details.holder).textContentType(.name)
            TextField("Date of birth", text: $details.birthDate).keyboardType(.numbersAndPunctuation)
            if type != .pan {
                TextField("Address", text: $details.address, axis: .vertical)
                    .textContentType(.fullStreetAddress).lineLimit(2...5)
            }
            if type != .aadhaar {
                TextField(LockerPersonalDetails.extraLabel(for: type), text: $details.extra)
                    .keyboardType(type == .licence ? .numbersAndPunctuation : .default)
            }
            if let portrait = details.portrait.flatMap(UIImage.init(data:)) {
                Image(uiImage: portrait).resizable().scaledToFit().frame(maxHeight: 100)
                    .accessibilityLabel("Personal reference photo")
                Button("Remove reference photo", role: .destructive) { details.portrait = nil }
            }
            PhotosPicker(selection: $pickedPhoto, matching: .images) {
                Label("Choose reference photo", systemImage: "photo")
            }
        } header: {
            Text("Personal details · \(type.rawValue)")
        } footer: {
            Text("Optional notes for your reference. They stay separate from the original file and its QR.")
        }
        .task(id: pickedPhoto) {
            guard let pickedPhoto else { return }
            do {
                guard let data = try await pickedPhoto.loadTransferable(type: Data.self),
                      data.count <= LockerStorage.maximumBytes else {
                    throw LockerError.portrait
                }
                let image = await Task.detached(priority: .userInitiated) {
                    LockerStorage.jpeg(data, maxDimension: 256)
                }.value
                guard !Task.isCancelled else { return }
                guard let image, image.count <= 128 * 1024 else { throw LockerError.portrait }
                details.portrait = image
            } catch {
                guard !Task.isCancelled else { return }
                photoError = true
            }
            self.pickedPhoto = nil
        }
        .alert("Couldn’t load photo", isPresented: $photoError) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Choose another reference photo.")
        }
    }
}

struct LockerSavedDetails: View {
    @Environment(\.dismiss) private var dismiss
    let document: LockerDocument

    var body: some View {
        NavigationStack {
            List {
                Section("Document") {
                    LabeledContent("Name", value: document.name)
                    LabeledContent("Source", value: "Imported file")
                    if let number = document.displayNumber {
                        LabeledContent(document.type.numberLabel ?? "Number", value: number)
                    }
                }
                if let notes = document.personalDetails {
                    Section("Personal details") {
                        if !notes.holder.isEmpty { LabeledContent("Name", value: notes.holder) }
                        if !notes.birthDate.isEmpty { LabeledContent("Date of birth", value: notes.birthDate) }
                        if !notes.address.isEmpty { LabeledContent("Address", value: notes.address) }
                        if !notes.extra.isEmpty {
                            LabeledContent(LockerPersonalDetails.extraLabel(for: document.type), value: notes.extra)
                        }
                        if let portrait = notes.portrait.flatMap(UIImage.init(data:)) {
                            Image(uiImage: portrait).resizable().scaledToFit().frame(maxHeight: 100)
                                .accessibilityLabel("Personal reference photo")
                        }
                    }
                }
            }
            .navigationTitle("Document details")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}

