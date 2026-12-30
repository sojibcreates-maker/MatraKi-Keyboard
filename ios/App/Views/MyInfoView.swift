import SwiftUI
import MatraKiCore

/// «আমার তথ্য»: names, phones, e-mails, addresses with the user's own labels; sealed with AES-256-GCM (key in the
/// Keychain), never in a backup unless the user ticks it, never offered in password / private fields.
struct MyInfoView: View {
    @State private var entries = InfoStore.load()
    @State private var editing: InfoEntry? = nil
    @State private var adding = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("দুই অক্ষর লিখলেই কীবোর্ড পুরো তথ্যের চিপ দেখায়; এক ট্যাপে বসে যায়। ইমেইলের ঘরে আগে ইমেইল, ফোনের ঘরে আগে নম্বর। পাসওয়ার্ড বা প্রাইভেট ঘরে কখনো না।")
                        .font(AppStyle.bn(14)).foregroundColor(.secondary)
                }
                ForEach(InfoType.allCases, id: \.self) { t in
                    let l = entries.filter { $0.type == t }
                    if !l.isEmpty {
                        Section { ForEach(l) { e in
                            Button { editing = e } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(e.value).font(AppStyle.bn(16)).foregroundColor(.primary)
                                    if !e.label.isEmpty { Text(e.label).font(AppStyle.bn(12)).foregroundColor(.secondary) }
                                }
                            }
                        }.onDelete { idx in let ids = idx.map { l[$0].id }; entries.removeAll { ids.contains($0.id) }; InfoStore.save(entries) }
                        } header: { Text(t.bn).font(AppStyle.bn(13)) }
                    }
                }
            }
            .navigationTitle("আমার তথ্য")
            .toolbar { Button { adding = true } label: { Image(systemName: "plus") }.disabled(entries.count >= InfoCodec.MAX).accessibilityLabel("যোগ করুন") }
            .sheet(isPresented: $adding) { InfoEditor(entry: InfoEntry(id: InfoCodec.newId(Date(), entries.count), type: .name, label: "নিজের", value: "")) { e in entries.append(e); InfoStore.save(entries) } }
            .sheet(item: $editing) { e in InfoEditor(entry: e) { n in if let i = entries.firstIndex(where: { $0.id == n.id }) { entries[i] = n; InfoStore.save(entries) } } }
        }
    }
}

struct InfoEditor: View {
    @State var entry: InfoEntry
    var save: (InfoEntry) -> Void
    @Environment(\.dismiss) var dismiss
    var body: some View {
        NavigationStack {
            Form {
                Picker(selection: $entry.type) { ForEach(InfoType.allCases, id: \.self) { Text($0.bn).tag($0) } } label: { Text("ধরন").font(AppStyle.bn(16)) }.pickerStyle(.segmented)
                TextField("লেবেল (বাড়ি, অফিস…)", text: $entry.label).font(AppStyle.bn(16))
                HStack { ForEach(InfoCodec.labelChips, id: \.0) { c in Button(c.0) { entry.label = c.0 }.buttonStyle(.bordered).font(AppStyle.bn(13)) } }
                TextField(placeholder, text: $entry.value, axis: .vertical).font(AppStyle.bn(17))
                    .keyboardType(entry.type == .phone ? .phonePad : (entry.type == .email ? .emailAddress : .default))
                    .textInputAutocapitalization(entry.type == .email ? .never : .words)
            }
            .navigationTitle(entry.type.bn)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("বাতিল") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("রাখুন") { entry.value = entry.value.trimmingCharacters(in: .whitespacesAndNewlines); if !entry.value.isEmpty { save(entry) }; dismiss() } }
            }
        }
    }
    var placeholder: String { switch entry.type { case .name: return "নাম"; case .phone: return "+880 1700-000000"; case .email: return "sojib@example.com"; case .addr: return "ঠিকানা" } }
}
