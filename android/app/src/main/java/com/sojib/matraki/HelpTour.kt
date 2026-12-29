package com.sojib.matraki

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * v3.19 «কীভাবে ব্যবহার করবেন» as a keyboard tour (design গ): a big drawn MatraKi keyboard with pulsing gold numbered
 * hotspots, tabs টুলবার / ইশারা / স্মার্ট লেখা, a spotlight step-through of the six toolbar tools, and a search over
 * every feature. Pure Kotlin: everything draws through [LuxPen] in dp units ([DpPen]), so the app ([TourView]) and the
 * JVM preview renderer draw the same pixels. Every tip is worded from what the keyboard code really does.
 */

/** A Bangla / English text pair (the app's L(bn, en)). */
class L(val bn: String, val en: String) { fun of(e: Boolean) = if (e) en else bn }

/** A [LuxPen] that takes dp and draws in px on [base] ([u] px per dp). */
class DpPen(val base: LuxPen, val u: Float) : LuxPen {
    private fun g(x: Grad) = Grad(x.x0 * u, x.y0 * u, x.x1 * u, x.y1 * u, x.colors, x.pos)
    private fun a(xy: FloatArray) = FloatArray(xy.size) { xy[it] * u }
    override fun save() = base.save()
    override fun saveAlpha(a: Float) = base.saveAlpha(a)
    override fun restore() = base.restore()
    override fun translate(dx: Float, dy: Float) = base.translate(dx * u, dy * u)
    override fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float) = base.clipRRect(l * u, t * u, r * u, b * u, rad * u)
    override fun tiltY(deg: Float, cx: Float, cy: Float) = base.tiltY(deg, cx * u, cy * u)
    override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) = base.rrect(l * u, t * u, r * u, b * u, rad * u, color)
    override fun strokeRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, color: Int) = base.strokeRRect(l * u, t * u, r * u, b * u, rad * u, w * u, color)
    override fun circle(cx: Float, cy: Float, r: Float, color: Int) = base.circle(cx * u, cy * u, r * u, color)
    override fun ring(cx: Float, cy: Float, r: Float, w: Float, color: Int) = base.ring(cx * u, cy * u, r * u, w * u, color)
    override fun strokeOval(l: Float, t: Float, r: Float, b: Float, w: Float, color: Int) = base.strokeOval(l * u, t * u, r * u, b * u, w * u, color)
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int) = base.line(x1 * u, y1 * u, x2 * u, y2 * u, w * u, color)
    override fun poly(xy: FloatArray, closed: Boolean, fill: Boolean, w: Float, color: Int) = base.poly(a(xy), closed, fill, w * u, color)
    override fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, w: Float, color: Int) = base.arc(cx * u, cy * u, r * u, start, sweep, w * u, color)
    override fun pie(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, color: Int) = base.pie(cx * u, cy * u, r * u, start, sweep, color)
    override fun gradRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, g: Grad) = base.gradRRect(l * u, t * u, r * u, b * u, rad * u, g(g))
    override fun gradStroke(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, g: Grad) = base.gradStroke(l * u, t * u, r * u, b * u, rad * u, w * u, g(g))
    override fun gradCircle(cx: Float, cy: Float, r: Float, g: Grad) = base.gradCircle(cx * u, cy * u, r * u, g(g))
    override fun gradPoly(xy: FloatArray, g: Grad) = base.gradPoly(a(xy), g(g))
    override fun glow(cx: Float, cy: Float, r: Float, color: Int) = base.glow(cx * u, cy * u, r * u, color)
    override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Int, align: Int) = base.text(s, x * u, y * u, size * u, bold, color, align)
    override fun gradText(s: String, x: Float, y: Float, size: Float, bold: Boolean, align: Int, g: Grad) = base.gradText(s, x * u, y * u, size * u, bold, align, g(g))
    override fun measure(s: String, size: Float, bold: Boolean): Float = base.measure(s, size * u, bold) / u
    override fun logo(l: Float, t: Float, size: Float) = base.logo(l * u, t * u, size * u)
}

/** The tour's colours, taken from the app palette (so it also follows a dark keyboard theme). */
class TourPal(
    val dark: Boolean, val page: Int, val card: Int, val well: Int, val line: Int, val soft: Int, val ink: Int, val mut: Int,
    val goldText: Int, val gold: IntArray, val onGold: Int,
    /** Drawn keyboard: background, letter keys, function keys, the dark Enter key and its glyph, the key edge. */
    val kbBg: Int, val key: Int, val fkey: Int, val dkey: Int, val dkeyText: Int, val keyEdge: Int,
    /** Dim behind the spotlight. */
    val dim: Int
) {
    /** Text on the drawn keys: labels and the corner hints (≥ 4.5:1 on letter and function keys). */
    val keyInk = AppTheme.ensure(ink, intArrayOf(key, fkey, kbBg, soft), 4.5)
    val keyMut = AppTheme.ensure(mut, intArrayOf(key, fkey), 4.5)
    /** The soft gold mark under a matched search word (ink on it ≥ 4.5:1). */
    val mark: Int = run {
        var t = if (dark) 0.35f else 0.4f
        while (t > 0f && AppTheme.contrast(ink, AppTheme.mix(soft, gold[1], t)) < 4.5) t -= 0.05f
        AppTheme.mix(soft, gold[1], t.coerceAtLeast(0f))
    }

    companion object {
        fun of(a: AppPalette): TourPal {
            val kbBg = if (a.dark) AppTheme.mix(a.page, 0xFFFFFFFF.toInt(), 0.05f) else AppTheme.mix(a.surface2, a.ink, 0.035f)
            val key = if (a.dark) AppTheme.mix(a.surface, 0xFFFFFFFF.toInt(), 0.07f) else a.surface
            val fkey = if (a.dark) AppTheme.mix(a.surface, 0xFFFFFFFF.toInt(), 0.02f) else AppTheme.mix(a.surface2, a.ink, 0.06f)
            val dkey = if (a.dark) AppTheme.mix(a.surface, a.ink, 0.82f) else 0xFF26272A.toInt()
            val dkeyText = if (a.dark) a.page else 0xFFFFFFFF.toInt()
            return TourPal(a.dark, a.page, a.surface, a.surface2, a.line, a.soft, a.ink, a.mut, a.accent, a.gold, a.onGold,
                kbBg, key, fkey, dkey, AppTheme.ensure(dkeyText, intArrayOf(dkey), 4.5), AppTheme.mix(kbBg, a.ink, 0.12f),
                if (a.dark) 0xB3000000.toInt() else 0x9C16140F.toInt())
        }
    }
}

class TourHit(val l: Float, val t: Float, val r: Float, val b: Float, val action: String) {
    fun has(x: Float, y: Float, slop: Float = 4f) = x >= l - slop && x <= r + slop && y >= t - slop && y <= b + slop
}

/**
 * v3.20 tap tracking for the drawn tour pages (dp coordinates). v3.19 kept the [TourHit] object found on touch-down
 * and compared it by identity on touch-up, but an animated page draws a new frame (and so a new list of [TourHit]s)
 * about 60 times a second, so the object found on touch-down was never the one found on touch-up and no tap ever
 * fired. A tap is now remembered by its action and matched by action on release, so it survives any redraw.
 */
class TourTap(private val slop: Float = 10f) {
    var downAction: String? = null; private set
    private var dx = 0f; private var dy = 0f
    /** Touch-down at (x, y) dp: true when it landed on something tappable. */
    fun down(hits: List<TourHit>, x: Float, y: Float): Boolean { dx = x; dy = y; downAction = pick(hits, x, y)?.action; return downAction != null }
    /** A finger that wanders off (a scroll) is not a tap. */
    fun move(x: Float, y: Float) { if (kotlin.math.abs(x - dx) > slop || kotlin.math.abs(y - dy) > slop) downAction = null }
    /** Touch-up: the action to run, or null. Matched against the hit boxes of the latest frame. */
    fun up(hits: List<TourHit>, x: Float, y: Float): String? {
        val a = downAction ?: return null
        downAction = null
        val h = pick(hits, x, y)
        return if (h == null || h.action == a) a else null
    }
    fun cancel() { downAction = null }

    companion object {
        /** The topmost box under (x, y) dp (later boxes are drawn on top). */
        fun pick(hits: List<TourHit>, x: Float, y: Float): TourHit? { for (i in hits.indices.reversed()) if (hits[i].has(x, y)) return hits[i]; return null }
        /** One entry per action (the first box drawn for it), for TalkBack and other accessibility services. */
        fun targets(hits: List<TourHit>): List<TourHit> { val seen = HashSet<String>(); return hits.filter { seen.add(it.action) } }
    }
}

/** One feature in the search and the «সব ফিচার» list. [target]: tool:i, gest:i, smart:i or page:themes|layouts|layout. */
class TourItem(val id: String, val group: Int, val icon: String, val title: L, val sub: L, val how: L, val keys: String, val target: String)

object HelpTour {
    // ------------------------------------------------------------------ content (checked against the keyboard code)
    class Tool(val id: String, val icon: String, val label: L, val title: L, val body: L, val chips: List<L>, val sample: L, val keys: String)
    class Gest(val kind: String, val title: L, val sub: L, val how: L, val keys: String)
    class Smart(val id: String, val icon: String, val title: L, val sub: L, val how: L, val token: String, val keys: String)

    val groups = listOf(L("টুলবার", "Toolbar"), L("আঙুলের ইশারা", "Gestures"), L("স্মার্ট লেখা", "Smart typing"), L("চেহারা ও লেআউট", "Look & layouts"), L("প্রাইভেসি ও ডেটা", "Privacy & data"))
    val groupIcons = listOf("gear", "glide", "sparkle", "palette", "shield")
    val tabs = listOf(L("টুলবার", "Toolbar"), L("ইশারা", "Gestures"), L("স্মার্ট লেখা", "Smart"))

