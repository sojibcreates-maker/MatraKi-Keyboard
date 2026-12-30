import SwiftUI
import MatraKiCore

/// A Toggle bound straight to a Settings property.
struct SToggle: View {
    let title: String; var sub: String? = nil
    let get: () -> Bool; let set: (Bool) -> Void
    @State private var v = false
    var body: some View {
        Toggle(isOn: Binding(get: { v }, set: { v = $0; set($0) })) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(AppStyle.bn(16))
                if let s = sub { Text(s).font(AppStyle.bn(12)).foregroundColor(.secondary) }
            }
        }.onAppear { v = get() }
    }
}

struct SettingsView: View {
    @EnvironmentObject var model: AppModel
    let st = Store.settings
    @State private var modes = Store.settings.modes
    @State private var mode = Store.settings.mode
    @State private var height = Double(Store.settings.heightPct)
    @State private var radius = Double(Store.settings.keyRadius)
    @State private var codeMin = Store.settings.clipCodeMin
    @State private var expire = Store.settings.clipExpireH
    @State private var look = Store.settings.appLook

    var body: some View {
        NavigationStack {
            Form {
                Section { 
                    ForEach(Mode.allCases, id: \.self) { m in
                        Toggle(isOn: Binding(get: { modes.contains(m.rawValue) }, set: { on in
                            var l = modes.filter { $0 != m.rawValue }; if on { l.append(m.rawValue) }
                            if l.isEmpty { return }
                            modes = Mode.allCases.map { $0.rawValue }.filter { l.contains($0) }; st.modes = modes
                        })) { VStack(alignment: .leading) { Text(m.title).font(AppStyle.bn(16)); Text(m.subtitle).font(AppStyle.bn(12)).foregroundColor(.secondary) } }
                    }
                    Picker(selection: $mode) { ForEach(Mode.allCases, id: \.self) { Text($0.title).font(AppStyle.bn(15)).tag($0) } } label: { Text("এখনকার লেআউট").font(AppStyle.bn(16)) }
                        .onChange(of: mode) { st.mode = $0 }
                } header: { Text("লেআউট (ভাষার বোতামে যেগুলো ঘুরবে)").font(AppStyle.bn(13)) }

                Section {
                    SToggle(title: "সাজেশন বার", get: { st.suggestions }, set: { st.suggestions = $0 })
                    SToggle(title: "ফনেটিক অভিধান", sub: "ami → আমি, khoma → ক্ষমা", get: { st.phoneticDict }, set: { st.phoneticDict = $0 })
                    SToggle(title: "পরের শব্দ বলে দিন", get: { st.nextWord }, set: { st.nextWord = $0 })
                    SToggle(title: "ফনেটিকে ইংরেজি শব্দও", get: { st.mixEnglish }, set: { st.mixEnglish = $0 })
                    SToggle(title: "বানান ঠিক করুন", sub: "পুরষ্কার → পুরস্কার", get: { st.spellFix }, set: { st.spellFix = $0 })
                    SToggle(title: "ইংরেজি অটো-কারেক্ট", get: { st.autoCorrect }, set: { st.autoCorrect = $0 })
                    SToggle(title: "বাক্যের শুরুতে বড় হাতের", get: { st.autoCap }, set: { st.autoCap = $0 })
                    SToggle(title: "দুবার স্পেসে দাঁড়ি", get: { st.doubleSpace }, set: { st.doubleSpace = $0 })
                    SToggle(title: "বাংলা সংখ্যা", sub: "১২৩", get: { st.banglaDigits }, set: { st.banglaDigits = $0 })
                    SToggle(title: "স্মার্ট চিপ", sub: "12*5= → 60, ইমেইল ডোমেইন, =100km, !salam, @today", get: { st.smartTools }, set: { st.smartTools = $0 })
                    SToggle(title: "শব্দের সাথে ইমোজি", get: { st.emojiSuggest }, set: { st.emojiSuggest = $0 })
                    SToggle(title: "আমার তথ্য চিপ", sub: "দুই অক্ষর লিখলেই পুরো নাম / ফোন / ইমেইল", get: { st.infoChips }, set: { st.infoChips = $0 })
                    SToggle(title: "প্রাইভেট মোড", sub: "কিছু শেখা বা সংরক্ষণ হবে না", get: { st.incognito }, set: { st.incognito = $0 })
                } header: { Text("লেখা").font(AppStyle.bn(13)) }

                Section {
                    SToggle(title: "সংখ্যার সারি", get: { st.numberRow }, set: { st.numberRow = $0 })
                    VStack(alignment: .leading) {
                        Text("উচ্চতা: " + Digits.bangla(String(Int(height))) + "%").font(AppStyle.bn(16))
                        Slider(value: $height, in: 80...130, step: 5, onEditingChanged: { _ in st.heightPct = Int(height) })
                    }
                    VStack(alignment: .leading) {
                        Text("কী-র কোণ: " + Digits.bangla(String(Int(radius)))).font(AppStyle.bn(16))
                        Slider(value: $radius, in: 0...22, step: 1, onEditingChanged: { _ in st.keyRadius = Int(radius) })
                    }
                    SToggle(title: "চাপলে বড় অক্ষর দেখান", get: { st.popup }, set: { st.popup = $0 })
                    SToggle(title: "কী-তে ছোট সংকেত", get: { st.showHints }, set: { st.showHints = $0 })
                    SToggle(title: "কী-র বর্ডার", get: { st.keyBorders }, set: { st.keyBorders = $0 })
                    SToggle(title: "স্পেসে আঙুল টেনে কার্সর", get: { st.spaceCursor }, set: { st.spaceCursor = $0 })
                    SToggle(title: "কম্পন (Full Access লাগে)", get: { st.vibrate }, set: { st.vibrate = $0 })
                    SToggle(title: "কী-র শব্দ (Full Access লাগে)", get: { st.sound }, set: { st.sound = $0 })
                } header: { Text("কীবোর্ড").font(AppStyle.bn(13)) }

                Section {
                    NavigationLink { ToolbarEditView() } label: { Text("টুলবার সাজান (সর্বোচ্চ ৬)").font(AppStyle.bn(16)) }
                } header: { Text("টুলবার").font(AppStyle.bn(13)) }

                Section {
                    SToggle(title: "ক্লিপবোর্ড ইতিহাস", sub: "Full Access লাগে; পাসওয়ার্ড, কার্ড নম্বর ও লুকানো লেখা কখনো জমা হয় না", get: { st.clipHistory }, set: { st.clipHistory = $0 })
                    SToggle(title: "সংবেদনশীল ক্লিপ লুকান", sub: "OTP কোড ঢেকে রাখে আর নিজে মুছে যায়", get: { st.clipHideSensitive }, set: { st.clipHideSensitive = $0 })
                    Stepper(value: $codeMin, in: 1...60) { Text("কোড মুছবে: " + Digits.bangla(String(codeMin)) + " মিনিট পরে").font(AppStyle.bn(15)) }.onChange(of: codeMin) { st.clipCodeMin = $0 }
                    Picker(selection: $expire) {
                        Text("কখনো না").tag(0); Text("১ ঘণ্টা").tag(1); Text("১ দিন").tag(24); Text("৭ দিন").tag(168)
                    } label: { Text("পিন ছাড়া লেখা মুছবে").font(AppStyle.bn(15)) }.onChange(of: expire) { st.clipExpireH = $0 }
                    SToggle(title: "কপি করা OTP চিপ (২ মিনিট)", get: { st.otpCards }, set: { st.otpCards = $0 })
                    Button(role: .destructive) { ClipStore.save([]) } label: { Text("ক্লিপবোর্ড ইতিহাস মুছুন").font(AppStyle.bn(16)) }
                } header: { Text("ক্লিপবোর্ড").font(AppStyle.bn(13)) }

                Section {
                    SToggle(title: "ভয়েস গাইড", sub: "ইন্ট্রোতে বাংলা কণ্ঠ; সাইলেন্টে চুপ", get: { st.voiceGuide }, set: { st.voiceGuide = $0 })
                    Picker(selection: $look) { Text("হালকা").tag("light"); Text("গাঢ়").tag("dark"); Text("ফোনের মতো").tag("auto") } label: { Text("অ্যাপের চেহারা").font(AppStyle.bn(16)) }
                        .onChange(of: look) { st.appLook = $0; model.look = $0 }
                    Button { model.showIntro = true } label: { Text("ইন্ট্রো আবার দেখুন").font(AppStyle.bn(16)) }
                    Button(role: .destructive) { let (b, e, m) = Store.dicts(learnDir: Store.dir()); b?.clearUser(); e?.clearUser(); m.clear() } label: { Text("শেখা শব্দ মুছুন").font(AppStyle.bn(16)) }
                } header: { Text("অন্যান্য").font(AppStyle.bn(13)) }
            }
            .navigationTitle("সেটিংস")
        }
    }
}

