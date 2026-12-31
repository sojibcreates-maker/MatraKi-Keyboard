import SwiftUI
import MatraKiCore

@main
struct MatraKiApp: App {
    @StateObject private var model = AppModel()
    init() {
        Fonts.register()
        // Bangla UI text in Tiro Bangla (regular only) in the bars UIKit draws too
        UITabBarItem.appearance().setTitleTextAttributes([.font: Fonts.bn(11)], for: .normal)
        UINavigationBar.appearance().largeTitleTextAttributes = [.font: Fonts.bn(32)]
        UINavigationBar.appearance().titleTextAttributes = [.font: Fonts.bn(17)]
        UISegmentedControl.appearance().setTitleTextAttributes([.font: Fonts.bn(13)], for: .normal)
    }
    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(model.colorScheme)
                .onOpenURL { model.open($0) }
        }
    }
}

/// App-wide state: the tab, deep links from the keyboard (matraki://voice, settings, themes, qr, myinfo), the
/// «অ্যাপের চেহারা» choice, and the screenshot mode used by CI (-MKShot <screen>).
final class AppModel: ObservableObject {
    enum Tab: Hashable { case home, themes, settings, myinfo, more }
    @Published var tab: Tab = .home
    @Published var sheet: String? = nil
    @Published var qrText = ""
    @Published var look: String = Store.settings.appLook
    @Published var showIntro: Bool = !Store.settings.introSeen
    let shot: String? = ProcessInfo.processInfo.argument("-MKShot")
    /// 1.1: the launch splash, once per cold start (this model lives as long as the process); CI: -MKShot splash
    @Published var showSplash: Bool = false
    let splashFreeze: Double? = ProcessInfo.processInfo.argument("-MKSplashT").flatMap { Double($0) }

    init() {
        let args = ProcessInfo.processInfo
        if let t = args.argument("-MKTheme") { Store.settings.theme = t }
        if let m = args.argument("-MKMode"), let mode = Mode(rawValue: m) { Store.settings.mode = mode }
        if let s = args.argument("-MKShape"), let v = Int(s), let k = KeyShape(rawValue: v) { Store.settings.keyShape = k }
        if let l = args.argument("-MKLook") { Store.settings.appLook = l; look = l }
        showSplash = (shot == nil || shot == "splash") && SplashPainter.available
        if let s = shot {
            showIntro = s == "intro"
            switch s {
            case "themes": tab = .themes
            case "settings": tab = .settings
            case "myinfo": tab = .myinfo
            case "more", "voice", "qr", "backup": tab = .more
            default: tab = .home
            }
            if s == "voice" || s == "qr" || s == "backup" { sheet = s }
            if s == "qr" { qrText = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/" }
            if InfoStore.load().isEmpty { // demo details for screenshots (placeholders only)
                InfoStore.save([InfoEntry(id: "d1", type: .name, label: "নিজের", value: "Sojib"),
                                InfoEntry(id: "d2", type: .phone, label: "নিজের", value: "+880 1700-000000"),
                                InfoEntry(id: "d3", type: .email, label: "অফিস", value: "sojib@example.com")])
            }
        }
    }
    var colorScheme: ColorScheme? { look == "dark" ? .dark : (look == "auto" ? nil : .light) }

    func open(_ url: URL) {
        guard url.scheme == "matraki" else { return }
        switch url.host ?? "" {
        case "voice": tab = .more; sheet = "voice"
        case "settings": tab = .settings
        case "themes": tab = .themes
        case "myinfo": tab = .myinfo
        case "qr":
            qrText = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "text" }?.value ?? ""
            tab = .more; sheet = "qr"
        default: tab = .home
        }
    }
}

extension ProcessInfo {
    func argument(_ name: String) -> String? {
        guard let i = arguments.firstIndex(of: name), i + 1 < arguments.count else { return nil }
        return arguments[i + 1]
    }
}

/// Modern, minimal, light by default; one blue accent; Tiro Bangla for Bangla.
enum AppStyle {
    static let accent = Color(red: 0x1A / 255, green: 0x73 / 255, blue: 0xE8 / 255)
    static func bn(_ size: CGFloat) -> Font { .custom(Fonts.tiroName, size: size) }
}

struct RootView: View {
    @EnvironmentObject var model: AppModel
    var body: some View {
        ZStack {
            content
            if model.showSplash {
                SplashOverlay(freezeAt: model.splashFreeze) { withAnimation(nil) { model.showSplash = false } }
                    .zIndex(1)
            }
        }
    }

    @ViewBuilder private var content: some View {
        if model.shot == "keyboard" {
            KeyboardShotView()
        } else if model.showIntro && model.showSplash {
            SplashOverlay.bg.ignoresSafeArea()   // the spoken intro starts once the splash is gone
        } else if model.showIntro {
            IntroView { model.showIntro = false; Store.settings.introSeen = true }
        } else {
            TabView(selection: $model.tab) {
                HomeView().tabItem { Label { Text("হোম") } icon: { Image(systemName: "house") } }.tag(AppModel.Tab.home)
                ThemesView().tabItem { Label { Text("থিম") } icon: { Image(systemName: "paintpalette") } }.tag(AppModel.Tab.themes)
                SettingsView().tabItem { Label { Text("সেটিংস") } icon: { Image(systemName: "gearshape") } }.tag(AppModel.Tab.settings)
                MyInfoView().tabItem { Label { Text("আমার তথ্য") } icon: { Image(systemName: "person.text.rectangle") } }.tag(AppModel.Tab.myinfo)
                MoreView().tabItem { Label { Text("আরও") } icon: { Image(systemName: "ellipsis.circle") } }.tag(AppModel.Tab.more)
            }
            .tint(AppStyle.accent)
            .font(AppStyle.bn(16))
        }
    }
}