    /** The toolbar, exactly as CandidateBar.showTools() lays it out (the logo on its left is decoration only). */
    val tools = listOf(
        Tool("emoji", "smile", L("ইমোজি", "Emoji"), L("ইমোজি", "Emoji"),
            L("ইমোজির প্যানেল খোলে, ভাগে ভাগে সাজানো। খোঁজার বোতাম চেপে hasi বা heart লিখুন, মিলে যাওয়া ইমোজি উপরের বারে আসবে।",
                "Opens the emoji panel, sorted by section. Tap search and type hasi or heart; matching emoji show in the bar."),
            listOf(L("খুঁজুন", "Search"), L("গায়ের রং", "Skin tone")), L("কাল দেখা হবে", "See you tomorrow"), "emoji imoji smiley hasi heart search ইমোজি হাসি খোঁজা"),
        Tool("clip", "clip", L("ক্লিপবোর্ড", "Clipboard"), L("ক্লিপবোর্ড", "Clipboard"),
            L("যা কপি করেন, এখানে জমা থাকে। ট্যাপ করলে লেখায় বসে, চেপে ধরলে পিন বা মুছুন, বামে টানলে মুছে যায়। লিংক, নম্বর, কোড আর ইমেইল আলাদা চিহ্নে দেখায়; খোঁজার বোতামে খুঁজুন, ঘড়ির চিহ্নে ঠিক করুন কতক্ষণ পর নিজে মুছবে।",
                "Everything you copy is kept here. Tap to paste, hold to pin or delete, swipe left to delete. Links, numbers, codes and emails get a small tag; search with the magnifier, and the clock sets when unpinned items delete themselves."),
            listOf(L("পেস্ট", "Paste"), L("পিন", "Pin"), L("খুঁজুন", "Search")), L("ঠিকানাটা পাঠাচ্ছি", "Sending the address"), "clipboard copy paste pin search swipe delete link otp code auto delete ক্লিপবোর্ড কপি পেস্ট পিন খোঁজা মুছা লিংক কোড"),
        Tool("mic", "mic", L("ভয়েস", "Voice"), L("ভয়েসে লেখা", "Voice typing"),
            L("মাইক চেপে কথা বলুন, লেখা হয়ে যাবে। বাংলায় ফোনের Google ভয়েস, ইংরেজিতে Whisper চলে; এর জন্য সাধারণত ইন্টারনেট লাগে। ChatGPT, Gemini, Claude-এর মতো নামও ঠিক বানানে লেখে।",
                "Tap the mic and speak. Bangla uses the phone's Google voice, English uses Whisper; both usually need internet. Names like ChatGPT, Gemini and Claude come out spelled right."),
            listOf(L("বাংলা", "Bangla"), L("English", "English")), L("সন্ধ্যায় আসব", "Coming in the evening"), "voice mic speech dictation whisper google chatgpt gemini claude ভয়েস মাইক বলে লেখা কথা চ্যাটজিপিটি"),
        Tool("translate", "translate", L("অনুবাদ", "Translate"), L("অনুবাদ ও রূপান্তর", "Translate & convert"),
            L("লেখা সিলেক্ট করুন বা লাইন লিখে চাপুন। বাংলা-ইংরেজি অনুবাদ আর «রিরাইট» (এআই দিয়ে ভদ্র, ছোট, ফরমাল বা বানান ঠিক করে নতুন করে লেখা) ইন্টারনেটে চলে; বিজয় থেকে ইউনিকোড আর সাধু থেকে চলিত ইন্টারনেট ছাড়াই হয়। «বসান» দিলে লেখাটা বদলে যায়।",
                "Select text or type a line, then tap. Bangla-English translation and «Rewrite» (AI rewrites it polite, shorter, formal or with fixed spelling) need internet; Bijoy to Unicode and Sadhu to Cholit work offline. «বসান» replaces the text."),
            listOf(L("অনুবাদ", "Translate"), L("রিরাইট", "Rewrite"), L("বিজয়", "Bijoy")), L("তাহারা কাল আসিবে", "তাহারা কাল আসিবে"),
            "translate english bijoy unicode sadhu cholit convert rewrite ai polite formal অনুবাদ বিজয় ইউনিকোড সাধু চলিত রূপান্তর তারিখ বঙ্গাব্দ রিরাইট এআই"),
        Tool("onehand", "hand", L("এক হাতে", "One hand"), L("এক হাতে টাইপ", "One-handed"),
            L("কিবোর্ড ছোট হয়ে এক পাশে সরে যায়। পাশের বোতামে দিক বদলান, ভাসমান কিবোর্ড চালু করুন বা আগের মাপে ফিরুন।",
                "The keyboard shrinks to one side. The side buttons swap sides, turn on the floating keyboard or go back to full size."),
            listOf(L("দিক বদল", "Swap side"), L("ভাসমান", "Floating")), L("রাস্তায় আছি", "On the road"), "one hand onehanded floating side এক হাতে ভাসমান"),
        Tool("settings", "gear", L("সেটিংস", "Settings"), L("সেটিংস", "Settings"),
            L("মাত্রাকি অ্যাপ খোলে: লেআউট, থিম আর সব সেটিংস। স্পেসের বাঁয়ের ভাষার কী চেপে ধরলেও এখানে আসা যায়।",
                "Opens the MatraKi app: layouts, themes and every setting. Long-pressing the language key next to space opens it too."),
            listOf(L("লেআউট", "Layouts"), L("থিম", "Themes")), L("সেটিংস দেখি", "Checking settings"), "settings app theme layout সেটিংস থিম লেআউট"))

    /** KeyboardView gestures: space drags the cursor, a long-press on space lists layouts, the language key cycles. */
    val gestures = listOf(
        Gest("cursor", L("কার্সর সরান", "Move the cursor"), L("স্পেসবারে আঙুল রেখে ডানে-বামে টানুন", "Slide along the space bar"),
            L("স্পেসবারে আঙুল রেখে ডানে বা বামে টানলে কার্সর এক এক অক্ষর করে সরে।", "Hold the space bar and slide left or right; the cursor moves letter by letter."), "cursor space move কার্সর স্পেস"),
        Gest("hold", L("লেআউট বাছুন", "Pick a layout"), L("স্পেস চেপে ধরুন, উপরে সব লেআউট আসবে", "Long-press space for all layouts"),
            L("স্পেস চেপে ধরলে উপরের বারে আপনার লেআউটগুলো আর «অন্য কিবোর্ড» আসে, একটায় চাপুন।", "Long-press space: the bar lists your layouts and «অন্য কিবোর্ড»; tap one."), "layout picker long press space লেআউট"),
        Gest("del", L("অনেকটা মুছুন", "Delete a word"), L("মুছার কী থেকে বামে টানুন", "Swipe left from delete"),
            L("মুছার কী থেকে আঙুল বামে টানলে আগের পুরো শব্দ মুছে যায়, ভুলে মুছলে উপরের বারে ফেরানোর বোতাম আসে। চেপে ধরে রাখলে একটানা মোছে।", "Swipe left from the delete key to delete the last word; a restore button shows in the bar if it was a mistake. Hold it to keep deleting."), "delete backspace word restore undo মুছা মুছুন ফেরান"),
        Gest("up", L("সংখ্যা ও চিহ্ন", "Numbers & symbols"), L("কী থেকে সোজা উপরে ছোট টান দিন", "Short swipe up on a key"),
            L("কী থেকে সোজা উপরে ছোট টান দিন: উপরের সারিতে 1 থেকে 0, নিচের সারিগুলোতে @ # * এর মতো চিহ্ন বসে।", "A short swipe up types 1 to 0 on the top row and symbols like @ # * on the rows below."), "swipe up number symbol digit সংখ্যা চিহ্ন"),
        Gest("lang", L("ভাষা বদলান", "Switch language"), L("স্পেসের বাঁয়ের ভাষার কী চাপুন", "Tap the language key"),
            L("স্পেসের বাঁয়ের সোনালি ভাষার কী চাপলে পরের লেআউট আসে। চেপে ধরলে সেটিংস খোলে।", "The gold language key left of space switches to the next layout; long-press it for settings."), "language switch english bangla globe ভাষা ইংরেজি বাংলা"),
        Gest("glide", L("গ্লাইড টাইপিং", "Glide typing"), L("আঙুল না তুলে অক্ষরের উপর দিয়ে টানুন", "Slide over letters without lifting"),
            L("ইংরেজি আর ফনেটিকে চলে: আঙুল না তুলে t, u, i টানলে তুই লেখা হয়।", "Works in English and Phonetic: slide t, u, i without lifting to write তুই."), "glide swipe typing গ্লাইড টেনে"))

    val smart = listOf(
        Smart("sugg", "keyboard", L("উচ্চারণে লেখা ও সাজেশন", "Phonetic & suggestions"), L("ami লিখলে আমি, উপরে সাজেশন", "ami gives আমি, with suggestions"),
            L("ফনেটিকে ইংরেজি হরফে লিখুন, ami লিখলে আমি। উপরের বারে শব্দ আসে, চাপলেই বসে; কোনো সাজেশন চেপে ধরলে আর আসবে না। 500tk লিখলে ৳৫০০।",
                "Type Bangla in Latin letters: ami gives আমি. Suggestions show in the bar; long-press one to hide it for good. 500tk gives ৳৫০০."),
            "ami", "phonetic banglish suggestion prediction next word ফনেটিক উচ্চারণ সাজেশন শব্দ লেখা"),
        Smart("auto", "check", L("ইংরেজি অটো-কারেক্ট", "English autocorrect"), L("ভুল বানান নিজে ঠিক হয়", "Fixes typos as you type"),
            L("ইংরেজিতে ভুল বানান স্পেস দিলে ঠিক হয়ে যায়। ঠিকটা না চাইলে মুছার কী চাপুন, আগের শব্দ ফিরে আসবে।",
                "English typos are fixed when you press space. Press delete right after to get your word back."),
            "recieve", "autocorrect spelling english typo অটো কারেক্ট বানান"),
        Smart("calc", "chart", L("হিসাব", "Calculator"), L("=500*15% লিখলে ৭৫", "=500*15% gives ৭৫"),
            L("= দিয়ে অঙ্ক লিখুন, উত্তর উপরের বারে আসবে: =500*15% লিখলে ৭৫। =10km লিখলে মাইলে, =1bigha লিখলে শতকে। অঙ্কের শেষে = দিলেও চলে: 12*5= লিখলে বারে «= 60», চাপলে বসে।",
                "Start with = to calculate: =500*15% gives ৭৫. =10km converts to miles, =1bigha to decimals. Or end with =: 12*5= offers «= 60» in the bar."),
            "=500*15%", "calculator calc math percent unit হিসাব ক্যালকুলেটর অঙ্ক"),
        Smart("currency", "chart", L("মুদ্রা রূপান্তর", "Currency"), L("=100 qar লিখলে টাকায়", "=100 qar gives taka"),
            L("= দিয়ে টাকার অঙ্ক আর মুদ্রা লিখুন: =100 qar লিখলে টাকা ও ডলারে, =100qar to bdt বা =1000 টাকা in QAR লিখলে যেটা চান। রিয়াল, ডলার, দিরহাম, দিনার, রিংগিত, ইউরো, পাউন্ড, রুপিসহ ১২টি মুদ্রা। হার ৬ ঘণ্টায় একবার আসে, ইন্টারনেট না থাকলে শেষ হার আর তার তারিখ দেখায়।",
                "Start with = and an amount with a currency: =100 qar gives taka and dollars, =100qar to bdt or =1000 taka in QAR gives the one you name. 12 currencies incl. riyal, dollar, dirham, dinar, ringgit, euro, pound, rupee. Rates refresh every 6 hours; offline the last rates and their date are shown."),
            "=100 qar", "currency exchange rate convert qar bdt usd sar riyal dollar taka মুদ্রা টাকা রিয়াল ডলার হার রূপান্তর"),
        Smart("emoji", "smile", L("ইমোজি সাজেশন", "Emoji suggestions"), L("খুশি লিখলে বারে 😊", "happy offers 😊"),
            L("খুশি, ভালোবাসা, ঈদ, হাসি, ধন্যবাদ, অভিনন্দনের মতো প্রায় ৪০০ বাংলা ও ইংরেজি শব্দে (খুশিতে, ঈদের মতো রূপেও) বারের শেষে ইমোজি আসে, চাপলে শব্দের পরে বসে। ইন্টারনেট লাগে না।",
                "About 400 Bangla and English words such as খুশি, ঈদ, ধন্যবাদ, happy or thanks (also খুশিতে, ঈদের, smiling) offer an emoji at the end of the bar; a tap puts it after the word. Works offline."),
            "khushi", "emoji suggestion word smiley ইমোজি সাজেশন খুশি ঈদ"),
        Smart("words", "book", L("টাকা কথায়", "Amount in words"), L("=1250000 লিখলে কথায় টাকা", "=1250000 in Bangla words"),
            L("=1250000 লিখলে «বারো লক্ষ পঞ্চাশ হাজার টাকা মাত্র» আসে, চেক বা রসিদের জন্য।", "=1250000 gives «বারো লক্ষ পঞ্চাশ হাজার টাকা মাত্র», for cheques and receipts."),
            "=1250000", "amount words money taka টাকা কথায়"),
        Smart("date", "info", L("আজকের তারিখ", "Today's date"), L("@today, @hijri, @time", "@today, @hijri, @time"),
            L("", ""), "@today", "date today hijri time bongabdo তারিখ আজ হিজরি বঙ্গাব্দ সময়"),
        Smart("snip", "pen", L("শর্টকাট", "Shortcuts"), L("!salam লিখলে পুরো সালাম", "!salam expands"),
            L("! দিয়ে শর্টকাট লিখুন: !salam লিখলে «আসসালামু আলাইকুম»। সেটিংসের «নিজের শর্টকাট» পাতায় নিজেরটা বানান।",
                "Type ! and a shortcut: !salam gives «আসসালামু আলাইকুম». Make your own on the «My shortcuts» page in Settings."),
            "!salam", "shortcut snippet salam text expansion শর্টকাট সালাম"),
        Smart("me", "info", L("আমার তথ্য", "My details"), L("@email লিখলে নিজের ইমেইল", "@email types your email"),
            L("সেটিংস › «আমার তথ্য» পাতায় নাম, ফোন, ইমেইল আর ঠিকানা দিন, যতগুলো খুশি (বাড়ি / অফিস)। লেখার সময় প্রথম ২টি অক্ষর বা সংখ্যা মিললেই উপরের বারে চিপ আসে; @name, @phone, @email বা @addr লিখলেও আসে। টুলবারের «আমার তথ্য» টুলে সব একসাথে। ফোনেই তালাবদ্ধ থাকে; পাসওয়ার্ডের ঘরে ও প্রাইভেট মোডে দেখায় না।",
                "Add names, phones, e-mails and addresses on Settings › «My details», as many as you like (home / office). Two matching letters or digits bring a chip to the bar while you type; @name, @phone, @email or @addr do too. The «My details» toolbar tool lists them all. Locked on the phone; never shown in password fields or private mode."),
            "@email", "profile my details name phone email address quick insert আমার তথ্য নাম ফোন ইমেইল ঠিকানা"),
        Smart("snipword", "pen", L("! ছাড়া শর্টকাট", "Shortcuts without !"), L("addr লিখলেই পুরো ঠিকানা", "addr offers the full text"),
            L("নিজের বানানো শর্টকাট সাধারণ শব্দের মতো লিখলেও তার পুরো লেখা উপরের বারে প্রথমে আসে, চাপলে বসে। সেটিংসের «নিজের শর্টকাট» পাতায় চালু বা বন্ধ।",
                "Type one of your own shortcuts like a normal word and its full text shows first in the bar; tap to use it. On or off on the «My shortcuts» page."),
            "addr", "shortcut snippet expand without exclamation শর্টকাট ঠিকানা"),
        Smart("otp", "shield", L("OTP কোড", "OTP codes"), L("কপি করা কোড এক ট্যাপে", "A copied code in one tap"),
            L("মেসেজ থেকে কোড কপি করলে ২ মিনিটের মধ্যে কোডটা উপরের বারে আসে, এক ট্যাপে বসে।", "Copy a code from a message and for 2 minutes it shows in the bar; one tap types it."),
            "", "otp code sms verification কোড ওটিপি"),
        Smart("num", "keyboard", L("সংখ্যার ঘর", "Number fields"), L("ফোন নম্বরের ঘরে বড় নম্বর প্যাড", "A big number pad"),
            L("ফোন নম্বর বা সংখ্যার ঘরে বড় নম্বর প্যাড আসে, সব সময় ইংরেজি সংখ্যায় লেখে, কারণ অ্যাপগুলো সেখানে বাংলা সংখ্যা নেয় না।",
                "Phone and number fields get a big number pad that always types English digits, which those fields expect."),
            "", "number phone field numpad digits সংখ্যা ফোন নম্বর প্যাড"))

