import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import MatraKiCore

/// Mini keyboard image drawn with the keyboard's own painter (same colours, art and key shape as the keyboard).
enum ThemeThumb {
    static var cache: [String: UIImage] = [:]
    static func image(_ t: Theme, shape: KeyShape, size: CGSize = CGSize(width: 160, height: 96), key: String) -> UIImage {
        if let c = cache[key] { return c }
        let look = Look(theme: t, shape: shape, radius: 8, borders: true, photo: t.photo.flatMap { UIImage(contentsOfFile: Store.dir(writable: false).appendingPathComponent($0).path) })
        let img = UIGraphicsImageRenderer(size: size).image { ctx in
            let c = ctx.cgContext
            KeyPainter.background(c, CGRect(origin: .zero, size: size), look)
            let rows = [10, 9, 7]; let kh: CGFloat = 22; let gap: CGFloat = 4
            for (ri, n) in rows.enumerated() {
                let kw = (size.width - 12 - gap * 9) / 10
                let total = CGFloat(n) * kw + CGFloat(n - 1) * gap
                var x = (size.width - total) / 2
                let y = 10 + CGFloat(ri) * (kh + gap)
                for _ in 0..<n { KeyPainter.key(c, CGRect(x: x, y: y, width: kw, height: kh), fill: look.key, look: look, letter: true, pressed: false); x += kw + gap }
            }
            let sp = CGRect(x: size.width * 0.25, y: 10 + 3 * (kh + gap), width: size.width * 0.5, height: kh - 4)
            KeyPainter.key(c, sp, fill: look.key, look: look, letter: false, pressed: false)
            look.accent.setFill(); UIBezierPath(roundedRect: CGRect(x: size.width * 0.78, y: sp.minY, width: size.width * 0.16, height: sp.height), cornerRadius: 5).fill()
            let a: [NSAttributedString.Key: Any] = [.font: Fonts.bn(11), .foregroundColor: look.text]
            ("অ আ ক" as NSString).draw(at: CGPoint(x: 10, y: size.height - 2 - 16 - 0), withAttributes: a)
        }
        cache[key] = img
        return img
    }
}

struct ThemesView: View {
    @State private var current = Store.settings.theme
    @State private var cat = "all"
    @State private var q = ""
    @State private var favs = Store.settings.themeFavs
    @State private var shape = Store.settings.keyShape
    @State private var effect = Store.settings.keyEffect
    @State private var c1 = Color(uiColor: UIColor(argb: 0xFF16181D))
    @State private var c2 = Color(uiColor: UIColor(argb: 0xFF2B2F37))
    @State private var c3 = Color(uiColor: UIColor(argb: 0xFFF1F3F7))
    @State private var c4 = Color(uiColor: UIColor(argb: 0xFF5AAEFF))
    @State private var photoItem: PhotosPickerItem?
    @State private var importing = false
    @State private var message = ""
    @Environment(\.colorScheme) var scheme

    let cats = [("all", "সব"), ("light", "হালকা"), ("dark", "গাঢ়"), ("color", "রঙিন"), ("classic", "ক্লাসিক"), ("fav", "প্রিয়")]

