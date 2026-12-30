import SwiftUI
import Speech
import AVFoundation
import CoreImage.CIFilterBuiltins
import UniformTypeIdentifiers
import MatraKiCore

struct MoreView: View {
    @EnvironmentObject var model: AppModel
    var body: some View {
        NavigationStack {
            List {
                row("mic", "ভয়েস টাইপিং", "বলুন, লেখা কীবোর্ডে চলে যাবে") { model.sheet = "voice" }
                row("qrcode", "QR কোড", "লেখা বা লিংক থেকে QR") { model.sheet = "qr" }
                row("externaldrive", "ব্যাকআপ ও রিস্টোর", ".matraki ফাইল — Android-এর সাথেও চলে") { model.sheet = "backup" }
                NavigationLink { AboutView() } label: { label("info.circle", "iOS-এ কী আছে, কী নেই", "Android-এর সাথে তুলনা") }
            }
            .navigationTitle("আরও")
            .sheet(item: Binding(get: { model.sheet.map { SheetID(id: $0) } }, set: { model.sheet = $0?.id })) { s in
                switch s.id {
                case "voice": VoiceView()
                case "qr": QRView(text: model.qrText)
                default: BackupView()
                }
            }
        }
    }
    func row(_ icon: String, _ t: String, _ s: String, _ a: @escaping () -> Void) -> some View { Button(action: a) { label(icon, t, s) } }
    func label(_ icon: String, _ t: String, _ s: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 20)).frame(width: 32).foregroundColor(AppStyle.accent)
            VStack(alignment: .leading, spacing: 2) { Text(t).font(AppStyle.bn(16)).foregroundColor(.primary); Text(s).font(AppStyle.bn(12)).foregroundColor(.secondary) }
        }.padding(.vertical, 4)
    }
}
struct SheetID: Identifiable { let id: String }

// =================================================================== voice
/// A keyboard extension can never use the microphone on iOS, so the keyboard's 🎤 opens this screen: Apple's
/// speech recognizer (Bangla where the iPhone supports it, else English) or Whisper with the user's own Groq key.
/// The text is handed to the keyboard through the App Group and typed when the keyboard comes back.
final class VoiceModel: NSObject, ObservableObject {
    @Published var text = ""
    @Published var recording = false
    @Published var status = ""
    @Published var engine = Store.defaults.string(forKey: "ios_voice_engine") ?? "apple"
    @Published var lang = Store.defaults.string(forKey: "ios_voice_lang") ?? "bn-BD"
    private let audio = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var recorder: AVAudioRecorder?

    var appleBangla: Bool { SFSpeechRecognizer.supportedLocales().contains { $0.identifier.hasPrefix("bn") } }

    func toggle() { recording ? stop() : start() }

    func start() {
        Store.defaults.set(engine, forKey: "ios_voice_engine"); Store.defaults.set(lang, forKey: "ios_voice_lang")
        AVAudioSession.sharedInstance().requestRecordPermission { ok in
            DispatchQueue.main.async {
                if !ok { self.status = "মাইকের অনুমতি দিন: সেটিংস › মাত্রা-কী"; return }
                if self.engine == "groq" { self.startGroq() } else { self.startApple() }
            }
        }
    }

