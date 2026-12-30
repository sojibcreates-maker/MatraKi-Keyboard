import SwiftUI
import MatraKiCore

struct Card<C: View>: View {
    var content: C
    init(@ViewBuilder _ c: () -> C) { content = c() }
    var body: some View {
        content.frame(maxWidth: .infinity, alignment: .leading).padding(16)
            .background(RoundedRectangle(cornerRadius: 18).fill(Color(uiColor: .secondarySystemGroupedBackground)))
    }
}

struct HomeView: View {
    @Environment(\.openURL) var openURL
    @Environment(\.colorScheme) var scheme
    @State private var tryText = ""
    @State private var showPreview = false
    @State private var pvText = ""
    @State private var pvHeight: CGFloat = 300

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    Card {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("কীবোর্ড চালু করুন").font(AppStyle.bn(20))
                            step(1, "সেটিংস › জেনারেল › কিবোর্ড › কিবোর্ডস")
                            step(2, "নতুন কিবোর্ড যোগ করুন › মাত্রা-কী")
                            step(3, "মাত্রা-কী › Allow Full Access চালু করুন (ক্লিপবোর্ড, ভয়েস, শেখা শব্দ শেয়ার)")
                            step(4, "লেখার সময় 🌐 চেপে মাত্রা-কী বেছে নিন")
                            Button { if let u = URL(string: UIApplication.openSettingsURLString) { openURL(u) } } label: {
                                Text("সেটিংস খুলুন").font(AppStyle.bn(16)).frame(maxWidth: .infinity).padding(.vertical, 11)
                                    .background(RoundedRectangle(cornerRadius: 12).fill(AppStyle.accent)).foregroundColor(.white)
                            }
                        }
                    }
                    Card {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("পরখ করুন").font(AppStyle.bn(20))
                            TextField("এখানে লিখে দেখুন… ami tomake bhalobashi", text: $tryText, axis: .vertical)
                                .font(AppStyle.bn(18)).padding(12).background(RoundedRectangle(cornerRadius: 12).stroke(Color.secondary.opacity(0.3)))
                            Text("Allow Full Access ছাড়াও লেখা চলে; তখন ক্লিপবোর্ড ইতিহাস, ভয়েস আর শেখা শব্দ অ্যাপের সাথে ভাগ হয় না।")
                                .font(AppStyle.bn(13)).foregroundColor(.secondary)
                            Button { showPreview = true } label: { Label { Text("অ্যাপের ভেতরে কীবোর্ড দেখুন").font(AppStyle.bn(15)) } icon: { Image(systemName: "keyboard") } }
                        }
                    }
                    Card {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("লেআউট").font(AppStyle.bn(20))
                            Text("ফনেটিক (অভ্র-ধাঁচ), প্রভাত, জাতীয়, বিজয়, ইউনিজয়, বর্ণমালা, ইনস্ক্রিপ্ট, অভ্র ইজি আর ইংরেজি। কীবোর্ডে ভাষার বোতাম চেপে বদলান, চেপে ধরে রাখলে তালিকা।")
                                .font(AppStyle.bn(15)).foregroundColor(.secondary)
                        }
                    }
                }.padding(16)
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("মাত্রা-কী")
            .sheet(isPresented: $showPreview) {
                VStack(spacing: 0) {
                    Text(pvText.isEmpty ? "লিখুন…" : pvText).font(AppStyle.bn(20)).frame(maxWidth: .infinity, alignment: .leading).padding(16)
                    Spacer()
                    KeyboardPreview(dark: scheme == .dark, text: $pvText, height: $pvHeight).frame(height: pvHeight)
                }.presentationDetents([.large])
            }
        }
    }
    func step(_ n: Int, _ t: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text(Digits.bangla(String(n))).font(AppStyle.bn(14)).frame(width: 26, height: 26).background(Circle().fill(AppStyle.accent.opacity(0.14))).foregroundColor(AppStyle.accent)
            Text(t).font(AppStyle.bn(15))
        }
    }
}