    /** Things that live in the app pages rather than on the keyboard (search and «সব ফিচার» only). */
    private val look = listOf(
        TourItem("theme", 3, "palette", L("থিম ও নিজের ছবি", "Themes & your photo"), L("থিম পাতায় রং বা নিজের ছবি", "Colours or a photo on the Themes tab"),
            L("থিম পাতায় একুশে, বিজয়, বৈশাখ, ঈদের মতো থিম বাছুন, বা «নিজের ছবি ও রং» থেকে কিবোর্ডের পেছনে নিজের ছবি বসান।", "Pick a theme on the Themes tab, or put your own photo behind the keys from «Your own photo & colours»."),
            "theme photo picture color colour background থিম ছবি রং", "page:themes"),
        TourItem("layouts", 3, "keyboard", L("লেআউট বাছাই", "Choose layouts"), L("ফনেটিক, প্রভাত, বিজয় ও আরও", "Phonetic, Probhat, Bijoy and more"),
            L("লেআউট পাতায় যেগুলো চালু রাখবেন, ভাষার কী চাপলে সেগুলো পালাক্রমে আসবে: ফনেটিক, প্রভাত, ইউনিজয়, বিজয়, জাতীয়, অভ্র ইজি, English।", "The layouts you turn on rotate on the language key: Phonetic, Probhat, Unijoy, Bijoy, National, Avro Easy, English."),
            "layout probhat bijoy unijoy avro national লেআউট প্রভাত বিজয় ইউনিজয় অভ্র জাতীয়", "page:layouts"),
        TourItem("hand", 3, "pen", L("হাতে লেখা", "Handwriting"), L("আঙুলে অক্ষর আঁকুন", "Draw letters with a finger"),
            L("লেআউট পাতায় «হাতে লেখা» চালু করে ভাষার কী দিয়ে আনুন, তারপর আঙুলে অক্ষর আঁকুন। লেখা চিনতে ইন্টারনেট লাগে।", "Turn on «Handwriting» on the Layouts tab, reach it with the language key and draw letters. Recognition needs internet."),
            "handwriting draw write হাতে লেখা আঁকা", "page:layouts"),
        TourItem("gap", 3, "layout", L("উচ্চতা ও কী-এর ফাঁক", "Height & key spacing"), L("থিম পাতায় মাপ মিলিয়ে নিন", "Adjust on the Themes tab"),
            L("থিম পাতার নিচে কিবোর্ডের উচ্চতা (৮০ থেকে ১৩০%, সাথে সাথে ছবিতে দেখায়), অক্ষরের আকার, কী-এর কোণ আর পাশাপাশি ও উপর-নিচের ফাঁক বদলান।", "At the bottom of the Themes tab: keyboard height (80 to 130 %, with a live preview), letter size, key corners and the gaps between keys."),
            "height size gap spacing key corner উচ্চতা ফাঁক আকার", "page:themes"),
        TourItem("rows", 3, "smile", L("ইমোজি ও সংখ্যার সারি", "Emoji & number rows"), L("বেশি ব্যবহৃত ইমোজি উপরে", "Your most-used emoji on top"),
            L("ইমোজি সারি চালু করলে বেশি ব্যবহার করা ইমোজি কিবোর্ডের উপরে থাকে; সংখ্যার সারি দিলে উপরে আলাদা সংখ্যার সারি।", "The emoji row keeps your most-used emoji above the keys; the number row adds a row of digits."),
            "emoji row number row ইমোজি সারি সংখ্যার সারি", "page:themes"),
        TourItem("float", 3, "hand", L("ভাসমান কিবোর্ড", "Floating keyboard"), L("ছোট কিবোর্ড, যেখানে খুশি সরান", "A small keyboard you can move"),
            L("এক হাতের পাশের বোতাম বা «উচ্চতা ও এক হাতের মোড» পাতা থেকে চালু করুন, উপরের দাগ ধরে টেনে সরান।", "Turn it on from the one-handed side button or the «Height & one-handed mode» page; drag its top handle."),
            "floating float move small ভাসমান", "page:layout"),
        TourItem("fancy", 3, "pen", L("ফ্যান্সি অক্ষর", "Fancy letters"), L("সেটিংস › টাইপিং, «বন্ধ» দিয়ে বন্ধ", "Settings › Typing, «Off» turns it off"),
            L("ইংরেজি লেআউটে সাজেশন Bold বা Script স্টাইলে বসাতে «টাইপিং ও সাজেশন» পাতায় স্টাইল বাছুন; সাধারণ অক্ষরে ফিরতে «বন্ধ» চাপুন।", "Pick a style on the «Typing & suggestions» page to type English suggestions in Bold or Script style; «Off» goes back to normal letters."),
            "fancy font style bold italic script off ফ্যান্সি ফন্ট স্টাইল বন্ধ", "page:sub:typing"),
        TourItem("vocab", 3, "mic", L("ভয়েসে নিজের শব্দ", "Your words in voice"), L("নাম আর ব্র্যান্ড ঠিক বানানে", "Names and brands spelled right"),
            L("ভয়েস পাতায় «আমার শব্দ»-এ নাম বা শব্দ যোগ করুন, ভয়েস যেভাবে ভুল লেখে সেটাও দিন, তাহলে নিজে ঠিক হবে। ChatGPT ইংরেজি বানানে না বাংলা হরফে, সেটাও সেখানে বাছুন।", "Add names or words under «My words» on the Voice page, with how voice mishears them, and they get fixed. Choose English spelling or Bangla script for names like ChatGPT there too."),
            "voice vocabulary custom words brand chatgpt gemini claude spelling ভয়েস শব্দ নাম ব্র্যান্ড বানান", "page:sub:voice"),
        // v3.21
        TourItem("rewrite", 0, "sparkle", L("এআই রিরাইট", "AI rewrite"), L("অনুবাদ বোতাম, তারপর «রিরাইট»", "Translate button, then «Rewrite»"),
            L("লেখা সিলেক্ট করুন বা লিখে টুলবারের অনুবাদ বোতাম চাপুন, তারপর «রিরাইট»। ভদ্র, ছোট, ফরমাল, বন্ধুসুলভ, বানান ঠিক বা English polish বাছুন; এআই-এর লেখা আগে দেখায়, «বসান» চাপলে বদলায়, «বাতিল» চাপলে কিছু বদলায় না। ইন্টারনেট লাগে; পাসওয়ার্ডের ঘরে আর প্রাইভেট মোডে বন্ধ।",
                "Select or type text, tap the toolbar's translate button, then «Rewrite». Pick polite, shorter, formal, friendly, fix spelling or English polish; the AI text shows first, «Insert» replaces, «Cancel» changes nothing. Needs internet; off in password fields and private mode."),
            "rewrite ai polite short formal friendly grammar spelling english polish groq রিরাইট এআই ভদ্র ছোট ফরমাল বন্ধুসুলভ বানান", "tool:3"),
        TourItem("offvoice", 0, "mic", L("অফলাইন বাংলা ভয়েস", "Offline Bangla voice"), L("ফোনের অফলাইন প্যাক থাকলে", "With the phone's offline pack"),
            L("ফোনে Google-এর বাংলা অফলাইন ভয়েস প্যাক নামানো থাকলে ভয়েস টাইপিং ইন্টারনেট ছাড়াই ফোনের ভেতরে চলে। ভয়েস পাতায় দেখুন প্যাক আছে কিনা, না থাকলে সেখান থেকেই নামান।",
                "With Google's Bangla offline voice pack on the phone, voice typing runs on the phone without internet. The Voice page shows whether it's there and downloads it if not."),
            "offline voice bangla pack download on-device speech অফলাইন ভয়েস প্যাক নামান", "page:sub:voice"),
        TourItem("cursorbar", 1, "keyboard", L("কার্সর ও এডিট", "Cursor & edit"), L("স্পেস চেপে ধরে «কার্সর ও এডিট»", "Long-press space, «Cursor & edit»"),
            L("স্পেস চেপে ধরুন, উপরের বারে «কার্সর ও এডিট» চাপুন। তীর চেপে ধরলে কার্সর বারবার সরে; শুরু, শেষ, শব্দ বা সব বাছাই, কপি, কাট, পেস্ট, আনডু, রিডু আর মুছুন। «বাছাই» চালু রাখলে তীরগুলো লেখা সিলেক্ট করে।",
                "Long-press space and tap «Cursor & edit» in the bar. Hold an arrow to keep moving; start, end, select word or all, copy, cut, paste, undo, redo and delete. With «Select» on, the arrows select text."),
            "cursor edit arrows select copy cut paste undo redo home end কার্সর এডিট তীর কপি কাট পেস্ট আনডু রিডু বাছাই", "gest:1"),
        TourItem("split", 3, "layout", L("উচ্চতা ও ভাগ করা কিবোর্ড", "Height & split keyboard"), L("৮০ থেকে ১৩০%, চওড়া স্ক্রিনে দুই ভাগ", "80 to 130 %, two halves on wide screens"),
            L("থিম পাতায় উচ্চতার স্লাইডার টানলে নিচের ছবিতে সাথে সাথে দেখায়। ট্যাবলেটে বা ফোন আড়াআড়ি রাখলে কিবোর্ড দুই ভাগ হয়, দরকার না হলে «চওড়া স্ক্রিনে ভাগ করা কিবোর্ড» বন্ধ করুন।",
                "Drag the height slider on the Themes tab and the picture below follows live. On tablets or a sideways phone the keyboard splits in two; turn off «Split keyboard on wide screens» if you don't want it."),
            "height split tablet landscape wide preview উচ্চতা ভাগ ট্যাবলেট আড়াআড়ি", "page:themes"),
        TourItem("private", 4, "shield", L("প্রাইভেট মোড", "Private mode"), L("কিছু শেখে না, কিছু বাইরে যায় না", "Learns nothing, sends nothing"),
            L("পাসওয়ার্ডের ঘরে আর শেখা বারণ করা ঘরে নিজে চালু হয়, বা স্পেস চেপে ধরে «প্রাইভেট মোড» চাপুন। তখন কিছু শেখে না, ক্লিপবোর্ড সেভ হয় না, এআই, অনুবাদ, অনলাইন ভয়েস বা মুদ্রার হার আনতে কিছুই বাইরে যায় না। লোগোর কোণে ছোট তালা দেখায়।",
                "Turns on by itself in password fields and fields that ask not to be learned from, or long-press space and tap «Private mode». Then nothing is learned, no clipboard is saved and nothing goes out for AI, translation, online voice or currency rates. A small lock shows on the logo."),
            "private incognito password lock privacy প্রাইভেট ইনকগনিটো তালা পাসওয়ার্ড গোপন", "page:sub:privacy"),
        TourItem("backup", 4, "backup", L("ব্যাকআপ ও রিস্টোর", "Backup & restore"), L("সব এক .matraki ফাইলে", "Everything in one .matraki file"),
            L("সেটিংস, থিম, শর্টকাট, «আমার তথ্য», শেখা শব্দ আর এআই-এর শেখা এক ফাইলে সেভ করুন, নতুন ফোনে রিস্টোর করুন। কোনো অনুমতি লাগে না; রিস্টোরে «মিলিয়ে নিন» বা «পুরোটা বদলান» বাছুন। Groq কী শুধু আপনি টিক দিলে যায়।",
                "Save settings, theme, shortcuts, «My details», learned words and AI learning in one file and restore it on a new phone. No permission needed; on restore choose «Merge» or «Replace all». The Groq key goes in only if you tick it."),
            "backup restore export import file new phone ব্যাকআপ রিস্টোর ফাইল নতুন ফোন", "page:sub:backup"))