    func startApple() {
        SFSpeechRecognizer.requestAuthorization { st in
            DispatchQueue.main.async {
                guard st == .authorized else { self.status = "স্পিচ রিকগনিশনের অনুমতি দিন"; return }
                var loc = Locale(identifier: self.lang)
                if self.lang.hasPrefix("bn") && !self.appleBangla { loc = Locale(identifier: "en-US"); self.status = "এই iPhone-এ Apple-এর বাংলা ভয়েস নেই — ইংরেজিতে শুনছি। বাংলার জন্য Groq Whisper বেছে নিন।" }
                guard let rec = SFSpeechRecognizer(locale: loc), rec.isAvailable else { self.status = "ভয়েস এখন পাওয়া যাচ্ছে না"; return }
                do {
                    let s = AVAudioSession.sharedInstance()
                    try s.setCategory(.record, mode: .measurement, options: .duckOthers); try s.setActive(true, options: .notifyOthersOnDeactivation)
                    let req = SFSpeechAudioBufferRecognitionRequest(); req.shouldReportPartialResults = true
                    if #available(iOS 16, *) { req.addsPunctuation = true }
                    self.request = req
                    let node = self.audio.inputNode
                    node.installTap(onBus: 0, bufferSize: 1024, format: node.outputFormat(forBus: 0)) { b, _ in req.append(b) }
                    self.audio.prepare(); try self.audio.start()
                    let base = self.text
                    self.task = rec.recognitionTask(with: req) { r, e in
                        DispatchQueue.main.async {
                            if let r = r { self.text = (base.isEmpty ? "" : base + " ") + r.bestTranscription.formattedString }
                            if e != nil || (r?.isFinal ?? false) { self.stopAudio() }
                        }
                    }
                    self.recording = true; if self.status.isEmpty || !self.lang.hasPrefix("bn") || self.appleBangla { self.status = "শুনছি…" }
                } catch { self.status = "মাইক চালু হলো না" }
            }
        }
    }

    func startGroq() {
        guard let key = KeyVault.secret("groq_key"), key.hasPrefix("gsk_") else { status = "Groq API কী দিন (উপরে)"; return }
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("voice.m4a")
        do {
            try AVAudioSession.sharedInstance().setCategory(.record, mode: .default); try AVAudioSession.sharedInstance().setActive(true)
            recorder = try AVAudioRecorder(url: u, settings: [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 16000, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 32000])
            recorder?.record(forDuration: 120); recording = true; status = "বলুন… শেষ হলে আবার চাপুন"
        } catch { status = "রেকর্ড শুরু হলো না" }
    }

    func stop() {
        if engine == "groq", let r = recorder { r.stop(); recorder = nil; recording = false; upload(r.url) } else { request?.endAudio(); stopAudio() }
    }
    func stopAudio() {
        if audio.isRunning { audio.stop(); audio.inputNode.removeTap(onBus: 0) }
        task?.cancel(); task = nil; request = nil; recording = false
        if status == "শুনছি…" { status = "" }
    }

    func upload(_ file: URL) {
        guard let key = KeyVault.secret("groq_key"), let audioData = try? Data(contentsOf: file) else { return }
        status = "লেখায় বদলাচ্ছে…"
        var req = URLRequest(url: URL(string: "https://api.groq.com/openai/v1/audio/transcriptions")!)
        req.httpMethod = "POST"; req.setValue("Bearer " + key, forHTTPHeaderField: "Authorization")
        let b = "mk" + UUID().uuidString; req.setValue("multipart/form-data; boundary=" + b, forHTTPHeaderField: "Content-Type")
        var body = Data()
        func field(_ n: String, _ v: String) { body.append("--\(b)\r\nContent-Disposition: form-data; name=\"\(n)\"\r\n\r\n\(v)\r\n".data(using: .utf8)!) }
        field("model", "whisper-large-v3"); field("language", lang.hasPrefix("bn") ? "bn" : "en"); field("response_format", "json")
        body.append("--\(b)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.m4a\"\r\nContent-Type: audio/m4a\r\n\r\n".data(using: .utf8)!)
        body.append(audioData); body.append("\r\n--\(b)--\r\n".data(using: .utf8)!)
        req.httpBody = body
        URLSession.shared.dataTask(with: req) { d, _, e in
            let t = d.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }?["text"] as? String
            DispatchQueue.main.async {
                if let t = t { self.text = (self.text.isEmpty ? "" : self.text + " ") + t.trimmingCharacters(in: .whitespaces); self.status = "" }
                else { self.status = e == nil ? "Groq উত্তর দেয়নি (কী ঠিক আছে?)" : "নেট নেই" }
            }
        }.resume()
    }
}