struct ToolbarEditView: View {
    @State private var chosen = Store.settings.toolbar
    var body: some View {
        List {
            Section { 
                ForEach(chosen, id: \.self) { id in Label { Text(ToolbarTools.tool(id)?.bn ?? id).font(AppStyle.bn(16)) } icon: { Image(systemName: ToolbarTools.tool(id)?.icon ?? "questionmark") } }
                    .onMove { chosen.move(fromOffsets: $0, toOffset: $1); Store.settings.toolbar = chosen }
                    .onDelete { chosen.remove(atOffsets: $0); Store.settings.toolbar = chosen }
            } header: { Text("টুলবারে (টেনে সাজান)").font(AppStyle.bn(13)) }
            Section {
                ForEach(ToolbarTools.all.filter { !chosen.contains($0.id) }, id: \.id) { t in
                    Button { chosen = ToolbarTools.toggle(chosen, t.id); Store.settings.toolbar = chosen } label: {
                        Label { Text(t.bn).font(AppStyle.bn(16)) } icon: { Image(systemName: t.icon) }
                    }.disabled(chosen.count >= ToolbarTools.MAX)
                }
            } header: { Text("যোগ করুন").font(AppStyle.bn(13)) }
        }
        .environment(\.editMode, .constant(.active))
        .navigationTitle("টুলবার")
    }
}