    /** The date tip, worked out now (never a fixed date). */
    fun dateHow(en: Boolean, cal: java.util.Calendar = java.util.Calendar.getInstance()): String {
        val d = SmartTools.banglaDate(cal)
        return if (en) "@today gives today's date in Bangla, now «$d», with the Bangla (বঙ্গাব্দ) and Hijri dates. @hijri gives only Hijri, @time the time."
        else "@today লিখলে আজকের তারিখ আসে, এখন «$d», সাথে বঙ্গাব্দ আর হিজরি। @hijri লিখলে শুধু হিজরি, @time লিখলে এখনকার সময়।"
    }

    fun smartHow(i: Int, en: Boolean) = if (smart[i].id == "date") dateHow(en) else smart[i].how.of(en)

    /** What the suggestion bar shows for a smart example (computed with the keyboard's own SmartTools). */
    fun smartDemo(i: Int): List<String> = when (smart[i].id) {
        "sugg" -> listOf("আমি", "আমার", "আমরা")
        "auto" -> listOf("receive", "recieve", "received")
        "calc", "words", "date", "snip" -> {
            val l = SmartTools.smart(smart[i].token, true, emptyList())
            when (smart[i].id) {
                "words" -> (l.filter { it.endsWith("মাত্র") } + l.filter { it.any { c -> c in '০'..'৯' } }).take(2)
                "date" -> l.take(2)
                else -> l.take(3)
            }
        }
        "otp" -> listOf("482913")
        // illustrative rates (the real ones come from open.er-api.com)
        "currency" -> SmartTools.smart("=100 qar", true, emptyList(), emptyMap(), Currency.Rates(mapOf("USD" to 1.0, "QAR" to 3.64, "BDT" to 122.0), System.currentTimeMillis())).take(2)
        "emoji" -> listOf("খুশি", "খুশির", "😊")
        "me" -> listOf("name@gmail.com")
        "snipword" -> listOf("বাসা ১২, রোড ৫, ঢাকা", "addr")
        else -> emptyList()
    }

    val items: List<TourItem> by lazy {
        val l = ArrayList<TourItem>()
        tools.forEachIndexed { i, t -> l.add(TourItem("tool_" + t.id, 0, t.icon, t.title, L("টুলবারের ${t.label.bn} বোতাম", "The toolbar's ${t.label.en} button"), t.body, t.keys, "tool:$i")) }
        gestures.forEachIndexed { i, g -> l.add(TourItem("gest_" + g.kind, 1, gestIcon(g.kind), g.title, g.sub, g.how, g.keys, "gest:$i")) }
        smart.forEachIndexed { i, s -> l.add(TourItem("smart_" + s.id, 2, s.icon, s.title, s.sub, s.how, s.keys + " " + s.token, "smart:$i")) }
        l.addAll(look); l
    }
    private fun gestIcon(k: String) = when (k) { "glide" -> "glide"; "lang" -> "globe"; "del" -> "back"; else -> "keyboard" }

    fun howOf(it: TourItem, en: Boolean): String = if (it.id == "smart_date") dateHow(en) else it.how.of(en)

    /** Case-insensitive match over the title, short line, the tip and the keywords (Bangla and English). */
    fun search(q: String, en: Boolean): List<TourItem> {
        val terms = q.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        return items.filter { i ->
            val hay = (i.title.bn + " " + i.title.en + " " + i.sub.bn + " " + i.sub.en + " " + howOf(i, false) + " " + howOf(i, true) + " " + i.keys).lowercase()
            terms.all { hay.contains(it) }
        }.sortedBy { i -> if (i.title.of(en).lowercase().contains(terms[0])) 0 else 1 }
    }

    fun num(n: Int, en: Boolean) = if (en) n.toString() else SmartTools.bnDigits(n.toString())

    // ------------------------------------------------------------------ drawing helpers (dp units)
    private fun gradH(l: Float, r: Float, c: IntArray) = Grad(l, 0f, r, 0f, c, null)
    fun pulse(time: Float, period: Float = 1.8f): Float { val t = (time % period + period) % period; return t / period }

    fun card(p: LuxPen, c: TourPal, l: Float, t: Float, r: Float, b: Float, rad: Float = 20f) {
        if (!c.dark) Lux.shadow(p, l, t, r, b, rad, 0x1A6B4E1E, 10f, 4f)
        p.rrect(l, t, r, b, rad, c.card)
        p.strokeRRect(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f, rad, 1f, c.line)
    }

    fun goldFill(p: LuxPen, c: TourPal, l: Float, t: Float, r: Float, b: Float, rad: Float) {
        p.gradRRect(l, t, r, b, rad, Grad(l, t, r, b, c.gold, null))
        p.gradRRect(l + 1f, t + 1f, r - 1f, t + (b - t) * 0.5f, rad, Grad(0f, t, 0f, t + (b - t) * 0.5f, intArrayOf(0x40FFFFFF, 0x00FFFFFF), null))
    }

    fun badge(p: LuxPen, c: TourPal, cx: Float, cy: Float, r: Float, s: String) {
        p.circle(cx, cy + 0.8f, r + 1.6f, 0x223A2A10)
        p.circle(cx, cy, r + 1.4f, c.card)
        p.gradCircle(cx, cy, r, Grad(cx - r, cy - r, cx + r, cy + r, c.gold, null))
        p.text(s, cx, cy + r * 0.42f, r * 1.2f, true, c.onGold, 1)
    }

    /** A pulsing gold ring around a hotspot; [ph] 0..1. */
    fun hotRing(p: LuxPen, c: TourPal, cx: Float, cy: Float, r: Float, ph: Float, strong: Float = 1f) {
        val g = c.gold[1]
        p.circle(cx, cy, r, Lux.a(g, (60 * strong).toInt()))
        p.ring(cx, cy, r, 1.4f, Lux.a(c.gold[0], (190 * strong).toInt()))
        val rr = r + 9f * ph
        p.ring(cx, cy, rr, 1.6f, Lux.a(c.gold[0], ((1f - ph) * 170 * strong).toInt()))
    }

    fun pill(p: LuxPen, c: TourPal, l: Float, t: Float, r: Float, b: Float, s: String, size: Float, on: Boolean, bold: Boolean = true) {
        val rad = (b - t) / 2f
        if (on) goldFill(p, c, l, t, r, b, rad) else { p.rrect(l, t, r, b, rad, c.card); p.strokeRRect(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f, rad, 1f, c.line) }
        p.text(s, (l + r) / 2f, (t + b) / 2f + size * 0.36f, size, bold, if (on) c.onGold else c.ink, 1)
    }

    fun softPill(p: LuxPen, c: TourPal, l: Float, t: Float, r: Float, b: Float, s: String, size: Float) {
        val rad = (b - t) / 2f
        p.rrect(l, t, r, b, rad, c.soft); p.strokeRRect(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f, rad, 1f, Lux.a(c.gold[0], 90))
        p.text(s, (l + r) / 2f, (t + b) / 2f + size * 0.36f, size, true, c.goldText, 1)
    }

    fun goldButton(p: LuxPen, c: TourPal, l: Float, t: Float, r: Float, b: Float, s: String, size: Float, arrow: Boolean) {
        val rad = (b - t) / 2f
        if (!c.dark) Lux.shadow(p, l, t, r, b, rad, 0x408A6420, 10f, 4f)
        goldFill(p, c, l, t, r, b, rad)
        val tw = p.measure(s, size, true); val aw = if (arrow) 24f else 0f
        val x = (l + r) / 2f - (tw + aw) / 2f; val cy = (t + b) / 2f
        p.text(s, x, cy + size * 0.36f, size, true, c.onGold, 0)
        if (arrow) Lux.arrow(p, x + tw + 9f, x + tw + aw, cy, 1.7f, 5f, c.onGold)
    }

    fun wellIcon(p: LuxPen, c: TourPal, cx: Float, cy: Float, s: Float, icon: String, gold: Boolean = false) {
        val h = s / 2f
        if (gold) goldFill(p, c, cx - h, cy - h, cx + h, cy + h, s * 0.28f)
        else { p.rrect(cx - h, cy - h, cx + h, cy + h, s * 0.28f, c.soft); p.strokeRRect(cx - h + 0.5f, cy - h + 0.5f, cx + h - 0.5f, cy + h - 0.5f, s * 0.28f, 1f, Lux.a(c.gold[0], 70)) }
        icon(p, icon, cx, cy, s * 0.52f, if (gold) c.onGold else c.goldText, 1.8f)
    }

    fun headline(p: LuxPen, c: TourPal, x: Float, y: Float, w: Float, l1: String, l2: String): Float {
        var size = 36f
        for (s in listOf(l1, l2)) { val m = p.measure(s, size, true); if (m > w) size *= w / m }
        p.text(l1, x, y + size, size, true, c.ink, 0)
        val w2 = p.measure(l2, size, true)
        p.gradText(l2, x, y + size * 2.12f, size, true, 0, Grad(x, 0f, x + w2, 0f, if (c.dark) intArrayOf(c.goldText, c.goldText) else Lux.GOLD_HEAD, null))
        val hy = y + size * 2.12f + 16f
        Lux.hair(p, x, x + 64f, hy, 1.6f, c.gold[0], 230)
        return hy
    }

    fun para(p: LuxPen, s: String, x: Float, y: Float, size: Float, maxW: Float, color: Int, lh: Float = 1.5f, bold: Boolean = false): Float {
        var yy = y
        for (ln in wrap(p, s, size, maxW, bold)) { p.text(ln, x, yy + size, size, bold, color, 0); yy += size * lh }
        return yy
    }