struct VoiceView: View {
    @StateObject private var vm = VoiceModel()
    @State private var key = KeyVault.secret("groq_key") ?? ""
    @State private var sent = false
    @Environment(\.dismiss) var dismiss
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker(selection: $vm.engine) { Text("Apple (ফোনে)").tag("apple"); Text("Groq Whisper").tag("groq") } label: { Text("ইঞ্জিন").font(AppStyle.bn(15)) }.pickerStyle(.segmented)
                    Picker(selection: $vm.lang) { Text("বাংলা").tag("bn-BD"); Text("English").tag("en-US") } label: { Text("ভাষা").font(AppStyle.bn(15)) }.pickerStyle(.segmented)
                    if vm.engine == "groq" {
                        SecureField("Groq API কী (gsk_…)", text: $key).font(AppStyle.bn(15)).onChange(of: key) { KeyVault.setSecret("groq_key", $0.trimmingCharacters(in: .whitespaces)) }
                        Text("রেকর্ড করা কথা আপনার কী দিয়ে Groq-এ পাঠানো হয় (নেট লাগে)। কী থাকে এই iPhone-এর Keychain-এ।").font(AppStyle.bn(12)).foregroundColor(.secondary)
                    } else if !vm.appleBangla {
                        Text("এই iPhone-এ Apple-এর বাংলা ভয়েস নেই; বাংলা বলতে Groq Whisper বেছে নিন, অথবা iOS কীবোর্ডের 🎤 ডিক্টেশন ব্যবহার করুন।").font(AppStyle.bn(12)).foregroundColor(.secondary)
                    }
                }
                Section {
                    Button { vm.toggle() } label: {
                        HStack { Spacer(); Image(systemName: vm.recording ? "stop.circle.fill" : "mic.circle.fill").font(.system(size: 64)).foregroundColor(vm.recording ? .red : AppStyle.accent); Spacer() }
                    }.accessibilityLabel(vm.recording ? "থামুন" : "বলুন")
                    if !vm.status.isEmpty { Text(vm.status).font(AppStyle.bn(13)).foregroundColor(.secondary) }
                    TextField("এখানে লেখা আসবে…", text: $vm.text, axis: .vertical).font(AppStyle.bn(18)).lineLimit(3...10)
                }
                Section {
                    Button { VoiceHandoff.put(vm.text); sent = true } label: { Text("কীবোর্ডে পাঠান").font(AppStyle.bn(17)) }.disabled(vm.text.isEmpty)
                    if sent { Text("হয়েছে। এখন আগের অ্যাপে ফিরুন (উপরের বাঁ কোণের ◀), মাত্রা-কী খুললেই লেখা বসে যাবে।").font(AppStyle.bn(13)).foregroundColor(.secondary) }
                    Button { UIPasteboard.general.string = vm.text } label: { Text("কপি করুন").font(AppStyle.bn(16)) }.disabled(vm.text.isEmpty)
                }
            }
            .navigationTitle("ভয়েস টাইপিং")
            .toolbar { Button("বন্ধ") { vm.stopAudio(); dismiss() } }
        }
    }
}

// =================================================================== QR
struct QRView: View {
    @State var text: String
    @Environment(\.dismiss) var dismiss
    var image: UIImage? {
        let f = CIFilter.qrCodeGenerator(); f.message = Data(text.utf8); f.correctionLevel = "M"
        guard let o = f.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)), let cg = CIContext().createCGImage(o, from: o.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
    var body: some View {
        NavigationStack {
            Form {
                TextField("লেখা বা লিংক", text: $text, axis: .vertical).font(AppStyle.bn(17))
                if !text.isEmpty, let img = image {
                    HStack { Spacer(); Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(width: 240, height: 240).padding(12).background(Color.white).cornerRadius(12); Spacer() }
                    ShareLink(item: Image(uiImage: img), preview: SharePreview("QR", image: Image(uiImage: img))) { Text("QR শেয়ার করুন").font(AppStyle.bn(16)) }
                }
            }
            .navigationTitle("QR কোড")
            .toolbar { Button("বন্ধ") { dismiss() } }
        }
    }
}