    var ids: [String] {
        let found = Themes.search(q)
        return found.filter { id in
            switch cat { case "all": return true; case "fav": return favs.contains(id); default: return Themes.category(id) == cat }
        }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Picker("", selection: $cat) { ForEach(cats, id: \.0) { Text($0.1).tag($0.0) } }.pickerStyle(.segmented)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
                        ForEach(ids, id: \.self) { id in themeCard(id) }
                    }
                    Text("কী-র শেপ").font(AppStyle.bn(20)).padding(.top, 6)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(KeyShape.allCases, id: \.self) { s in
                                Button { shape = s; Store.settings.keyShape = s; ThemeThumb.cache.removeAll() } label: {
                                    VStack(spacing: 4) {
                                        Image(uiImage: ThemeThumb.image(scheme == .dark ? Theme.m4Dark : Theme.m4Light, shape: s, size: CGSize(width: 110, height: 70), key: "shape\(s.rawValue)\(scheme == .dark)"))
                                            .clipShape(RoundedRectangle(cornerRadius: 10))
                                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(shape == s ? AppStyle.accent : .clear, lineWidth: 2.5))
                                        Text(s.labels.0).font(AppStyle.bn(12)).foregroundColor(.primary)
                                    }
                                }
                            }
                        }
                    }
                    Text("কী-প্রেস ইফেক্ট").font(AppStyle.bn(20))
                    Picker("ইফেক্ট", selection: $effect) { ForEach(KeyEffect.allCases, id: \.self) { Text($0.labels.0).tag($0) } }
                        .pickerStyle(.menu).onChange(of: effect) { Store.settings.keyEffect = $0 }
                    Text("নিজের থিম").font(AppStyle.bn(20))
                    Card {
                        VStack(alignment: .leading, spacing: 10) {
                            ColorPicker(selection: $c1) { Text("পটভূমি").font(AppStyle.bn(15)) }
                            ColorPicker(selection: $c2) { Text("কী").font(AppStyle.bn(15)) }
                            ColorPicker(selection: $c3) { Text("লেখা").font(AppStyle.bn(15)) }
                            ColorPicker(selection: $c4) { Text("অ্যাকসেন্ট").font(AppStyle.bn(15)) }
                            Button { saveCustom() } label: { Text("এই রং ব্যবহার করুন").font(AppStyle.bn(16)) }
                            Divider()
                            PhotosPicker(selection: $photoItem, matching: .images) { Label { Text("নিজের ছবি থেকে থিম").font(AppStyle.bn(16)) } icon: { Image(systemName: "photo") } }
                            HStack {
                                Button { importing = true } label: { Label { Text("থিম ফাইল খুলুন").font(AppStyle.bn(15)) } icon: { Image(systemName: "square.and.arrow.down") } }
                                Spacer()
                                ShareLink(item: exportFile(), preview: SharePreview("MatraKi theme")) { Label { Text("শেয়ার").font(AppStyle.bn(15)) } icon: { Image(systemName: "square.and.arrow.up") } }
                            }
                            if !message.isEmpty { Text(message).font(AppStyle.bn(13)).foregroundColor(.secondary) }
                        }
                    }
                }.padding(16)
            }
            .searchable(text: $q, prompt: Text("থিম খুঁজুন"))
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("থিম")
            .onChange(of: photoItem) { item in Task { await loadPhoto(item) } }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.json, .data, .item]) { r in importTheme(r) }
        }
    }

    func themeCard(_ id: String) -> some View {
        let t = Themes.theme(id, systemDark: scheme == .dark)
        let sh = Themes.classicLook[id]?.0 ?? shape
        return Button {
            current = id; Store.settings.theme = id; Store.settings.themeRecent = [id] + Store.settings.themeRecent.filter { $0 != id }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                Image(uiImage: ThemeThumb.image(t, shape: sh, key: "\(id)\(sh.rawValue)\(scheme == .dark)")).resizable().aspectRatio(160.0 / 96.0, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(current == id ? AppStyle.accent : Color.secondary.opacity(0.15), lineWidth: current == id ? 3 : 1))
                HStack {
                    Text(Themes.name(id)).font(AppStyle.bn(14)).foregroundColor(.primary).lineLimit(1)
                    Spacer()
                    if favs.contains(id) { Image(systemName: "star.fill").font(.system(size: 11)).foregroundColor(.orange) }
                }
            }
        }
        .contextMenu {
            Button { favs = favs.contains(id) ? favs.filter { $0 != id } : favs + [id]; Store.settings.themeFavs = favs } label: { Text(favs.contains(id) ? "প্রিয় থেকে সরান" : "প্রিয়-তে রাখুন") }
        }
        .accessibilityLabel(Themes.name(id))
    }

    func saveCustom() {
        Store.settings.customColors = [UIColor(c1).argb, UIColor(c2).argb, UIColor(c3).argb, UIColor(c4).argb]
        Store.settings.theme = "custom"; current = "custom"; message = "নিজের রঙের থিম চালু হয়েছে"
    }

    func loadPhoto(_ item: PhotosPickerItem?) async {
        guard let item = item, let data = try? await item.loadTransferable(type: Data.self), let img = UIImage(data: data) else { return }
        // keyboard-sized JPEG (memory) + palette from a 24×24 thumbnail
        let w: CGFloat = 1000, h = w * img.size.height / max(img.size.width, 1)
        let small = UIGraphicsImageRenderer(size: CGSize(width: w, height: h)).image { _ in img.draw(in: CGRect(x: 0, y: 0, width: w, height: h)) }
        guard let jpg = small.jpegData(compressionQuality: 0.8) else { return }
        try? jpg.write(to: Store.dir().appendingPathComponent("theme_photo.jpg"), options: .atomic)
        let tiny = UIGraphicsImageRenderer(size: CGSize(width: 24, height: 24)).image { _ in img.draw(in: CGRect(x: 0, y: 0, width: 24, height: 24)) }
        var px: [ARGB] = []
        if let cg = tiny.cgImage, let d = cg.dataProvider?.data, let p = CFDataGetBytePtr(d) {
            let bpr = cg.bytesPerRow
            for y in 0..<cg.height { for x in 0..<cg.width { let o = y * bpr + x * 4; px.append(0xFF000000 | ARGB(p[o + 2]) << 16 | ARGB(p[o + 1]) << 8 | ARGB(p[o])) // BGRA } }
        }
        let pal = Themes.photoPalette(px)
        await MainActor.run {
            Store.settings.customColors = pal; Store.settings.theme = "photo"; current = "photo"; ThemeThumb.cache.removeAll(); message = "ছবির থিম চালু হয়েছে"
        }
    }

    func exportFile() -> URL {
        let t = Store.settings.resolvedTheme(systemDark: scheme == .dark)
        var d = ThemeFile.Data(name: Themes.name(Store.settings.theme), base: Store.settings.theme, bg: t.bg, key: t.key, text: t.text, accent: t.accent)
        d.gradient = t.bg2; d.shape = Store.settings.keyShape.rawValue; d.effect = Store.settings.keyEffect.rawValue
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(ThemeFile.fileName(d.name.isEmpty ? "matraki-theme" : d.name))
        try? ThemeFile.write(d).write(to: u, atomically: true, encoding: .utf8)
        return u
    }

    func importTheme(_ r: Result<URL, Error>) {
        guard case .success(let u) = r else { return }
        let ok = u.startAccessingSecurityScopedResource(); defer { if ok { u.stopAccessingSecurityScopedResource() } }
        do {
            let d = try ThemeFile.parse(try String(contentsOf: u, encoding: .utf8))
            Store.settings.customColors = [d.bg, d.key, d.text, d.accent]
            Store.settings.keyShape = KeyShape(rawValue: d.shape) ?? .normal; Store.settings.keyEffect = KeyEffect(rawValue: d.effect) ?? .ripple
            if let j = d.jpeg { try? j.write(to: Store.dir().appendingPathComponent("theme_photo.jpg")); Store.settings.theme = "photo" } else { Store.settings.theme = d.base ?? "custom" }
            current = Store.settings.theme; shape = Store.settings.keyShape; ThemeThumb.cache.removeAll(); message = "থিম যোগ হয়েছে: " + d.name
        } catch let e as ThemeFile.Bad { message = e.bn } catch { message = "ফাইলটা পড়া গেল না" }
    }
}
