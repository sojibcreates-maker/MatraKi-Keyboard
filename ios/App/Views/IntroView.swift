import SwiftUI
import AVFoundation

/// Five-slide intro in the v4 light/dark look with Sojib's recorded Bangla voice guide (assets voice/*.m4a,
/// converted from the Android .ogg files). Plays through the «ambient» audio session, so it stays quiet when the
/// ring/silent switch is on silent (like Android: quiet on silent / DND). 🔊 toggles it (Settings › ভয়েস too).
struct IntroView: View {
    struct Slide { let l1: String; let l2: String; let body: String; let button: String; let icon: String; let clip: String }
    static let slides = [
        Slide(l1: "মাত্রা-কী-তে", l2: "স্বাগতম", body: "বাংলা আর ইংরেজিতে দ্রুত, সুন্দর লেখার আধুনিক কিবোর্ড। আপনার লেখা থাকে আপনার ফোনেই।", button: "পরের", icon: "keyboard", clip: "intro_01_welcome"),
        Slide(l1: "কিবোর্ড", l2: "চালু করুন", body: "সেটিংস › জেনারেল › কিবোর্ড › কিবোর্ডস › নতুন কিবোর্ড যোগ করুন › মাত্রা-কী। তারপর 🌐 চেপে বেছে নিন।", button: "চালু করুন", icon: "switch.2", clip: "intro_02_enable"),
        Slide(l1: "উচ্চারণে", l2: "লিখুন", body: "যেমন বলেন তেমন ইংরেজি হরফে লিখুন, মাত্রা-কী নিজেই বাংলা করে দেবে। ami → আমি", button: "পরের", icon: "character.bubble", clip: "intro_03_phonetic"),
        Slide(l1: "আপনার রঙে", l2: "সাজান", body: "হালকা, গাঢ়, ক্লাসিক থিম, কী-র নানা শেপ, অথবা নিজের ছবি থেকে থিম।", button: "পরের", icon: "paintpalette", clip: "intro_04_theme"),
        Slide(l1: "এআই আর", l2: "ভয়েস", body: "পরের শব্দ বলে দেয় ফোনের ভেতরেই। মাইক চেপে বলুন, লেখা হয়ে যাবে।", button: "শুরু করুন", icon: "mic", clip: "intro_05_voice_ai"),
    ]
    var done: () -> Void
    @State private var i = 0
    @State private var sound = Store.settings.voiceGuide
    @StateObject private var voice = VoiceGuide()
    @Environment(\.colorScheme) var scheme
    @Environment(\.openURL) var openURL

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                if i < Self.slides.count - 1 { Button { done() } label: { Text("এড়িয়ে যান").font(AppStyle.bn(16)) } }
                Spacer()
                Button { sound.toggle(); Store.settings.voiceGuide = sound; if sound { voice.play(Self.slides[i].clip) } else { voice.stop() } } label: {
                    Image(systemName: sound ? "speaker.wave.2.fill" : "speaker.slash").font(.system(size: 18)).padding(10).background(Circle().fill(Color.primary.opacity(0.06)))
                }.accessibilityLabel(sound ? "ভয়েস গাইড বন্ধ" : "ভয়েস গাইড চালু")
            }.padding(.horizontal, 20).padding(.top, 12)
            TabView(selection: $i) {
                ForEach(0..<Self.slides.count, id: \.self) { k in slide(Self.slides[k]).tag(k) }
            }.tabViewStyle(.page(indexDisplayMode: .always))
            Button {
                if i == 1 { if let u = URL(string: UIApplication.openSettingsURLString) { openURL(u) } }
                if i < Self.slides.count - 1 { withAnimation { i += 1 } } else { done() }
            } label: {
                Text(Self.slides[i].button).font(AppStyle.bn(18)).frame(maxWidth: .infinity).padding(.vertical, 14)
                    .background(RoundedRectangle(cornerRadius: 14).fill(AppStyle.accent)).foregroundColor(.white)
            }.padding(.horizontal, 24).padding(.bottom, 28)
        }
        .background(Color(uiColor: .systemBackground).ignoresSafeArea())
        .onAppear { if sound { voice.play(Self.slides[0].clip) } }
        .onChange(of: i) { k in if sound { voice.play(Self.slides[k].clip) } }
        .onDisappear { voice.stop() }
    }

    func slide(_ s: Slide) -> some View {
        VStack(spacing: 18) {
            Spacer()
            ZStack {
                RoundedRectangle(cornerRadius: 36).fill(AppStyle.accent.opacity(scheme == .dark ? 0.22 : 0.10)).frame(width: 170, height: 170)
                Image(systemName: s.icon).font(.system(size: 64, weight: .light)).foregroundColor(AppStyle.accent)
            }
            VStack(spacing: 2) {
                Text(s.l1).font(AppStyle.bn(30))
                Text(s.l2).font(AppStyle.bn(30)).foregroundColor(AppStyle.accent)
            }.padding(.top, 8)
            Text(s.body).font(AppStyle.bn(17)).multilineTextAlignment(.center).foregroundColor(.secondary).padding(.horizontal, 32).lineSpacing(4)
            Spacer(); Spacer()
        }
    }
}

final class VoiceGuide: ObservableObject {
    private var player: AVAudioPlayer?
    func play(_ clip: String) {
        stop()
        guard let u = Bundle.main.url(forResource: clip, withExtension: "m4a") else { return }
        try? AVAudioSession.sharedInstance().setCategory(.ambient, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        player = try? AVAudioPlayer(contentsOf: u); player?.play()
    }
    func stop() { player?.stop(); player = nil }
}