// =================================================================== backup
struct BackupDoc: FileDocument {
    static var readableContentTypes: [UTType] { [.json, .data] }
    var text: String
    init(text: String) { self.text = text }
    init(configuration: ReadConfiguration) throws { text = String(decoding: configuration.file.regularFileContents ?? Data(), as: UTF8.self) }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: Data(text.utf8)) }
}

struct BackupView: View {
    @State private var withInfo = false
    @State private var exporting = false
    @State private var importing = false
    @State private var doc = BackupDoc(text: "")
    @State private var pending: Backup.Data? = nil
    @State private var msg = ""
    @Environment(\.dismiss) var dismiss
    let learnFiles = Backup.FILES

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("একটা .matraki ফাইলে সেটিংস, থিম, শেখা শব্দ ও শব্দজোড়া, মনে রাখা বানান আর শর্টকাট। Android-এর মাত্রা-কী-র ব্যাকআপও এখানে খোলে। ক্লিপবোর্ড, কোড আর কী কখনো থাকে না।").font(AppStyle.bn(13)).foregroundColor(.secondary)
                    Toggle(isOn: $withInfo) { VStack(alignment: .leading) { Text("আমার তথ্য-ও রাখুন").font(AppStyle.bn(16)); Text("ফাইলে খোলা লেখায় থাকবে — নিরাপদ জায়গায় রাখুন").font(AppStyle.bn(12)).foregroundColor(.orange) } }
                    Button { doc = BackupDoc(text: makeBackup()); exporting = true } label: { Text("ব্যাকআপ ফাইল বানান").font(AppStyle.bn(16)) }
                }
                Section {
                    Button { importing = true } label: { Text("ব্যাকআপ খুলুন").font(AppStyle.bn(16)) }
                    if let p = pending {
                        Text("\(Digits.bangla(String(p.prefs.count)))টি সেটিং, \(Digits.bangla(String(p.files.count)))টি শব্দ-ফাইল\(p.info.isEmpty ? "" : ", আমার তথ্য")").font(AppStyle.bn(14))
                        Button { restore(p, replace: false) } label: { Text("মিলিয়ে নিন (এই ফোনের সেটিংস থাকবে)").font(AppStyle.bn(15)) }
                        Button(role: .destructive) { restore(p, replace: true) } label: { Text("পুরোটা বদলান").font(AppStyle.bn(15)) }
                    }
                    if !msg.isEmpty { Text(msg).font(AppStyle.bn(13)).foregroundColor(.secondary) }
                }
            }
            .navigationTitle("ব্যাকআপ ও রিস্টোর")
            .toolbar { Button("বন্ধ") { dismiss() } }
            .fileExporter(isPresented: $exporting, document: doc, contentType: .json, defaultFilename: Backup.fileName()) { r in if case .success = r { msg = "ব্যাকআপ রাখা হয়েছে" } }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.json, .data, .item]) { r in
                guard case .success(let u) = r else { return }
                let ok = u.startAccessingSecurityScopedResource(); defer { if ok { u.stopAccessingSecurityScopedResource() } }
                do { pending = try Backup.parse(try String(contentsOf: u, encoding: .utf8)); msg = "" }
                catch let e as Backup.Bad { msg = e.bn } catch { msg = "ফাইলটা পড়া গেল না" }
            }
        }
    }

    func makeBackup() -> String {
        let (b, e, m) = Store.dicts(learnDir: Store.dir()); b?.save(); e?.save(); m.save()
        var files: [String: String] = [:]
        for n in learnFiles { if let s = try? String(contentsOf: Store.dir().appendingPathComponent(n), encoding: .utf8) { files[n] = s } }
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0"
        return Backup.export(prefs: Store.settings.export(), files: files, appVersion: "ios-" + v, info: withInfo ? InfoStore.load() : nil)
    }

    func restore(_ p: Backup.Data, replace: Bool) {
        let d = Store.defaults
        for (k, v) in p.prefs where replace || d.object(forKey: k) == nil { d.set(v, forKey: k) }
        for (n, c) in p.files {
            let u = Store.dir().appendingPathComponent(n)
            let cur = try? String(contentsOf: u, encoding: .utf8)
            writeAtomic(u, replace ? c : Backup.mergeLines(cur, c))
        }
        if !p.info.isEmpty { InfoStore.save(Backup.mergeInfo(InfoStore.load(), p.info, replace: replace)) }
        msg = "ফিরিয়ে আনা হয়েছে। শেখা শব্দ কীবোর্ড আবার খুললে কাজ করবে।"; pending = nil
    }
}