    fun wrap(p: LuxPen, s: String, size: Float, maxW: Float, bold: Boolean = false): List<String> {
        val out = ArrayList<String>(); var cur = ""
        for (word in s.split(' ')) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (p.measure(t, size, bold) <= maxW || cur.isEmpty()) cur = t else { out.add(cur); cur = word }
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    fun ellipsize(p: LuxPen, s: String, size: Float, maxW: Float, bold: Boolean = false): String {
        if (p.measure(s, size, bold) <= maxW) return s
        var t = s
        while (t.length > 1 && p.measure("$t…", size, bold) > maxW) t = t.dropLast(1)
        return t.trimEnd() + "…"
    }

    /** Line icons: [Lux.icon] plus the toolbar's own (emoji, clipboard, translate, one hand) and key glyphs. */
    fun icon(p: LuxPen, id: String, cx: Float, cy: Float, s: Float, color: Int, weight: Float = 1.8f) {
        val u = s / 24f; val w = weight * u
        fun X(v: Float) = cx + (v - 12f) * u
        fun Y(v: Float) = cy + (v - 12f) * u
        fun pl(vararg v: Float, closed: Boolean = false) { p.poly(FloatArray(v.size) { if (it % 2 == 0) X(v[it]) else Y(v[it]) }, closed, false, w, color) }
        fun ln(a: Float, b: Float, c: Float, e: Float) = p.line(X(a), Y(b), X(c), Y(e), w, color)
        fun rr(l: Float, t: Float, r: Float, b: Float, rad: Float) = p.strokeRRect(X(l), Y(t), X(r), Y(b), rad * u, w, color)
        fun arc(x: Float, y: Float, r: Float, st: Float, sw: Float) = p.arc(X(x), Y(y), r * u, st, sw, w, color)
        when (id) {
            "smile" -> { p.ring(cx, cy, 9.5f * u, w, color); p.circle(X(9f), Y(9.8f), 1.25f * u, color); p.circle(X(15f), Y(9.8f), 1.25f * u, color); arc(12f, 12.2f, 4.8f, 25f, 130f) }
            "clip" -> { rr(5.5f, 4.5f, 18.5f, 21f, 2.2f); rr(9f, 2.5f, 15f, 6.5f, 1.3f); ln(8.8f, 11f, 15.2f, 11f); ln(8.8f, 15f, 13.5f, 15f) }
            "translate" -> { ln(5f, 8f, 11f, 14f); pl(4f, 14f, 10f, 8f, 12f, 5f); ln(2f, 5f, 14f, 5f); ln(7f, 2f, 8f, 2f); pl(22f, 22f, 17f, 12f, 12f, 22f); ln(14f, 18f, 20f, 18f) }
            "hand" -> {
                ln(6f, 14.5f, 6f, 7f); arc(8f, 7f, 2f, 180f, 180f); ln(10f, 7f, 10f, 10.5f)
                ln(10f, 7f, 10f, 5f); arc(12f, 5f, 2f, 180f, 180f); ln(14f, 5f, 14f, 10f)
                ln(14f, 7f, 14f, 6.5f); arc(16f, 6.5f, 2f, 180f, 180f); ln(18f, 6.5f, 18f, 11f)
                ln(18f, 9f, 18f, 8.5f); arc(20f, 8.5f, 2f, 180f, 180f); ln(22f, 8.5f, 22f, 14f)
                arc(14f, 14f, 8f, 0f, 90f); pl(14f, 22f, 12f, 22f, 9f, 21.4f, 6.4f, 19.8f, 2.8f, 16.2f, 2.6f, 14.4f, 3.8f, 13.4f, 5.2f, 13.6f, 7f, 15.4f)
            }
            "del" -> { pl(8f, 5f, 21f, 5f, 21f, 19f, 8f, 19f, 2.5f, 12f, closed = true); ln(11.5f, 9.5f, 16.5f, 14.5f); ln(16.5f, 9.5f, 11.5f, 14.5f) }
            "enter" -> { pl(19f, 5f, 19f, 13f, 5f, 13f); pl(9f, 9f, 5f, 13f, 9f, 17f) }
            "shift" -> pl(12f, 4f, 20f, 12.5f, 15.5f, 12.5f, 15.5f, 19.5f, 8.5f, 19.5f, 8.5f, 12.5f, 4f, 12.5f, closed = true)
            "copy" -> { rr(8f, 8f, 20f, 20f, 2f); pl(16f, 8f, 16f, 4f, 4f, 4f, 4f, 16f, 8f, 16f) }
            else -> Lux.icon(p, id, cx, cy, s, color, weight)
        }
    }

    // ------------------------------------------------------------------ the drawn keyboard
    class KeyBox(val key: Key, val name: String, val l: Float, val t: Float, val r: Float, val b: Float) {
        val cx get() = (l + r) / 2f; val cy get() = (t + b) / 2f
    }
    class KbGeo(val l: Float, val t: Float, val r: Float, val b: Float, val barB: Float, val keys: List<KeyBox>, val tools: List<FloatArray>, val kh: Float) {
        fun key(n: String) = keys.first { it.name == n }
    }

    private fun keyName(k: Key) = when (k.type) {
        KType.SHIFT -> "shift"; KType.DELETE -> "del"; KType.ENTER -> "enter"; KType.SPACE -> "space"; KType.LANG -> "lang"
        KType.SYMBOLS -> "sym"; KType.PUNCT -> "punct"; KType.ALPHA -> "abc"; else -> k.label
    }

    /** Key rectangles for [rows] (the keyboard's own Layouts rows) in a keyboard [w] dp wide at (x, y). */
    fun kbGeo(x: Float, y: Float, w: Float, rows: List<List<Key>>, bar: Boolean = true, numpad: Boolean = false): KbGeo {
        val kh = if (numpad) w * 0.13f else w * 0.118f
        val g = w * 0.0075f
        val barH = if (bar) w * 0.112f else 0f
        val pad = w * 0.014f
        val inner = w - pad * 2
        val out = ArrayList<KeyBox>()
        var yy = y + barH + g * 1.6f
        for (row in rows) {
            val sum = row.sumOf { it.weight.toDouble() }.toFloat()
            val unit = inner / max(if (numpad) sum else 10f, sum)
            var xx = x + pad + (inner - unit * sum) / 2f
            for (k in row) {
                val kw = unit * k.weight
                out.add(KeyBox(k, keyName(k), xx + g, yy, xx + kw - g, yy + kh))
                xx += kw
            }
            yy += kh + g * 2.2f
        }
        val tools = ArrayList<FloatArray>()
        if (bar) {
            val span = (w * 0.975f - w * 0.14f) / 6f
            for (i in 0 until 6) tools.add(floatArrayOf(x + w * 0.14f + span * (i + 0.5f), y + barH / 2f + 1f))
        }
        return KbGeo(x, y, x + w, yy + g * 0.8f, y + barH, out, tools, kh)
    }

    /**
     * Draws the keyboard. [bar]: 0 toolbar (logo + the 6 tools), 1 suggestions ([sugg], [suggSel] dark), 2 empty bar.
     * [lit] key names drawn gold; [langLabel] the language key's text; [press] a key name drawn pressed.
     */
    fun drawKb(p: LuxPen, c: TourPal, g: KbGeo, bar: Int, sugg: List<String> = emptyList(), suggSel: Int = 0, lit: Set<String> = emptySet(),
               langLabel: String = Mode.PHONETIC.short, press: String? = null, toolHl: Int = -1, suggIcon: Boolean = false) {
        val w = g.r - g.l
        p.rrect(g.l, g.t, g.r, g.b, w * 0.035f, c.kbBg)
        val cy = (g.t + g.barB) / 2f + 1f
        val bh = g.barB - g.t
        when (bar) {
            0 -> {
                val ls = bh * 0.64f
                p.logo(g.l + w * 0.068f - ls / 2f, cy - ls / 2f, ls)
                g.tools.forEachIndexed { i, xy ->
                    if (i == toolHl) { p.circle(xy[0], xy[1], bh * 0.42f, c.soft); p.ring(xy[0], xy[1], bh * 0.42f, 1.3f, c.gold[0]) }
                    icon(p, tools[i].icon, xy[0], xy[1], bh * 0.5f, c.keyInk, 1.75f)
                }
            }
            1 -> {
                val third = w / sugg.size.coerceIn(1, 3)
                sugg.take(3).forEachIndexed { i, s0 ->
                    val sx = g.l + third * (i + 0.5f)
                    var size = bh * 0.42f
                    val s = ellipsize(p, s0, size, third - 14f, i == suggSel)
                    if (i == suggSel) {
                        val tw = p.measure(s, size, true) + (if (suggIcon) 18f else 0f)
                        val bw = min(third - 6f, max(tw + 26f, third * 0.6f))
                        p.rrect(sx - bw / 2f, cy - bh * 0.34f, sx + bw / 2f, cy + bh * 0.34f, bh * 0.34f, c.dkey)
                        if (suggIcon) { icon(p, "clip", sx - tw / 2f + 6f, cy, 14f, c.dkeyText, 1.8f); p.text(s, sx + 9f, cy + size * 0.36f, size, true, c.dkeyText, 1) }
                        else p.text(s, sx, cy + size * 0.36f, size, true, c.dkeyText, 1)
                    } else { size *= 0.96f; p.text(s, sx, cy + size * 0.36f, size, false, c.keyInk, 1) }
                    if (i > 0) p.line(g.l + third * i, cy - bh * 0.22f, g.l + third * i, cy + bh * 0.22f, 1f, Lux.a(c.ink, 30))
                }
            }
        }
        val kh = g.kh
        for (k in g.keys) {
            val rad = min(kh * 0.2f, (k.r - k.l) * 0.22f)
            val type = k.key.type
            val fill = when (type) {
                KType.CHAR -> c.key; KType.SPACE -> c.key; KType.ENTER -> c.dkey; else -> c.fkey
            }
            p.rrect(k.l, k.t + 1.2f, k.r, k.b + 1.2f, rad, c.keyEdge)
            val hi = k.name in lit
            when {
                type == KType.LANG -> goldFill(p, c, k.l, k.t, k.r, k.b, rad)
                hi -> goldFill(p, c, k.l, k.t, k.r, k.b, rad)
                k.name == press -> { p.rrect(k.l, k.t, k.r, k.b, rad, c.soft); p.strokeRRect(k.l, k.t, k.r, k.b, rad, 1.4f, c.gold[0]) }
                else -> p.rrect(k.l, k.t, k.r, k.b, rad, fill)
            }
            val kcx = k.cx; val kcy = k.cy
            when (type) {
                KType.SHIFT -> icon(p, "shift", kcx, kcy, kh * 0.46f, c.keyInk, 1.6f)
                KType.DELETE -> icon(p, "del", kcx, kcy, kh * 0.5f, c.keyInk, 1.6f)
                KType.ENTER -> icon(p, "enter", kcx, kcy, kh * 0.48f, c.dkeyText, 1.9f)
                KType.LANG -> {
                    val s = langLabel; val size = if (s.length > 4) kh * 0.27f else kh * 0.3f
                    val tw = p.measure(s, size, true); val gs = kh * 0.3f
                    if (gs + 3f + tw <= k.r - k.l - 6f) {
                        val sx = kcx - (gs + 3f + tw) / 2f
                        icon(p, "globe", sx + gs / 2f, kcy, gs, c.onGold, 1.9f)
                        p.text(s, sx + gs + 3f, kcy + size * 0.36f, size, true, c.onGold, 0)
                    } else {
                        val fit = min(size * 0.9f, size * (k.r - k.l - 8f) / max(1f, tw))
                        icon(p, "globe", kcx, kcy - kh * 0.17f, gs * 0.9f, c.onGold, 1.9f)
                        p.text(s, kcx, kcy + kh * 0.3f, fit, true, c.onGold, 1)
                    }
                }
                KType.SPACE -> {
                    val size = kh * 0.3f
                    p.text(k.key.label, kcx, kcy + size * 0.36f, size, false, c.keyMut, 1)
                    p.rrect(kcx - 11f, k.b - 6f, kcx + 11f, k.b - 4.4f, 1f, c.gold[0])
                }
                else -> {
                    val lbl = k.key.label
                    val bangla = lbl.any { it in '\u0980'..'\u09FF' }
                    val size = when { type == KType.SYMBOLS || type == KType.ALPHA -> kh * 0.28f; bangla -> kh * 0.4f; else -> kh * 0.42f }
                    p.text(lbl, kcx, kcy + size * 0.36f, size, hi, if (hi) c.onGold else c.keyInk, 1)
                    val hint = if (type == KType.CHAR && lbl.length == 1 && lbl[0].isLetter()) k.key.hint(false) else null
                    if (hint != null && hint != lbl && hint.any { it in '\u0980'..'\u09FF' }) {
                        val hs = kh * 0.22f
                        p.text(hint, k.r - kh * 0.17f, k.t + kh * 0.29f, hs, false, if (hi) c.onGold else c.keyMut, 1)
                    }
                }
            }
        }
    }

    /** Points of a smooth path through [pts] (Catmull-Rom, [n] samples per segment). */
    fun smooth(pts: List<FloatArray>, n: Int = 8): FloatArray {
        if (pts.size < 2) return FloatArray(0)
        val out = ArrayList<Float>()
        for (i in 0 until pts.size - 1) {
            val p0 = pts[max(0, i - 1)]; val p1 = pts[i]; val p2 = pts[i + 1]; val p3 = pts[min(pts.size - 1, i + 2)]
            for (s in 0 until n) {
                val t = s / n.toFloat(); val t2 = t * t; val t3 = t2 * t
                for (d in 0..1) out.add(0.5f * (2 * p1[d] + (-p0[d] + p2[d]) * t + (2 * p0[d] - 5 * p1[d] + 4 * p2[d] - p3[d]) * t2 + (-p0[d] + 3 * p1[d] - 3 * p2[d] + p3[d]) * t3))
            }
        }
        out.add(pts.last()[0]); out.add(pts.last()[1])
        return out.toFloatArray()
    }

    /** The first [frac] of polyline [xy]; returns the cut polyline. */
    fun cut(xy: FloatArray, frac: Float): FloatArray {
        if (frac >= 1f) return xy
        var total = 0f
        for (i in 2 until xy.size step 2) total += hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1])
        var left = total * frac.coerceAtLeast(0f)
        val out = arrayListOf(xy[0], xy[1])
        var i = 2
        while (i < xy.size) {
            val seg = hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1])
            if (seg >= left) { val k = if (seg == 0f) 0f else left / seg; out.add(xy[i - 2] + (xy[i] - xy[i - 2]) * k); out.add(xy[i - 1] + (xy[i + 1] - xy[i - 1]) * k); break }
            left -= seg; out.add(xy[i]); out.add(xy[i + 1]); i += 2
        }
        return out.toFloatArray()
    }

    /** A gold finger trail: soft wide glow, then the line, with the fingertip at its end. */
    fun trail(p: LuxPen, c: TourPal, xy: FloatArray, alpha: Float = 1f, finger: Boolean = true) {
        if (xy.size < 4) return
        p.poly(xy, false, false, 9f, Lux.a(c.gold[1], (70 * alpha).toInt()))
        p.poly(xy, false, false, 3.2f, Lux.a(c.gold[0], (235 * alpha).toInt()))
        if (finger) {
            val x = xy[xy.size - 2]; val y = xy[xy.size - 1]
            p.glow(x, y, 16f, Lux.a(c.gold[1], (150 * alpha).toInt()))
            p.circle(x, y, 7.5f, Lux.a(c.card, (235 * alpha).toInt())); p.ring(x, y, 7.5f, 1.6f, Lux.a(c.gold[0], (255 * alpha).toInt()))
        }
    }

    fun ripple(p: LuxPen, c: TourPal, x: Float, y: Float, ph: Float) {
        for (k in 0..1) {
            val q = ((ph + k * 0.5f) % 1f)
            p.ring(x, y, 6f + 20f * q, 1.6f, Lux.a(c.gold[0], ((1f - q) * 200).toInt()))
        }
        p.circle(x, y, 6.5f, Lux.a(c.gold[0], 220))
    }

    // ------------------------------------------------------------------ the tour page
    class State {
        var tab = 0
        var gest = -1
        var smart = 0
        /** Seconds since the tab was opened (callout fade-in). */
        var opened = 0f
    }

    private fun tabsBar(p: LuxPen, c: TourPal, x: Float, y: Float, w: Float, sel: Int, en: Boolean, hits: MutableList<TourHit>) {
        p.rrect(x, y, x + w, y + 44f, 22f, c.well); p.strokeRRect(x + 0.5f, y + 0.5f, x + w - 0.5f, y + 43.5f, 22f, 1f, c.line)
        val tw = (w - 8f) / 3f
        for (i in 0 until 3) {
            val bx = x + 4f + i * tw
            if (i == sel) {
                if (!c.dark) Lux.shadow(p, bx, y + 4f, bx + tw, y + 40f, 18f, 0x1F6B4E1E, 6f, 2f)
                p.rrect(bx, y + 4f, bx + tw, y + 40f, 18f, c.card); p.strokeRRect(bx + 0.5f, y + 4.5f, bx + tw - 0.5f, y + 39.5f, 18f, 1.2f, c.gold[1])
            }
            p.text(tabs[i].of(en), bx + tw / 2f, y + 22f + 14.5f * 0.36f, 14.5f, i == sel, if (i == sel) c.ink else c.mut, 1)
            hits.add(TourHit(bx, y, bx + tw, y + 44f, "tab:$i"))
        }
    }

    /** The tour page (headline, tabs, the keyboard stage, the list). Returns the height in dp. */
    fun drawTour(p: LuxPen, c: TourPal, w: Float, st: State, en: Boolean, time: Float, motion: Boolean, hits: MutableList<TourHit>): Float {
        hits.clear()
        val heads = listOf(L("কিবোর্ডটা", "Get to know") to L("চিনে নিন", "the keyboard"), L("আঙুলের", "Finger") to L("ইশারা", "gestures"), L("স্মার্ট", "Smart") to L("লেখা", "typing"))
        val (h1, h2) = heads[st.tab]
        var y = headline(p, c, 4f, 0f, w - 8f, h1.of(en), h2.of(en))
        val subs = listOf(L("সোনালি নম্বরে চাপুন, কোন বোতামে কী হয় দেখাবে।", "Tap a gold number to see what that button does."),
            L("নম্বরে চাপুন, আঙুলের টান কিবোর্ডে দেখাবে।", "Tap a number to watch the gesture on the keyboard."),
            L("লিখতে লিখতেই উপরের বারে কাজের জিনিস আসে। একটা বেছে নিন।", "Useful results appear in the bar as you type. Pick one."))
        y = para(p, subs[st.tab].of(en), 4f, y + 12f, 15f, w - 8f, c.mut, 1.45f)
        y += 14f
        tabsBar(p, c, 0f, y, w, st.tab, en, hits)
        y += 44f
        return when (st.tab) { 0 -> tourTools(p, c, w, y, st, en, time, motion, hits); 1 -> tourGest(p, c, w, y, st, en, time, motion, hits); else -> tourSmart(p, c, w, y, st, en, time, motion, hits) }
    }

    private val phonRows by lazy { Layouts.phonetic() }

    private fun tourTools(p: LuxPen, c: TourPal, w: Float, y0: Float, st: State, en: Boolean, time: Float, motion: Boolean, hits: MutableList<TourHit>): Float {
        val ky = y0 + 22f + 74f
        val g = kbGeo(0f, ky, w, phonRows)
        drawKb(p, c, g, 0)
        // callouts: two staggered rows of labels, a gold line down to each icon
        val rows = floatArrayOf(ky - 72f, ky - 38f)
        val fade = if (motion) (st.opened * 4f).coerceIn(0f, 1f) else 1f
        tools.forEachIndexed { i, t ->
            val (tx, ty) = g.tools[i].let { it[0] to it[1] }
            val a = if (motion) ((st.opened * 3f - i * 0.25f).coerceIn(0f, 1f)) else 1f
            val ly = rows[i % 2] + (1f - a) * 6f
            val lab = t.label.of(en); val size = 12.5f
            val lw = p.measure(lab, size, true) + 18f
            val lx = (tx - lw / 2f).coerceIn(0f, w - lw)
            p.saveAlpha(a * fade)
            p.line(tx, ly + 26f, tx, ty - 17f, 1.2f, Lux.a(c.gold[0], 200))
            if (!c.dark) Lux.shadow(p, lx, ly, lx + lw, ly + 26f, 13f, 0x1A6B4E1E, 5f, 2f)
            p.rrect(lx, ly, lx + lw, ly + 26f, 13f, c.card); p.strokeRRect(lx + 0.5f, ly + 0.5f, lx + lw - 0.5f, ly + 25.5f, 13f, 1.1f, c.gold[1])
            p.text(lab, lx + lw / 2f, ly + 13f + size * 0.36f, size, true, c.ink, 1)
            p.restore()
            hits.add(TourHit(lx, ly, lx + lw, ly + 26f, "spot:$i"))
        }
        tools.indices.forEach { i ->
            val tx = g.tools[i][0]; val ty = g.tools[i][1]
            val ph = if (motion) pulse(time + i * 0.18f) else 0.35f
            hotRing(p, c, tx, ty, 15f, ph)
            badge(p, c, tx + 12f, ty - 12f, 7.5f, num(i + 1, en))
            hits.add(TourHit(tx - 20f, ty - 20f, tx + 20f, ty + 20f, "spot:$i"))
        }
        var y = g.b + 22f
        val note = wrap(p, if (en) "The logo on the left is just the brand mark; it does nothing." else "বাঁয়ের লোগো শুধু পরিচয়, চাপার কিছু নেই", 12.5f, w - 8f)
        note.forEachIndexed { i, ln -> p.text(ln, w / 2f, y + 4f + i * 18f, 12.5f, false, c.mut, 1) }
        y += 22f + (note.size - 1) * 18f
        val cw = (w - 20f) / 3f
        val counts = intArrayOf(tools.size, gestures.size, smart.size)
        val names = listOf(L("টুলবার বোতাম", "Toolbar"), L("আঙুলের ইশারা", "Gestures"), L("স্মার্ট লেখা", "Smart"))
        for (i in 0 until 3) {
            val bx = i * (cw + 10f)
            card(p, c, bx, y, bx + cw, y + 82f, 18f)
            wellIcon(p, c, bx + 26f, y + 26f, 32f, groupIcons[i])
            p.gradText(num(counts[i], en), bx + cw - 14f, y + 36f, 24f, true, 2, gradH(bx + cw - 40f, bx + cw - 14f, if (c.dark) intArrayOf(c.goldText, c.goldText) else Lux.GOLD_HEAD))
            p.text(ellipsize(p, names[i].of(en), 13f, cw - 22f, true), bx + 12f, y + 66f, 13f, true, c.ink, 0)
            hits.add(TourHit(bx, y, bx + cw, y + 82f, if (i == 0) "spot:0" else "tab:$i"))
        }
        y += 82f + 24f
        goldButton(p, c, 0f, y, w, y + 52f, if (en) "Start the tour" else "ট্যুর শুরু করুন", 17f, true)
        hits.add(TourHit(0f, y, w, y + 52f, "spot:0"))
        y += 52f + 14f
        val link = if (en) "Rather look it up? See the list" else "নিজে খুঁজে নিতে চান? তালিকা দেখুন"
        p.text(link, w / 2f, y + 20f, 14f, true, c.goldText, 1)
        val lw = p.measure(link, 14f, true)
        hits.add(TourHit(w / 2f - lw / 2f - 8f, y, w / 2f + lw / 2f + 8f, y + 34f, "search"))
        return y + 40f
    }

    private fun gestGlyph(p: LuxPen, kind: String, cx: Float, cy: Float, col: Int) {
        when (kind) {
            "cursor" -> { Lux.arrow(p, cx - 2f, cx + 9f, cy, 1.6f, 4f, col); Lux.arrow(p, cx + 2f, cx - 9f, cy, 1.6f, -4f, col) }
            "del" -> Lux.arrow(p, cx + 8f, cx - 8f, cy, 1.6f, -4.5f, col)
            "up" -> { p.line(cx, cy + 8f, cx, cy - 7f, 1.6f, col); p.poly(floatArrayOf(cx - 4.5f, cy - 3f, cx, cy - 8f, cx + 4.5f, cy - 3f), false, false, 1.6f, col) }
            "hold" -> { p.circle(cx, cy, 3.5f, col); p.ring(cx, cy, 8f, 1.4f, col) }
            "lang" -> icon(p, "globe", cx, cy, 16f, col, 1.8f)
            "glide" -> p.poly(smooth(listOf(floatArrayOf(cx - 9f, cy + 5f), floatArrayOf(cx - 3f, cy - 5f), floatArrayOf(cx + 3f, cy + 4f), floatArrayOf(cx + 9f, cy - 5f)), 6), false, false, 1.7f, col)
        }
    }

    private fun tourGest(p: LuxPen, c: TourPal, w: Float, y0: Float, st: State, en: Boolean, time: Float, motion: Boolean, hits: MutableList<TourHit>): Float {
        val ky = y0 + 16f
        val g = kbGeo(0f, ky, w, phonRows)
        val sel = st.gest
        val cyc = 2.4f
        val ph = if (motion) pulse(time, cyc) else 1f
        val draw = (ph / 0.7f).coerceIn(0f, 1f)
        val space = g.key("space"); val del = g.key("del"); val q = g.key("e"); val lang = g.key("lang")
        val tk = g.key("t"); val uk = g.key("u"); val ik = g.key("i"); val yk = g.key("y")
        val glidePts = smooth(listOf(floatArrayOf(tk.cx, tk.cy), floatArrayOf(yk.cx, yk.cy + 9f), floatArrayOf(uk.cx, uk.cy), floatArrayOf(uk.cx + 16f, uk.cy + 7f), floatArrayOf(ik.cx, ik.cy)), 8)
        val showGlide = sel == -1 || sel == 5
        val sugg = when (sel) {
            1 -> LangCycle.enabled(emptySet()).take(3).map { it.title }
            else -> listOf("তুই", "তুমি", "তুলি")
        }
        val suggVisible = when (sel) { -1, 5 -> !motion || ph > 0.72f; 1 -> !motion || ph > 0.3f; else -> false }
        val langLabels = listOf(Mode.PHONETIC.short, Mode.PROBHAT.short, Mode.ENGLISH.short)
        val langLabel = if (sel == 4 && motion) langLabels[((time / cyc).toInt()) % 3] else Mode.PHONETIC.short
        drawKb(p, c, g, if (suggVisible) 1 else 2, sugg, if (sel == 1) 0 else 0,
            lit = if (showGlide) setOf("t", "u", "i") else emptySet(), langLabel = langLabel,
            press = when (sel) { 0, 1 -> "space"; 2 -> "del"; 3 -> "e"; else -> null })
        // static traces of every gesture when none is picked, then the picked one animated
        val spx0 = space.l + 22f; val spx1 = space.r - 22f
        if (sel == -1) {
            trail(p, c, floatArrayOf(spx0, space.cy, spx1, space.cy), 0.55f, false)
            trail(p, c, floatArrayOf(del.cx + 6f, del.cy, del.cx - 64f, del.cy), 0.55f, false)
            trail(p, c, floatArrayOf(q.cx, q.cy + 10f, q.cx, q.cy - 24f), 0.55f, false)
        }
        when (sel) {
            -1, 5 -> trail(p, c, if (motion) cut(glidePts, draw) else glidePts)
            0 -> { val k = if (motion) (0.5f + 0.5f * sin(time * 2.6f)) else 0.8f; trail(p, c, floatArrayOf(spx0 + (spx1 - spx0) * 0.5f, space.cy, spx0 + (spx1 - spx0) * k, space.cy)) }
            1 -> ripple(p, c, space.cx, space.cy, if (motion) pulse(time, 1.2f) else 0.4f)
            2 -> trail(p, c, if (motion) cut(floatArrayOf(del.cx + 4f, del.cy, del.cx - 70f, del.cy), draw) else floatArrayOf(del.cx + 4f, del.cy, del.cx - 70f, del.cy))
            3 -> {
                val pts = floatArrayOf(q.cx, q.cy + 8f, q.cx, q.cy - 26f)
                trail(p, c, if (motion) cut(pts, (draw * 1.4f).coerceAtMost(1f)) else pts)
                if (!motion || ph > 0.55f) {
                    val bx = q.cx; val by = q.t - 30f
                    if (!c.dark) Lux.shadow(p, bx - 17f, by - 18f, bx + 17f, by + 18f, 10f, 0x336B4E1E, 6f, 2f)
                    p.rrect(bx - 17f, by - 18f, bx + 17f, by + 18f, 10f, c.card); p.strokeRRect(bx - 17f, by - 18f, bx + 17f, by + 18f, 10f, 1.2f, c.gold[1])
                    p.text(q.key.swipeAlt(false) ?: "3", bx, by + 8f, 22f, true, c.ink, 1)
                }
            }
            4 -> ripple(p, c, lang.cx, lang.cy, if (motion) pulse(time, cyc) else 0.4f)
        }
        // hotspots
        val spots = listOf(floatArrayOf(space.l + 26f, space.cy), floatArrayOf(space.r - 26f, space.cy), floatArrayOf(del.cx, del.cy),
            floatArrayOf(q.l + 2f, q.b - 4f), floatArrayOf(lang.r - 4f, lang.t + 2f), floatArrayOf(yk.cx, yk.b + 2f))
        spots.forEachIndexed { i, s ->
            val on = sel == -1 || sel == i
            val pp = if (motion) pulse(time + i * 0.2f) else 0.35f
            if (on) hotRing(p, c, s[0], s[1], 11f, pp, if (sel == i) 1f else 0.7f)
            p.saveAlpha(if (on) 1f else 0.5f); badge(p, c, s[0], s[1], 8f, num(i + 1, en)); p.restore()
            hits.add(TourHit(s[0] - 18f, s[1] - 18f, s[0] + 18f, s[1] + 18f, "gest:$i"))
        }
        // the list
        var y = g.b + 18f
        val rowH = 62f
        card(p, c, 0f, y, w, y + 12f + rowH * gestures.size, 22f)
        gestures.forEachIndexed { i, gs ->
            val ry = y + 6f + i * rowH
            if (sel == i) p.rrect(6f, ry + 2f, w - 6f, ry + rowH - 2f, 14f, c.soft)
            badge(p, c, 26f, ry + rowH / 2f, 9.5f, num(i + 1, en))
            p.text(ellipsize(p, gs.title.of(en), 16f, w - 120f, true), 48f, ry + 25f, 16f, true, c.ink, 0)
            p.text(ellipsize(p, gs.sub.of(en), 12.5f, w - 110f, false), 48f, ry + 46f, 12.5f, false, c.mut, 0)
            p.circle(w - 32f, ry + rowH / 2f, 16f, c.soft); p.ring(w - 32f, ry + rowH / 2f, 16f, 1f, Lux.a(c.gold[0], 70))
            gestGlyph(p, gs.kind, w - 32f, ry + rowH / 2f, c.goldText)
            if (i < gestures.size - 1 && sel != i && sel != i + 1) p.line(48f, ry + rowH, w - 16f, ry + rowH, 1f, c.line)
            hits.add(TourHit(0f, ry, w, ry + rowH, "gest:$i"))
        }
        y += 12f + rowH * gestures.size
        if (sel >= 0) {
            y += 14f
            val bodyY = y
            val txt = gestures[sel].how.of(en)
            val lines = wrap(p, txt, 14.5f, w - 40f)
            card(p, c, 0f, bodyY, w, bodyY + 34f + lines.size * 21.5f, 18f)
            p.text(gestures[sel].title.of(en), 20f, bodyY + 28f, 15f, true, c.goldText, 0)
            para(p, txt, 20f, bodyY + 36f, 14.5f, w - 40f, c.ink, 1.48f)
            y = bodyY + 34f + lines.size * 21.5f + 14f
        }
        return y + 10f
    }

    private fun tourSmart(p: LuxPen, c: TourPal, w: Float, y0: Float, st: State, en: Boolean, time: Float, motion: Boolean, hits: MutableList<TourHit>): Float {
        val sel = st.smart.coerceIn(0, smart.size - 1)
        val s = smart[sel]
        var y = y0 + 16f
        // the text field being typed in
        val cyc = 3.2f
        val ph = if (motion) pulse(time, cyc) else 1f
        val tok = s.token
        val typed = if (tok.isEmpty()) "" else if (motion) tok.take(((ph / 0.45f).coerceIn(0f, 1f) * tok.length).toInt().coerceAtLeast(1)) else tok
        val fieldLabel = when (s.id) { "otp" -> L("কোডের ঘর", "Code field"); "num" -> L("ফোন নম্বরের ঘর", "Phone number field"); else -> L("লেখার ঘর", "Text field") }
        p.rrect(0f, y, w, y + 48f, 24f, c.card); p.strokeRRect(0.5f, y + 0.5f, w - 0.5f, y + 47.5f, 24f, 1f, c.line)
        if (typed.isNotEmpty()) {
            p.text(typed, 20f, y + 24f + 17f * 0.36f, 17f, false, c.ink, 0)
            val tw = p.measure(typed, 17f, false)
            if (!motion || (time * 2f).toInt() % 2 == 0) p.rrect(22f + tw, y + 13f, 23.6f + tw, y + 35f, 0.8f, c.gold[0])
        } else p.text(fieldLabel.of(en), 20f, y + 24f + 15f * 0.36f, 15f, false, c.mut, 0)
        y += 48f + 12f
        val demo = smartDemo(sel)
        val show = !motion || ph > 0.5f
        val g = if (s.id == "num") kbGeo(0f, y, w, Layouts.numpad(true), bar = true, numpad = true) else kbGeo(0f, y, w, phonRows)
        drawKb(p, c, g, if (show && demo.isNotEmpty()) 1 else 2, demo, 0, suggIcon = s.id == "otp")
        if (show && demo.isNotEmpty()) {
            val third = w / demo.size.coerceIn(1, 3); val bh = g.barB - g.t; val cy = (g.t + g.barB) / 2f + 1f
            val pp = if (motion) pulse(time) else 0.35f
            val size = bh * 0.42f
            val tw = p.measure(ellipsize(p, demo[0], size, third - 14f, true), size, true) + (if (s.id == "otp") 18f else 0f)
            val bw = min(third - 6f, max(tw + 26f, third * 0.6f)); val sx = third * 0.5f
            val e = 2f + 5f * pp
            p.strokeRRect(sx - bw / 2f - e, cy - bh * 0.34f - e, sx + bw / 2f + e, cy + bh * 0.34f + e, bh * 0.34f + e, 1.6f, Lux.a(c.gold[0], ((1f - pp) * 220).toInt()))
            badge(p, c, sx + bw / 2f - 2f, cy - bh * 0.34f - 1f, 7.5f, num(1, en))
        }
        y = g.b + 14f
        // the result line under the keyboard
        val how = smartHow(sel, en)
        val hl = wrap(p, how, 14.5f, w - 40f)
        val ch = 40f + hl.size * 21.5f
        card(p, c, 0f, y, w, y + ch, 18f)
        p.text(s.title.of(en), 20f, y + 28f, 15.5f, true, c.goldText, 0)
        para(p, how, 20f, y + 36f, 14.5f, w - 40f, c.ink, 1.48f)
        y += ch + 16f
        // the list of smart features
        val rowH = 58f
        card(p, c, 0f, y, w, y + 8f + rowH * smart.size, 22f)
        smart.forEachIndexed { i, sm ->
            val ry = y + 4f + i * rowH
            if (i == sel) p.rrect(6f, ry + 2f, w - 6f, ry + rowH - 2f, 14f, c.soft)
            wellIcon(p, c, 30f, ry + rowH / 2f, 34f, sm.icon, i == sel)
            p.text(ellipsize(p, sm.title.of(en), 15.5f, w - 90f, true), 58f, ry + 24f, 15.5f, true, c.ink, 0)
            p.text(ellipsize(p, sm.sub.of(en), 12.5f, w - 90f), 58f, ry + 44f, 12.5f, false, c.mut, 0)
            Lux.chevron(p, w - 20f, ry + rowH / 2f, 12f, 1.8f, c.mut)
            if (i < smart.size - 1 && i != sel && i + 1 != sel) p.line(58f, ry + rowH, w - 16f, ry + rowH, 1f, c.line)
            hits.add(TourHit(0f, ry, w, ry + rowH, "smart:$i"))
        }
        return y + 8f + rowH * smart.size + 10f
    }

    // ------------------------------------------------------------------ spotlight step-through (full screen)
    /**
     * The spotlight over a sample chat: everything dimmed but the toolbar icon of [step], a callout card above the
     * keyboard, dots, «আগের» / «পরের» and «ট্যুর বন্ধ». [k] 0..1 eases the light from [from] to [step].
     */
    fun drawSpot(p: LuxPen, c: TourPal, w: Float, h: Float, step: Int, from: Int, k: Float, en: Boolean, time: Float, motion: Boolean, top: Float, hits: MutableList<TourHit>) {
        hits.clear()
        val t = tools[step]
        p.rrect(0f, 0f, w, h, 0f, c.page)
        val m = 20f
        val kw = w - 2 * 12f
        val kg0 = kbGeo(12f, 0f, kw, phonRows)
        val kh = kg0.b - kg0.t
        val ky = h - kh - 14f
        val g = kbGeo(12f, ky, kw, phonRows)
        val cardW = w - 2 * m
        val body = wrap(p, t.body.of(en), 14.5f, cardW - 40f)
        val ch = 86f + body.size * 21.5f + 46f + 56f
        val cb = g.t - 20f; val ct = cb - ch
        // the app behind: a chat, its text field just above the card, as many bubbles as fit
        p.text(if (en) "Chat" else "চ্যাট", m + 4f, top + 36f, 18f, true, c.ink, 0)
        val fy = max(top + 60f, ct - 62f)
        val bubbles = listOf(L("কাল কখন আসবে?", "When are you coming?") to false, L("সন্ধ্যায় আসব", "In the evening") to true, L("ঠিক আছে", "Okay") to false)
        var by = top + 64f
        for ((tx, me) in bubbles) {
            if (by + 40f > fy - 10f) break
            val s = tx.of(en); val bw = p.measure(s, 15f, false) + 30f
            val x0 = if (me) w - m - bw else m
            p.rrect(x0, by, x0 + bw, by + 40f, 20f, if (me) c.soft else c.card); p.strokeRRect(x0 + 0.5f, by + 0.5f, x0 + bw - 0.5f, by + 39.5f, 20f, 1f, c.line)
            p.text(s, x0 + 15f, by + 20f + 15f * 0.36f, 15f, false, c.ink, 0)
            by += 52f
        }
        p.rrect(m, fy, w - m, fy + 50f, 25f, c.card); p.strokeRRect(m + 0.5f, fy + 0.5f, w - m - 0.5f, fy + 49.5f, 25f, 1f, c.line)
        val sample = t.sample.of(en)
        if (t.id == "translate") { val sw = p.measure(sample, 16f, false); p.rrect(m + 16f, fy + 12f, m + 24f + sw, fy + 38f, 6f, Lux.mix(c.soft, c.gold[1], 0.25f)) }
        p.text(sample, m + 20f, fy + 25f + 16f * 0.36f, 16f, false, c.ink, 0)
        drawKb(p, c, g, 0)
        // dim and the light
        val e = if (motion) easeOut(k) else 1f
        val ax = g.tools[from][0]; val bx = g.tools[step][0]
        val hx = ax + (bx - ax) * e; val hy = g.tools[step][1]
        val r = 26f
        p.rrect(0f, 0f, w, h, 0f, c.dim)
        p.glow(hx, hy, r + 22f, Lux.a(c.gold[1], 120))
        p.circle(hx, hy, r, c.kbBg)
        if (e >= 0.98f) icon(p, t.icon, hx, hy, (g.barB - g.t) * 0.56f, c.keyInk, 1.8f)
        p.ring(hx, hy, r, 2.2f, c.gold[1]); p.ring(hx, hy, r + 6f + (if (motion) 3f * sin(time * 3f) else 0f), 1.2f, Lux.a(c.gold[0], 170))
        badge(p, c, hx + r * 0.78f, hy - r * 0.78f, 9f, num(step + 1, en))
        // close pill
        val cl = if (en) "Close tour" else "ট্যুর বন্ধ"
        val cw = p.measure(cl, 14f, true) + 30f
        pill(p, c, w - m - cw, top + 14f, w - m, top + 50f, cl, 14f, false)
        hits.add(TourHit(w - m - cw, top + 8f, w - m, top + 56f, "close"))
        // the callout card
        val ca = if (motion) ((k - 0.15f) / 0.85f).coerceIn(0f, 1f) else 1f
        p.saveAlpha(ca.coerceAtLeast(0.001f))
        p.translate(0f, (1f - ca) * 10f)
        if (!c.dark) Lux.shadow(p, m, ct, w - m, cb, 22f, 0x66000000, 16f, 8f)
        p.rrect(m, ct, w - m, cb, 22f, c.card); p.strokeRRect(m + 0.5f, ct + 0.5f, w - m - 0.5f, cb - 0.5f, 22f, 1.2f, c.gold[1])
        val tipX = bx.coerceIn(m + 30f, w - m - 30f)
        p.poly(floatArrayOf(tipX - 11f, cb - 1f, tipX + 11f, cb - 1f, tipX, cb + 12f), true, true, 0f, c.card)
        wellIcon(p, c, m + 44f, ct + 44f, 46f, t.icon, true)
        p.text(ellipsize(p, t.title.of(en), 19f, cardW - 100f, true), m + 78f, ct + 38f, 19f, true, c.ink, 0)
        p.text(num(step + 1, en) + " / " + num(tools.size, en) + "  ·  " + groups[0].of(en), m + 78f, ct + 60f, 12.5f, false, c.mut, 0)
        var yy = para(p, t.body.of(en), m + 20f, ct + 82f, 14.5f, cardW - 40f, c.ink, 1.48f)
        var x = m + 20f
        t.chips.forEachIndexed { i, ch2 ->
            val s = ch2.of(en); val cw2 = p.measure(s, 13f, true) + 26f
            if (x + cw2 <= w - m - 20f) { pill(p, c, x, yy + 8f, x + cw2, yy + 38f, s, 13f, i == t.chips.size - 1 && t.id == "translate"); x += cw2 + 8f }
        }
        yy = cb - 54f
        var dx = m + 22f
        for (i in tools.indices) {
            if (i == step) { goldFill(p, c, dx, yy + 18f, dx + 20f, yy + 25f, 3.5f); dx += 28f }
            else { p.circle(dx + 3.5f, yy + 21.5f, 3.5f, Lux.mix(c.line, c.mut, 0.25f)); dx += 15f }
        }
        val nxt = if (step == tools.size - 1) (if (en) "Done" else "শেষ") else (if (en) "Next" else "পরের")
        val prv = if (en) "Back" else "আগের"
        val nw = max(86f, p.measure(nxt, 14f, true) + 34f); val pw = max(78f, p.measure(prv, 14f, true) + 30f)
        val bR = w - m - 18f
        goldButton(p, c, bR - nw, yy + 2f, bR, yy + 40f, nxt, 14f, false)
        hits.add(TourHit(bR - nw, yy - 4f, bR, yy + 46f, "next"))
        if (step > 0) { pill(p, c, bR - nw - 8f - pw, yy + 2f, bR - nw - 8f, yy + 40f, prv, 14f, false); hits.add(TourHit(bR - nw - 8f - pw, yy - 4f, bR - nw - 8f, yy + 46f, "prev")) }
        p.restore()
        g.tools.forEachIndexed { i, xy -> hits.add(TourHit(xy[0] - 20f, xy[1] - 20f, xy[0] + 20f, xy[1] + 20f, "spot:$i")) }
    }

    private fun easeOut(t: Float): Float { val x = t.coerceIn(0f, 1f); return 1f - (1f - x) * (1f - x) * (1f - x) }

    // ------------------------------------------------------------------ search and «সব ফিচার»
    class SearchState { var query = ""; var open = -1 }

    /** The search page header (above the real search field). */
    fun drawSearchHead(p: LuxPen, c: TourPal, w: Float, en: Boolean): Float =
        headline(p, c, 4f, 0f, w - 8f, if (en) "What are you" else "কী", if (en) "looking for?" else "খুঁজছেন?") + 18f

    /** Results for the query (with the match highlighted and «দেখান»), then every feature in groups. */
    fun drawSearch(p: LuxPen, c: TourPal, w: Float, st: SearchState, en: Boolean, hits: MutableList<TourHit>): Float {
        hits.clear()
        var y = 6f
        val q = st.query.trim()
        if (q.isNotEmpty()) {
            val res = search(q, en)
            p.text(if (en) "${res.size} results" else num(res.size, en) + "টি ফল", 6f, y + 14f, 13.5f, false, c.mut, 0)
            y += 26f
            if (res.isEmpty()) {
                val msg = wrap(p, if (en) "Nothing found. Try other words." else "কিছু পাওয়া যায়নি। অন্যভাবে লিখে দেখুন।", 14.5f, w - 40f)
                val mh = 34f + msg.size * 21f
                card(p, c, 0f, y, w, y + mh, 20f)
                msg.forEachIndexed { i, ln -> p.text(ln, 20f, y + 38f + i * 21f, 14.5f, false, c.mut, 0) }
                y += mh + 24f
            } else {
                val rowH = 74f
                card(p, c, 0f, y, w, y + 8f + rowH * res.size, 22f)
                res.forEachIndexed { i, it ->
                    val ry = y + 4f + i * rowH
                    wellIcon(p, c, 32f, ry + rowH / 2f, 40f, it.icon)
                    val title = ellipsize(p, it.title.of(en), 16f, w - 160f, true)
                    highlighted(p, c, title, q, 64f, ry + 30f, 16f)
                    val sub = it.sub.of(en) + "  ·  " + groups[it.group].of(en)
                    highlighted(p, c, ellipsize(p, sub, 12.5f, w - 150f), q, 64f, ry + 53f, 12.5f, false, c.mut)
                    val sw = max(60f, p.measure(if (en) "Show" else "দেখান", 13f, true) + 26f)
                    softPill(p, c, w - 14f - sw, ry + rowH / 2f - 15f, w - 14f, ry + rowH / 2f + 15f, if (en) "Show" else "দেখান", 13f)
                    hits.add(TourHit(0f, ry, w, ry + rowH, "go:" + it.id))
                    if (i < res.size - 1) p.line(64f, ry + rowH, w - 16f, ry + rowH, 1f, c.line)
                }
                y += 8f + rowH * res.size + 26f
            }
        }
        p.text(if (en) "All features" else "সব ফিচার", 6f, y + 18f, 18f, true, c.ink, 0)
        Lux.hair(p, 6f, 70f, y + 32f, 1.4f, c.gold[0], 220)
        y += 46f
        for (gi in groups.indices) {
            val list = items.filter { it.group == gi }
            val open = st.open == gi
            val names = list.joinToString(", ") { it.title.of(en) }
            var extra = 0f
            val rows = ArrayList<Pair<TourItem, List<String>>>()
            if (open) for (it in list) { val ls = wrap(p, howOf(it, en), 13f, w - 40f); rows.add(it to ls); extra += 58f + ls.size * 19f + 8f }
            val ch = 74f + extra + (if (open) 6f else 0f)
            card(p, c, 0f, y, w, y + ch, 18f)
            wellIcon(p, c, 32f, y + 37f, 40f, groupIcons[gi])
            p.text(groups[gi].of(en), 64f, y + 31f, 16f, true, c.ink, 0)
            p.text(ellipsize(p, names, 12.5f, w - 120f), 64f, y + 53f, 12.5f, false, c.mut, 0)
            p.text(num(list.size, en), w - 40f, y + 42f, 15f, true, c.goldText, 2)
            if (open) p.poly(floatArrayOf(w - 26f, y + 34f, w - 20f, y + 40f, w - 14f, y + 34f), false, false, 1.8f, c.mut)
            else Lux.chevron(p, w - 20f, y + 37f, 12f, 1.8f, c.mut)
            hits.add(TourHit(0f, y, w, y + 74f, "group:$gi"))
            var ry = y + 74f
            if (open) for ((it, ls) in rows) {
                p.line(20f, ry, w - 20f, ry, 1f, c.line)
                p.text(ellipsize(p, it.title.of(en), 15f, w - 130f, true), 20f, ry + 27f, 15f, true, c.ink, 0)
                var ly = ry + 42f
                for (ln in ls) { p.text(ln, 20f, ly + 13f, 13f, false, c.mut, 0); ly += 19f }
                val sw = max(60f, p.measure(if (en) "Show" else "দেখান", 13f, true) + 26f)
                softPill(p, c, w - 14f - sw, ry + 8f, w - 14f, ry + 36f, if (en) "Show" else "দেখান", 13f)
                hits.add(TourHit(w - 20f - sw, ry + 2f, w - 8f, ry + 42f, "go:" + it.id))
                ry += 66f + ls.size * 19f
            }
            y += ch + 12f
        }
        return y + 8f
    }

    /** [s] with the first case-insensitive match of [q] on a soft gold mark. */
    private fun highlighted(p: LuxPen, c: TourPal, s: String, q: String, x: Float, y: Float, size: Float, bold: Boolean = true, color: Int = c.ink) {
        val i = s.lowercase().indexOf(q.lowercase())
        if (i >= 0 && q.isNotEmpty()) {
            val pre = s.substring(0, i); val mid = s.substring(i, i + q.length)
            val x0 = x + p.measure(pre, size, bold); val mw = p.measure(mid, size, bold)
            p.rrect(x0 - 2f, y - size * 1.0f, x0 + mw + 2f, y + size * 0.34f, 5f, c.mark)
            p.text(s, x, y, size, bold, if (color == c.mut) c.ink else color, 0)
        } else p.text(s, x, y, size, bold, color, 0)
    }

    /** What a tappable part of a tour page is called (TalkBack reads it; a double-tap runs it). */
    fun hitLabel(action: String, en: Boolean): String {
        val arg = action.substringAfter(':', "")
        val n = arg.toIntOrNull() ?: -1
        return when {
            action.startsWith("tab:") -> tabs.getOrNull(n)?.of(en) ?: ""
            action.startsWith("spot:") -> tools.getOrNull(n)?.let { "${n + 1}. ${it.title.of(en)}" } ?: ""
            action == "search" -> if (en) "Search features" else "ফিচার খুঁজুন"
            action.startsWith("gest:") -> gestures.getOrNull(n)?.title?.of(en) ?: ""
            action.startsWith("smart:") -> smart.getOrNull(n)?.title?.of(en) ?: ""
            action.startsWith("group:") -> groups.getOrNull(n)?.of(en) ?: ""
            action.startsWith("go:") -> items.firstOrNull { it.id == arg }?.title?.of(en)?.let { if (en) "Show: $it" else "দেখান: $it" } ?: ""
            action == "close" -> if (en) "Close the tour" else "ট্যুর বন্ধ"
            action == "next" -> if (en) "Next" else "পরের"
            action == "prev" -> if (en) "Previous" else "আগের"
            else -> action
        }
    }

    /** A short spoken summary of the current tour tab (TalkBack). */
    fun describe(st: State, en: Boolean): String = when (st.tab) {
        0 -> tools.mapIndexed { i, t -> "${i + 1}. ${t.title.of(en)}: ${t.body.of(en)}" }.joinToString(" ")
        1 -> gestures.mapIndexed { i, g -> "${i + 1}. ${g.title.of(en)}: ${g.how.of(en)}" }.joinToString(" ")
        else -> smart.indices.joinToString(" ") { "${smart[it].title.of(en)}: ${smartHow(it, en)}" }
    }
}