// =================================================================== about / iOS limits
struct AboutView: View {
    let rows: [(String, String, String)] = [
        ("ফনেটিক, প্রভাত, জাতীয়, বিজয়, ইউনিজয়, বর্ণমালা, ইনস্ক্রিপ্ট, অভ্র ইজি", "আছে", ""),
        ("অভিধান, পরের শব্দ, শেখা শব্দ, অটো-কারেক্ট", "আছে", "Android-এর একই অভিধান ফাইল"),
        ("থিম (৭৭টি), ১৭ কী-শেপ, ইফেক্ট, নিজের রং ও ছবি", "আছে", "ছবির আর্ট কিছুটা সরল"),
        ("ক্লিপবোর্ড ইতিহাস", "iOS-সীমা", "Full Access লাগে; কীবোর্ড খুললে তবেই কপি দেখে"),
        ("ভয়েস টাইপিং", "iOS-সীমা", "কীবোর্ডে মাইক চলে না — অ্যাপে বলুন, লেখা ফিরে আসে"),
        ("আমার তথ্য, স্মার্ট চিপ, আনডু/রিডু, খুঁজে বদলান, গোপন বার্তা", "আছে", ""),
        ("এক হাতে / ভাসমান কীবোর্ড", "নেই", "iOS কীবোর্ডের ফ্রেম বদলাতে দেয় না"),
        ("অ্যাপের ভেতরে আপডেট (APK-র মতো)", "নেই", "iOS-এ হয় না; নতুন .ipa আবার সাইডলোড করুন"),
        ("পাসওয়ার্ড / ফোন-প্যাডে মাত্রা-কী", "নেই", "iOS সেখানে নিজের কীবোর্ড দেখায়"),
        ("অন-ডিভাইস এআই (মাত্রাকি এআই), গ্লাইড, হাতে লেখা, অনুবাদ", "নেই (এখনো)", ""),
    ]
    var body: some View {
        List {
            ForEach(rows, id: \.0) { r in
                VStack(alignment: .leading, spacing: 3) {
                    HStack { Text(r.0).font(AppStyle.bn(15)); Spacer(); Text(r.1).font(AppStyle.bn(13)).foregroundColor(r.1 == "আছে" ? .green : (r.1 == "iOS-সীমা" ? .orange : .secondary)) }
                    if !r.2.isEmpty { Text(r.2).font(AppStyle.bn(12)).foregroundColor(.secondary) }
                }
            }
            Text("মাত্রা-কী কোনো লেখা সার্ভারে পাঠায় না। শুধু আপনি Groq ভয়েস বেছে নিলে রেকর্ড করা কথা আপনার কী দিয়ে Groq-এ যায়।").font(AppStyle.bn(13)).foregroundColor(.secondary)
        }.navigationTitle("iOS-এ মাত্রা-কী")
    }
}
