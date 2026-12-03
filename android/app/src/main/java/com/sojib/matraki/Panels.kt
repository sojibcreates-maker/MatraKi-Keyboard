package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*

object EmojiData {
    private var skinSet: Set<String>? = null
    private val tones = listOf("", "\uD83C\uDFFB", "\uD83C\uDFFC", "\uD83C\uDFFD", "\uD83C\uDFFE", "\uD83C\uDFFF")
    /** Apply the chosen skin tone (1-5) to emoji that support it. */
    fun skin(ctx: Context, e: String, tone: Int): String {
        if (tone <= 0 || tone >= tones.size) return e
        val set = skinSet ?: runCatching { ctx.assets.open("emoji_skin.txt").bufferedReader().readLines().map { it.replace("\uFE0F", "") }.toSet() }.getOrDefault(emptySet()).also { skinSet = it }
        val base = e.replace("\uFE0F", "")
        if (base !in set) return e
        val n = Character.charCount(base.codePointAt(0))
        return base.substring(0, n) + tones[tone] + base.substring(n)
    }
    /** One Unicode emoji group (emoji_cats.txt, from Unicode emoji-test 14.0, skin-tone variants removed). */
    class Cat(val id: String, val bn: String, val en: String, val icon: Int, val items: List<String>)
    private val catMeta = mapOf(
        "smileys" to Triple("হাসি ও অনুভূতি", "Smileys & Emotion", R.drawable.lc_smile),
        "people" to Triple("মানুষ ও শরীর", "People & Body", R.drawable.lc_hand),
        "nature" to Triple("প্রাণী ও প্রকৃতি", "Animals & Nature", R.drawable.lc_leaf),
        "food" to Triple("খাবার ও পানীয়", "Food & Drink", R.drawable.lc_coffee),
        "travel" to Triple("ভ্রমণ ও জায়গা", "Travel & Places", R.drawable.lc_plane),
        "activities" to Triple("খেলাধুলা ও কাজকর্ম", "Activities", R.drawable.lc_ball),
        "objects" to Triple("জিনিসপত্র", "Objects", R.drawable.lc_bulb),
        "symbols" to Triple("প্রতীক", "Symbols", R.drawable.lc_hash),
        "flags" to Triple("পতাকা", "Flags", R.drawable.lc_flag))
    @Volatile private var catCache: List<Cat>? = null
    /**
     * The categories, parsed once and cached (also warmed on a background thread when the keyboard starts, so the
     * panel opens instantly). Emoji this phone's font can't draw (newer than its Android version) are left out.
     */
    fun categories(ctx: Context): List<Cat> {
        catCache?.let { return it }
        val probe = Paint()
        val out = runCatching {
            ctx.assets.open("emoji_cats.txt").bufferedReader().readLines().mapNotNull { line ->
                val t = line.indexOf('\t'); if (t <= 0) return@mapNotNull null
                val id = line.substring(0, t); val m = catMeta[id] ?: return@mapNotNull null
                val items = line.substring(t + 1).split(' ').filter { it.isNotEmpty() && probe.hasGlyph(it) }
                Cat(id, m.first, m.second, m.third, items)
            }
        }.getOrDefault(emptyList())
        if (out.isNotEmpty()) catCache = out
        return out
    }
    fun warm(ctx: Context) { categories(ctx); skin(ctx, "👋", 1) }

    private fun s(x: String) = x.split(' ').filter { it.isNotBlank() }
    val cats: List<Pair<String, List<String>>> = listOf(
        "🇧🇩" to s("🇧🇩 💚 ❤️ 🪷 🐅 🐟 🥭 🌾 🛺 🚣 🛶 ⛵ 🏏 🍚 🍛 🫓 🍵 🥥 🍌 🍈 🌶️ 🧅 🕌 🌧️ ☔ 🪁 🌴 🌳 🌺 🌼 🐄 🐐 🦆 🐓 🐘 🦜 🚂 🚌 🏍️ 🥁 🪘 🎋 🏛️ 🌅 🌊 🕊️ ✊ 🫡 🧕 👳 🤲 📿 ☪️ 🌙 ⭐ 🎆 🌹 📚 ✍️"),
        "😀" to s("😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 🫠 😉 😊 😇 🥰 😍 🤩 😘 😗 ☺️ 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🫢 🫣 🤫 🤔 🫡 🤐 🤨 😐 😑 😶 🫥 😏 😒 🙄 😬 😮‍💨 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 🥸 😎 🤓 🧐 😕 🫤 😟 🙁 ☹️ 😮 😯 😲 😳 🥺 🥹 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 ☠️ 💩 🤡 👹 👺 👻 👽 👾 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾 🙈 🙉 🙊 💋 💌 💘 💝 💖 💗 💓 💞 💕 💟 ❣️ 💔 ❤️‍🔥 ❤️ 🧡 💛 💚 💙 💜 🤎 🖤 🤍 💯 💢 💥 💫 💦 💨 🕳️ 💬 💭 💤"),
        "👋" to s("👋 🤚 🖐️ ✋ 🖖 🫱 🫲 👌 🤌 🤏 ✌️ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 🖕 👇 ☝️ 🫵 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 🫶 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 🦾 🦵 🦶 👂 👃 🧠 🫀 🫁 🦷 🦴 👀 👁️ 👅 👄 👶 🧒 👦 👧 🧑 👱 👨 🧔 👩 🧓 👴 👵 🙍 🙎 🙅 🙆 💁 🙋 🧏 🙇 🤦 🤷 👮 🕵️ 💂 👷 🤴 👸 👳 👲 🧕 🤵 👰 🤰 🤱 👼 🎅 🦸 🦹 🧙 🧚 🧛 🧜 🧝 🧞 🧟 💆 💇 🚶 🧍 🧎 🏃 💃 🕺 👯 🧖 🧗 🤺 🏇 ⛷️ 🏂 🏌️ 🏄 🚣 🏊 ⛹️ 🏋️ 🚴 🚵 🤸 🤼 🤽 🤾 🤹 🧘 🛀 🛌 👭 👫 👬 💏 💑 👪 🗣️ 👤 👥 🫂"),
        "🐶" to s("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐻‍❄️ 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🪱 🐛 🦋 🐌 🐞 🐜 🪰 🦟 🦗 🕷️ 🦂 🐢 🐍 🦎 🦖 🦕 🐙 🦑 🦐 🦞 🦀 🐡 🐠 🐟 🐬 🐳 🐋 🦈 🐊 🐅 🐆 🦓 🦍 🦧 🐘 🦛 🦏 🐪 🐫 🦒 🦘 🐃 🐂 🐄 🐎 🐖 🐏 🐑 🦙 🐐 🦌 🐕 🐩 🐈 🐓 🦃 🦚 🦜 🦢 🦩 🕊️ 🐇 🦝 🦨 🦡 🦦 🦥 🐁 🐀 🐿️ 🦔 🐾 🐉 🐲 🌵 🎄 🌲 🌳 🌴 🪵 🌱 🌿 ☘️ 🍀 🎍 🎋 🍃 🍂 🍁 🍄 🐚 🪨 🌾 💐 🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌛 🌜 🌚 🌕 🌙 🌎 🌍 🌏 🪐 💫 ⭐ 🌟 ✨ ⚡ ☄️ 💥 🔥 🌪️ 🌈 ☀️ 🌤️ ⛅ 🌥️ ☁️ 🌦️ 🌧️ ⛈️ 🌩️ 🌨️ ❄️ ☃️ ⛄ 🌬️ 💨 💧 💦 ☔ ☂️ 🌊 🌫️"),
        "🍎" to s("🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌶️ 🫑 🌽 🥕 🫒 🧄 🧅 🥔 🍠 🥐 🥯 🍞 🥖 🥨 🧀 🥚 🍳 🧈 🥞 🧇 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🫓 🥪 🥙 🧆 🌮 🌯 🫔 🥗 🥘 🫕 🥫 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🦪 🍤 🍙 🍚 🍘 🍥 🥠 🥮 🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 🌰 🥜 🍯 🥛 🍼 🫖 ☕ 🍵 🧃 🥤 🧋 🍶 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🧉 🍾 🧊 🥄 🍴 🍽️ 🥣 🥡 🥢 🧂"),
        "⚽" to s("⚽ 🏀 🏈 ⚾ 🥎 🎾 🏐 🏉 🥏 🎱 🪀 🏓 🏸 🏒 🏑 🥍 🏏 🪃 🥅 ⛳ 🪁 🏹 🎣 🤿 🥊 🥋 🎽 🛹 🛼 🛷 ⛸️ 🥌 🎿 🏆 🥇 🥈 🥉 🏅 🎖️ 🏵️ 🎗️ 🎫 🎟️ 🎪 🎭 🩰 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🪘 🎷 🎺 🪗 🎸 🪕 🎻 🎲 ♟️ 🎯 🎳 🎮 🎰 🧩 🚗 🚕 🚙 🚌 🚎 🏎️ 🚓 🚑 🚒 🚐 🛻 🚚 🚛 🚜 🛵 🏍️ 🛺 🚲 🛴 🚨 🚔 🚍 🚘 🚖 ✈️ 🛫 🛬 🚀 🛸 🚁 🛶 ⛵ 🚤 🛥️ 🛳️ ⛴️ 🚢 ⚓ 🚧 ⛽ 🚏 🚦 🚥 🗺️ 🗿 🗽 🗼 🏰 🏯 🏟️ 🎡 🎢 🎠 ⛲ ⛱️ 🏖️ 🏝️ 🏜️ 🌋 ⛰️ 🏔️ 🗻 🏕️ ⛺ 🏠 🏡 🏘️ 🏗️ 🏭 🏢 🏬 🏣 🏤 🏥 🏦 🏨 🏪 🏫 🏩 💒 🏛️ ⛪ 🕌 🛕 🕍 🕋 ⛩️ 🌅 🌄 🌠 🎇 🎆 🌇 🌆 🏙️ 🌃 🌌 🌉 🌁"),
        "💡" to s("⌚ 📱 📲 💻 ⌨️ 🖥️ 🖨️ 🖱️ 🕹️ 💽 💾 💿 📀 📼 📷 📸 📹 🎥 📽️ 🎞️ 📞 ☎️ 📟 📠 📺 📻 🎙️ ⏱️ ⏲️ ⏰ 🕰️ ⌛ ⏳ 📡 🔋 🔌 💡 🔦 🕯️ 🧯 💸 💵 💴 💶 💷 🪙 💰 💳 💎 ⚖️ 🧰 🔧 🔨 ⚒️ 🛠️ ⛏️ 🔩 ⚙️ 🧱 ⛓️ 🧲 🔫 💣 🧨 🔪 🗡️ ⚔️ 🛡️ 🚬 ⚰️ 🔮 📿 🧿 💈 ⚗️ 🔭 🔬 🩹 🩺 💊 💉 🩸 🧬 🦠 🧫 🧪 🌡️ 🧹 🧺 🧻 🚽 🚰 🚿 🛁 🧼 🪥 🪒 🧽 🧴 🛎️ 🔑 🗝️ 🚪 🪑 🛋️ 🛏️ 🧸 🖼️ 🛍️ 🛒 🎁 🎈 🎏 🎀 🎊 🎉 🎎 🏮 🎐 🧧 ✉️ 📩 📨 📧 💌 📥 📤 📦 🏷️ 📪 📫 📬 📭 📮 📜 📃 📄 📑 🧾 📊 📈 📉 🗒️ 🗓️ 📆 📅 🗑️ 📇 🗃️ 🗳️ 🗄️ 📋 📁 📂 🗂️ 🗞️ 📰 📓 📔 📒 📕 📗 📘 📙 📚 📖 🔖 🧷 🔗 📎 🖇️ 📐 📏 🧮 📌 📍 ✂️ 🖊️ 🖋️ ✒️ 🖌️ 🖍️ 📝 ✏️ 🔍 🔎 🔏 🔐 🔒 🔓"),
        "🔣" to s("☪️ 🕉️ ☸️ ✡️ 🔯 🕎 ☯️ ☦️ 🛐 ⛎ ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ 🆔 ⚛️ ☢️ ☣️ 📴 📳 ✴️ 🆚 💮 🉐 ㊙️ ㊗️ 🅰️ 🅱️ 🆎 🆑 🅾️ 🆘 ❌ ⭕ 🛑 ⛔ 📛 🚫 💯 💢 ♨️ 🚷 🚯 🚳 🚱 🔞 📵 🚭 ❗ ❕ ❓ ❔ ‼️ ⁉️ 🔅 🔆 〽️ ⚠️ 🚸 🔱 ⚜️ 🔰 ♻️ ✅ 💹 ❇️ ✳️ ❎ 🌐 💠 Ⓜ️ 🌀 💤 🏧 🚾 ♿ 🅿️ 🛗 🚹 🚺 🚼 🚻 🚮 🎦 📶 🈁 🔣 ℹ️ 🔤 🔡 🔠 🆖 🆗 🆙 🆒 🆕 🆓 0️⃣ 1️⃣ 2️⃣ 3️⃣ 4️⃣ 5️⃣ 6️⃣ 7️⃣ 8️⃣ 9️⃣ 🔟 🔢 #️⃣ *️⃣ ⏏️ ▶️ ⏸️ ⏯️ ⏹️ ⏺️ ⏭️ ⏮️ ⏩ ⏪ ⏫ ⏬ ◀️ 🔼 🔽 ➡️ ⬅️ ⬆️ ⬇️ ↗️ ↘️ ↙️ ↖️ ↕️ ↔️ ↪️ ↩️ ⤴️ ⤵️ 🔀 🔁 🔂 🔄 🔃 🎵 🎶 ➕ ➖ ➗ ✖️ ♾️ 💲 💱 ™️ ©️ ®️ 〰️ ➰ ➿ 🔚 🔙 🔛 🔝 🔜 ✔️ ☑️ 🔘 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🟤 🔺 🔻 🔸 🔹 🔶 🔷 🔳 🔲 ▪️ ▫️ ◾ ◽ ◼️ ◻️ 🟥 🟧 🟨 🟩 🟦 🟪 ⬛ ⬜ 🟫 🔈 🔇 🔉 🔊 🔔 🔕 📣 📢"),
        "🏁" to s("🇧🇩 🇮🇳 🇵🇰 🇸🇦 🇦🇪 🇶🇦 🇰🇼 🇴🇲 🇧🇭 🇲🇾 🇸🇬 🇮🇩 🇹🇷 🇺🇸 🇬🇧 🇨🇦 🇦🇺 🇩🇪 🇫🇷 🇮🇹 🇯🇵 🇨🇳 🇰🇷 🇳🇵 🇱🇰 🇲🇻 🇦🇫 🇮🇷 🇮🇶 🇪🇬 🇵🇸 🇯🇴 🇧🇷 🇦🇷 🏁 🚩 🎌 🏴 🏳️ 🏳️‍🌈")
    )
}

/** Ready-made Bangla phrases with emoji, tapped to insert. */
object PhraseData {
    val cats: List<Pair<String, List<String>>> = listOf(
        "ツ" to listOf("(◕‿◕)", "(｡♥‿♥｡)", "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ", "( ˘ ³˘)♥", "(╥﹏╥)", "(ಥ﹏ಥ)", "¯\\_(ツ)_/¯", "(ノಠ益ಠ)ノ彡┻━┻", "┬─┬ノ( º _ ºノ)",
            "(☞ﾟヮﾟ)☞", "☜(ﾟヮﾟ☜)", "(•_•) ( •_•)>⌐■-■ (⌐■_■)", "ᕦ(ò_óˇ)ᕤ", "(ง'̀-'́)ง", "(¬‿¬)", "(✿◠‿◠)", "ヽ(•‿•)ノ", "\\(^o^)/", "(^_^)v",
            "(>_<)", "(-_-) zzZ", "(°ロ°)", "(⊙_⊙)", "(*^▽^*)", "(〃▽〃)", "(ᵔᴥᵔ)", "♪(´▽｀)", "( ͡° ͜ʖ ͡°)", "(∩^o^)⊃━☆", "<(￣︶￣)>", "(っ˘ڡ˘ς)", "( ˙▿˙ )"),
        "🤲" to listOf("আসসালামু আলাইকুম 🤲", "ওয়ালাইকুম আসসালাম 🤍", "আসসালামু আলাইকুম ওয়া রাহমাতুল্লাহি ওয়া বারাকাতুহু", "বিসমিল্লাহির রাহমানির রাহিম",
            "আলহামদুলিল্লাহ 🤲", "সুবহানাল্লাহ ✨", "মাশাআল্লাহ 💚", "ইনশাআল্লাহ 🤲", "আস্তাগফিরুল্লাহ", "আল্লাহু আকবার", "লা ইলাহা ইল্লাল্লাহ ☝️",
            "জাযাকাল্লাহু খাইরান 🤍", "বারাকাল্লাহু ফিক 🤲", "ইন্না লিল্লাহি ওয়া ইন্না ইলাইহি রাজিউন 🤲", "আল্লাহ হাফেজ 🤲", "দোয়া করবেন 🤲", "আমিন 🤲",
            "জুম্মা মোবারক 🕌", "রমজান মোবারক 🌙", "ঈদ মোবারক 🌙✨", "ঈদুল আযহা মোবারক 🐄🌙", "শবে বরাত মোবারক 🌙", "☪️ 🕌 🕋 📿 🤲 🌙 ⭐"),
        "🎉" to listOf("শুভ সকাল ☀️", "শুভ দুপুর 🌤️", "শুভ সন্ধ্যা 🌇", "শুভ রাত্রি 🌙", "শুভ জন্মদিন 🎂🎉", "জন্মদিনের অনেক অনেক শুভেচ্ছা ও ভালোবাসা 💐",
            "শুভ বিবাহবার্ষিকী 💑", "শুভ নববর্ষ 🎉 পহেলা বৈশাখের শুভেচ্ছা 🌸", "ঈদের শুভেচ্ছা 🌙 ঈদ মোবারক", "মহান বিজয় দিবসের শুভেচ্ছা 🇧🇩",
            "মহান স্বাধীনতা দিবসের শুভেচ্ছা 🇧🇩", "অমর একুশে, ভাষা শহীদদের প্রতি গভীর শ্রদ্ধা 🌹", "অভিনন্দন 🎊", "শুভকামনা রইলো 🌸", "পরীক্ষার জন্য অনেক শুভকামনা 📚",
            "নতুন চাকরির জন্য অভিনন্দন 🎉", "দ্রুত সুস্থ হয়ে উঠুন 🤲", "ধন্যবাদ 🙏", "অনেক অনেক ধন্যবাদ ❤️", "ভালো থাকবেন 💚", "শুভ যাত্রা ✈️"),
        "😂" to listOf("হাহাহা 😂", "কী বলো এসব! 🤣", "আমি তো পুরা অবাক 😳", "মামা, সেই রকম! 😎", "খাইছে আমারে 😵", "দুঃখ নিও না বন্ধু 🥲",
            "ঘুম পাচ্ছে 😴", "পেটে ইঁদুর দৌড়াচ্ছে 🐭🍛", "চলো চা খাই ☕", "আবার লোডশেডিং! 🕯️", "জ্যামে আটকা পড়ছি 🚗🚗🚗", "বাসায় কেউ নাই 😏",
            "টাকা নাই, শুধু ভালোবাসা আছে 💸❤️", "মন চায় উড়ে যাই 🕊️", "পরীক্ষা কালকে, পড়া শুরু আজকে রাতে 📚😅",
            "¯\\_(ツ)_/¯", "( ͡° ͜ʖ ͡°)", "(╯°□°)╯︵ ┻━┻", "ʕ•ᴥ•ʔ", "(っ◔◡◔)っ ♥", "ಠ_ಠ", "(⌐■_■)", "(｡♥‿♥｡)", "(ノ◕ヮ◕)ノ*:･ﾟ✧"),
        "🗳️" to listOf("আমার ভোট আমি দেব, যাকে খুশি তাকে দেব 🗳️", "ভোট দিন, দায়িত্ব পালন করুন 🗳️", "জয় বাংলা 🇧🇩", "বাংলাদেশ জিন্দাবাদ 🇧🇩",
            "গণতন্ত্র মুক্তি পাক ✊", "ন্যায়বিচার চাই ⚖️", "দুর্নীতিকে না বলুন 🚫", "শহীদদের প্রতি শ্রদ্ধা 🌹", "বাক্‌স্বাধীনতা সবার অধিকার 📢",
            "মানবাধিকার রক্ষা করুন 🤝", "দেশ আমাদের সবার 🇧🇩", "✊ 🗳️ ⚖️ 📢 🕊️ 🇧🇩"),
        "🤝" to listOf("রক্ত দিন, জীবন বাঁচান 🩸", "গাছ লাগান, পরিবেশ বাঁচান 🌳", "পরিষ্কার-পরিচ্ছন্ন থাকুন 🧹", "মাদককে না বলুন 🚭", "নারীর প্রতি সম্মান দেখান 🤝",
            "শিশুশ্রম বন্ধ করুন 🧒", "বাল্যবিবাহ বন্ধ করুন 🚫", "ট্রাফিক আইন মেনে চলুন 🚦", "অসহায়ের পাশে দাঁড়ান 🤲", "শীতার্তদের পাশে দাঁড়ান 🧥",
            "পানির অপচয় রোধ করুন 💧", "প্লাস্টিক কম ব্যবহার করুন ♻️", "বই পড়ুন, আলোকিত হোন 📚", "গুজবে কান দেবেন না 🚫📢"),
        "💬" to listOf("কেমন আছেন?", "ভালো আছি, আলহামদুলিল্লাহ। আপনি?", "কোথায় আছো?", "একটু ব্যস্ত আছি, পরে কথা বলি 📞", "ঠিক আছে 👍", "আসছি 🏃",
            "পৌঁছে গেছি ✅", "মিস করছি 🥺", "খেয়েছো? 🍛", "ফোন দিও 📞", "দুঃখিত 🙏", "কোনো সমস্যা নেই 😊", "অপেক্ষা করো ⏳", "ভালোবাসি ❤️")
    )
}

/**
 * v3.11 emoji grid: one continuous canvas with section headers (Recent, Smileys & Emotion … Flags).
 * Only the rows inside the visible clip are drawn, so 1 800+ emoji scroll smoothly; the touched cell is highlighted.
 */
class EmojiGrid(ctx: Context, private val onPick: (String) -> Unit) : View(ctx) {
    class Section(val title: String, val items: List<String>)
    var sections: List<Section> = emptyList(); set(v) { field = v; requestLayout(); invalidate() }
    /** v3.10 API kept: a single untitled section. */
    var items: List<String>
        get() = sections.flatMap { it.items }
        set(v) { sections = listOf(Section("", v)) }
    var textColor = 0xFF000000.toInt()
    var headerColor = 0xFF96988F.toInt()
    var pressColor = 0x22FFFFFF
    var headerFace: Typeface? = null
    private val cols = 8
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val bgp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = android.graphics.Rect()
    private val cellRect = RectF()
    private val headerH = Ui.dp(ctx, 30f).toFloat()
    private var tops = FloatArray(0)      // y of each section's header
    private val cell get() = width / cols.toFloat()

    private fun layoutTops(w: Int): Float {
        val c = w / cols.toFloat(); var y = 0f
        tops = FloatArray(sections.size)
        sections.forEachIndexed { i, s -> tops[i] = y; y += (if (s.title.isEmpty()) 0f else headerH) + ((s.items.size + cols - 1) / cols) * c }
        return y
    }
    /** Top of section [i] in this view's coordinates (for the category tabs). */
    fun sectionTop(i: Int): Int = tops.getOrNull(i)?.toInt() ?: 0
    /** Section shown at scroll position [y]. */
    fun sectionAt(y: Int): Int { var r = 0; for (i in tops.indices) if (tops[i] <= y + 2) r = i; return r }

    override fun onMeasure(w: Int, h: Int) {
        val W = MeasureSpec.getSize(w)
        setMeasuredDimension(W, layoutTops(W).toInt().coerceAtLeast(1))
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutTops(w) }

    override fun onDraw(c: Canvas) {
        if (!c.getClipBounds(clip)) clip.set(0, 0, width, height)
        val ce = cell
        p.textSize = ce * 0.62f; p.color = textColor
        hp.textSize = Ui.dp(context, 13f).toFloat(); hp.color = headerColor; hp.typeface = headerFace
        val base = -(p.descent() + p.ascent()) / 2
        for ((si, s) in sections.withIndex()) {
            var y = tops.getOrElse(si) { 0f }
            val hh = if (s.title.isEmpty()) 0f else headerH
            val rows = (s.items.size + cols - 1) / cols
            if (y > clip.bottom) break
            if (y + hh + rows * ce < clip.top) continue
            if (hh > 0) c.drawText(s.title, Ui.dp(context, 12f).toFloat(), y + hh * 0.68f, hp)
            y += hh
            val r0 = ((clip.top - y) / ce).toInt().coerceAtLeast(0)
            val r1 = minOf(rows - 1, ((clip.bottom - y) / ce).toInt())
            for (r in r0..r1) for (col in 0 until cols) {
                val i = r * cols + col; if (i >= s.items.size) break
                val cx = col * ce + ce / 2; val cy = y + r * ce + ce / 2
                if (si == downSec && i == downIdx) {
                    bgp.color = pressColor; cellRect.set(cx - ce * 0.46f, cy - ce * 0.46f, cx + ce * 0.46f, cy + ce * 0.46f)
                    c.drawRoundRect(cellRect, ce * 0.2f, ce * 0.2f, bgp)
                }
                c.drawText(s.items[i], cx, cy + base, p)
            }
        }
    }

    private var dx = 0f; private var dy = 0f
    private var downSec = -1; private var downIdx = -1
    private fun hit(x: Float, y: Float): Pair<Int, Int>? {
        val ce = cell
        for (si in sections.indices.reversed()) {
            val t = tops.getOrElse(si) { 0f }
            if (y < t) continue
            val s = sections[si]; val yy = y - t - (if (s.title.isEmpty()) 0f else headerH)
            if (yy < 0) return null
            val i = (yy / ce).toInt() * cols + (x / ce).toInt().coerceIn(0, cols - 1)
            return if (i < s.items.size) si to i else null
        }
        return null
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dx = e.x; dy = e.y; hit(e.x, e.y)?.let { downSec = it.first; downIdx = it.second; invalidate() } }
            MotionEvent.ACTION_MOVE -> if (downSec >= 0 && (kotlin.math.abs(e.y - dy) > cell / 3 || kotlin.math.abs(e.x - dx) > cell / 3)) { downSec = -1; invalidate() }
            MotionEvent.ACTION_UP -> {
                if (downSec >= 0 && kotlin.math.abs(e.y - dy) < cell / 3 && kotlin.math.abs(e.x - dx) < cell / 3)
                    sections.getOrNull(downSec)?.items?.getOrNull(downIdx)?.let(onPick)
                if (downSec >= 0) { downSec = -1; invalidate() }
            }
            MotionEvent.ACTION_CANCEL -> if (downSec >= 0) { downSec = -1; invalidate() }
        }
        return true
    }
}

object Ui {
    var bangla: Typeface? = null
    private val fonts = HashMap<String, Typeface?>()
    val bnFonts = linkedMapOf("tiro" to "TiroBangla.ttf", "hind" to "HindSiliguri-Medium.ttf", "atma" to "Atma-Medium.ttf", "mina" to "Mina-Regular.ttf", "galada" to "Galada-Regular.ttf")
    fun bnFont(ctx: Context, name: String): Typeface? = fonts.getOrPut(name) {
        runCatching { Typeface.createFromAsset(ctx.assets, "fonts/" + (bnFonts[name] ?: bnFonts["tiro"]!!)) }.getOrNull()
    }
    fun dp(ctx: Context, v: Float) = (v * ctx.resources.displayMetrics.density).toInt()
    fun bg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    fun bgStroke(color: Int, radius: Float, strokeColor: Int, w: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius; setStroke(w, strokeColor) }
    fun chip(ctx: Context, t: String, th: Theme, size: Float = 16f, bold: Boolean = false): TextView = TextView(ctx).apply {
        text = t; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, size); gravity = Gravity.CENTER
        typeface = if (bangla != null && t.any { it in '\u0980'..'\u09FF' }) bangla else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setPadding(dp(ctx, 12f), 0, dp(ctx, 12f), 0); isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
        isClickable = true
    }
    fun icon(ctx: Context, res: Int, tint: Int, onClick: () -> Unit): ImageView = ImageView(ctx).apply {
        setImageResource(res); setColorFilter(tint); scaleType = ImageView.ScaleType.CENTER
        isClickable = true; setOnClickListener { onClick() }
        val out = android.util.TypedValue(); ctx.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
        if (out.resourceId != 0) setBackgroundResource(out.resourceId)
    }
}

/** Row of the user's most-used emoji above the keys; the last cell opens the full emoji panel. */
class EmojiStrip(ctx: Context, private val th: Theme, private val hRow: Int, private val onPick: (String) -> Unit,
                 private val onMore: () -> Unit) : View(ctx) {
    private var items: List<String> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed = -1
    fun setEmoji(l: List<String>) { if (l != items) { items = l; invalidate() } }
    private val cells get() = items.size + 1
    override fun onDraw(c: Canvas) {
        c.drawColor(th.bg)
        val cw = width / cells.toFloat(); val cy = height / 2f
        if (pressed >= 0) { dot.color = th.keyPressed; val r = RectF(pressed * cw + 4, 4f, (pressed + 1) * cw - 4, height - 4f); c.drawRoundRect(r, height / 2f, height / 2f, dot) }
        p.textSize = height * 0.55f
        items.forEachIndexed { i, e -> c.drawText(e, i * cw + cw / 2, cy - (p.descent() + p.ascent()) / 2, p) }
        dot.color = th.hint; val mx = items.size * cw + cw / 2; val r = height * 0.045f
        for (k in -1..1) c.drawCircle(mx + k * r * 3.2f, cy, r, dot)
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = (e.x / (width / cells.toFloat())).toInt().coerceIn(0, cells - 1)
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { pressed = i; invalidate() }
            MotionEvent.ACTION_UP -> { pressed = -1; invalidate(); if (i < items.size) onPick(items[i]) else onMore() }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true
    }
}

/** Candidate strip / toolbar on top of the keyboard (Onyx pill style). */
class CandidateBar(private val ctx: Context, private val th: Theme, private val hBar: Int,
                   private val onPick: (Int) -> Unit, private val onTool: (String) -> Unit,
                   private val onRemove: (Int) -> Unit, private val showLogo: Boolean = true) : LinearLayout(ctx) {
    private val logoW = if (showLogo) Ui.dp(ctx, 42f) else 0
    private val menuBtn = Ui.icon(ctx, R.drawable.lc_layout_grid, th.accent) { toggle() }
    private val scroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
    private val list = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private var toolsShown = false
    private var lastWords: List<String> = emptyList()
    private var lastDefault = -1
    var incognito = false
    /** v3.12: width the bar lays its chips out for (the floating keyboard is narrower than the screen); 0 = screen width */
    var availW = 0
    private val screenW get() = if (availW > 0) availW else resources.displayMetrics.widthPixels

    init {
        orientation = HORIZONTAL; setBackgroundColor(th.strip); gravity = Gravity.CENTER_VERTICAL
        if (showLogo) {
            // MatraKi brand mark on the left edge (decorative, not clickable)
            val logo = ImageView(ctx).apply {
                setImageResource(R.drawable.logo); scaleType = ImageView.ScaleType.FIT_CENTER
                val p = Ui.dp(ctx, 7f); setPadding(Ui.dp(ctx, 9f), p, Ui.dp(ctx, 3f), p)
                contentDescription = "MatraKi"; isClickable = false; isFocusable = false
            }
            addView(logo, LayoutParams(logoW, hBar))
        }
        addView(menuBtn, LayoutParams(Ui.dp(ctx, 46f), hBar))
        scroll.addView(list, LayoutParams(LayoutParams.WRAP_CONTENT, hBar))
        addView(scroll, LayoutParams(0, hBar, 1f))
        showTools()
    }

    private fun toggle() { if (toolsShown && lastWords.isNotEmpty()) showCandidates(lastWords, lastDefault) else showTools() }

    // v3.11: chips are reused (no new views per keystroke); the first three share the visible width
    // (Gboard style) and the rest, up to 8+ candidates, scroll horizontally.
    private val pool = ArrayList<TextView>()
    private val defBg by lazy { Ui.bg(th.accent, hBar / 2f) }
    private fun chipAt(i: Int): TextView {
        while (pool.size <= i) {
            val k = pool.size
            pool.add(Ui.chip(ctx, "", th, 17f).apply {
                setOnClickListener { onPick(k) }
                setOnLongClickListener { onRemove(k); true }
            })
        }
        return pool[i]
    }

    fun showCandidates(words: List<String>, default: Int) {
        lastWords = words; lastDefault = default
        if (words.isEmpty()) { showTools(); return }
        toolsShown = false; menuBtn.setImageResource(R.drawable.lc_layout_grid)
        list.removeAllViews()
        val pad = Ui.dp(ctx, 6f)
        val avail = screenW - Ui.dp(ctx, 46f) - logoW
        val third = avail / 3 - pad
        words.forEachIndexed { i, w ->
            val tv = chipAt(i)
            val t = w.replace('\n', ' ').let { if (it.length > 28) it.take(26) + "…" else it }
            tv.text = t
            tv.typeface = if (Ui.bangla != null && t.any { it in '\u0980'..'\u09FF' }) Ui.bangla else if (i == default) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            if (i == default) { tv.setTextColor(th.accentText); tv.background = defBg } else { tv.setTextColor(th.text); tv.background = null }
            tv.minWidth = if (words.size <= 3) avail / words.size - pad else third
            tv.minimumWidth = tv.minWidth
            list.addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, hBar - pad * 2).apply { setMargins(pad / 2, pad, pad / 2, pad) })
        }
        scroll.scrollTo(0, 0)
    }

    var fancyOn = false
    fun showTools() {
        toolsShown = true; menuBtn.setImageResource(R.drawable.lc_chevron_left)
        list.removeAllViews()
        val tools = listOf(R.drawable.lc_smile to "emoji", R.drawable.lc_clipboard to "clip", R.drawable.lc_mic to "mic", R.drawable.lc_languages to "translate",
            R.drawable.lc_hand to "onehand", R.drawable.lc_settings to "settings")
        // spread evenly so every tool fits on screen without scrolling
        val cell = maxOf(Ui.dp(ctx, 34f), (screenW - Ui.dp(ctx, 46f) - logoW) / tools.size)
        val dot = minOf(Ui.dp(ctx, 36f), cell - Ui.dp(ctx, 2f))
        tools.forEach { (res, id) ->
            val active = false
            val box = FrameLayout(ctx)
            val ic = Ui.icon(ctx, res, if (active) th.accent else th.text) { onTool(id) }.apply {
                alpha = if (active) 1f else 0.82f
                background = if (active) Ui.bg((th.accent and 0x00FFFFFF) or 0x2E000000, dot / 2f) else Ui.bg(0, dot / 2f)
                val pad = Ui.dp(ctx, 8f); setPadding(pad, pad, pad, pad); scaleType = ImageView.ScaleType.FIT_CENTER
            }
            box.addView(ic, FrameLayout.LayoutParams(dot, dot, Gravity.CENTER))
            list.addView(box, LayoutParams(cell, hBar))
        }
    }
}

/** Clipboard history panel. */
class ClipPanel(ctx: Context, th: Theme, height: Int, prefs: Prefs, onPaste: (String) -> Unit, onBack: () -> Unit) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg)
        val d = { v: Float -> Ui.dp(ctx, v) }
        val headH = d(46f)
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(4f), 0, d(4f), 0) }
        head.addView(Ui.icon(ctx, R.drawable.lc_chevron_left, th.text) { onBack() }.apply { val pd = d(11f); setPadding(pd, pd, pd, pd); scaleType = ImageView.ScaleType.FIT_CENTER }, LayoutParams(d(42f), headH))
        val title = TextView(ctx).apply { setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Ui.bangla; gravity = Gravity.CENTER_VERTICAL }
        head.addView(title, LayoutParams(0, headH, 1f))
        val body = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(d(8f), d(2f), d(8f), d(10f)) }
        fun fill() {
            body.removeAllViews()
            prefs.pruneClips()
            val pins = prefs.pins
            val items = pins.map { it to true } + prefs.clips.filter { it !in pins }.map { it to false }
            title.text = if (items.isEmpty()) "  ক্লিপবোর্ড" else "  ক্লিপবোর্ড  ·  ${items.size}"
            if (items.isEmpty()) {
                val empty = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER; setPadding(0, d(28f), 0, 0) }
                empty.addView(ImageView(ctx).apply { setImageResource(R.drawable.lc_clipboard_paste); setColorFilter(th.hint); alpha = 0.7f }, LayoutParams(d(36f), d(36f)))
                empty.addView(TextView(ctx).apply { text = "কিছু কপি করলে এখানে দেখাবে"; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); typeface = Ui.bangla; gravity = Gravity.CENTER; setPadding(0, d(10f), 0, d(2f)) })
                empty.addView(TextView(ctx).apply { text = "ট্যাপ করলে পেস্ট · পিন দিয়ে স্থায়ী রাখুন"; setTextColor(th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); typeface = Ui.bangla; gravity = Gravity.CENTER })
                body.addView(empty, LayoutParams(-1, -2)); return
            }
            var row: LinearLayout? = null
            items.forEachIndexed { idx, (c, pinned) ->
                if (idx % 2 == 0) { row = LinearLayout(ctx).apply { orientation = HORIZONTAL }; body.addView(row, LayoutParams(-1, -2).apply { topMargin = d(8f) }) }
                val card = LinearLayout(ctx).apply {
                    orientation = VERTICAL
                    background = Ui.bgStroke(th.key, d(14f).toFloat(), if (pinned) th.accent else th.border, d(1f))
                    setPadding(d(12f), d(10f), d(6f), d(7f))
                    isClickable = true; setOnClickListener { onPaste(c) }
                }
                card.addView(TextView(ctx).apply {
                    text = c.trim(); setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); typeface = Ui.bangla
                    maxLines = 4; ellipsize = TextUtils.TruncateAt.END; minLines = 2
                }, LayoutParams(-1, -2).apply { rightMargin = d(6f) })
                val foot = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                foot.addView(TextView(ctx).apply { text = if (pinned) "পিন করা" else "${c.length} অক্ষর"; setTextColor(if (pinned) th.accent else th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Ui.bangla }, LayoutParams(0, -2, 1f))
                // small modern icon buttons: soft circular chip, thin Lucide glyph
                fun mini(res: Int, tint: Int, bg: Int, act: () -> Unit) = Ui.icon(ctx, res, tint) { act() }.apply {
                    val pd = d(6.5f); setPadding(pd, pd, pd, pd); scaleType = ImageView.ScaleType.FIT_CENTER
                    background = Ui.bg(bg, d(13f).toFloat())
                }
                foot.addView(mini(if (pinned) R.drawable.lc_pin_off else R.drawable.lc_pin, if (pinned) th.accentText else th.hint,
                    if (pinned) th.accent else (th.special and 0x00FFFFFF) or 0x99000000.toInt()) {
                    prefs.pins = if (pinned) prefs.pins - c else listOf(c) + prefs.pins; fill()
                }, LayoutParams(d(26f), d(26f)).apply { rightMargin = d(5f) })
                foot.addView(mini(R.drawable.lc_x, th.hint, (th.special and 0x00FFFFFF) or 0x99000000.toInt()) {
                    prefs.pins = prefs.pins - c; prefs.removeClip(c); fill()
                }, LayoutParams(d(26f), d(26f)).apply { rightMargin = d(2f) })
                card.addView(foot, LayoutParams(-1, -2))
                row!!.addView(card, LayoutParams(0, -1, 1f).apply { if (idx % 2 == 0) rightMargin = d(4f) else leftMargin = d(4f) })
            }
            if (items.size % 2 == 1) row?.addView(View(ctx), LayoutParams(0, 1, 1f).apply { leftMargin = d(4f) })
        }
        head.addView(Ui.icon(ctx, R.drawable.lc_trash_2, th.hint) {
            prefs.clearClips(keepPinned = true); fill()
        }.apply { val pd = d(11f); setPadding(pd, pd, pd, pd); scaleType = ImageView.ScaleType.FIT_CENTER }, LayoutParams(d(42f), headH))
        addView(head, LayoutParams(-1, headH))
        val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(body) }
        addView(sv, LayoutParams(-1, height - headH))
        fill()
    }
}

/** Emoji panel: recents, Bangladesh, emoji categories and Bangla phrase packs (সালাম, শুভেচ্ছা, ফানি, রাজনৈতিক, সামাজিক, কুশল). */
/**
 * v3.11 emoji panel: Unicode-standard categories in one scrolling grid with Bangla section headers, recents first,
 * an icon tab bar that jumps to each section (and follows the scroll), skin tone applied, search via the bar (emoji_kw),
 * plus the Bangla phrase / kaomoji tabs at the end.
 */
class EmojiPanel(ctx: Context, th: Theme, height: Int, prefs: Prefs, onEmoji: (String) -> Unit,
                 onDelete: () -> Unit, onBack: () -> Unit, onSearch: () -> Unit = {}) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg)
        val en = prefs.uiEnglish
        val tabs = LinearLayout(ctx).apply { orientation = HORIZONTAL; setPadding(Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f), 0) }
        val tabScroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(tabs) }
        val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isFillViewport = false }
        val grid = EmojiGrid(ctx) { e ->
            onEmoji(e)
            if (!prefs.incognito) prefs.recentEmoji = (listOf(e) + prefs.recentEmoji.filter { it != e }).take(32)
        }
        grid.textColor = th.text; grid.headerColor = th.hint; grid.headerFace = Ui.bangla
        grid.pressColor = (th.accent and 0x00FFFFFF) or 0x33000000
        val tone = prefs.skinTone
        val cats = EmojiData.categories(ctx)
        val secs = ArrayList<EmojiGrid.Section>(); val secIcons = ArrayList<Int>()
        val recent = prefs.recentEmoji
        if (recent.isNotEmpty()) { secs.add(EmojiGrid.Section(if (en) "Recent" else "সাম্প্রতিক", recent.map { EmojiData.skin(ctx, it, tone) })); secIcons.add(R.drawable.lc_clock) }
        for (c in cats) { secs.add(EmojiGrid.Section(if (en) c.en else c.bn, if (tone > 0) c.items.map { EmojiData.skin(ctx, it, tone) } else c.items)); secIcons.add(c.icon) }
        // the v3.10 Bangladesh picks stay as the last section
        EmojiData.cats.firstOrNull()?.let { (_, l) -> secs.add(EmojiGrid.Section(if (en) "Bangladesh" else "বাংলাদেশ", l)); secIcons.add(R.drawable.lc_heart) }
        grid.sections = secs
        val phrases = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 4f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f)) }
        var gridShown = false
        val tabViews = ArrayList<View>()
        var selected = -1
        fun select(i: Int) {
            if (i == selected) return
            selected = i
            tabViews.forEachIndexed { j, v -> v.background = if (i == j) Ui.bg(th.keyPressed, Ui.dp(ctx, 18f).toFloat()) else null; v.alpha = if (i == j) 1f else 0.72f }
            tabViews.getOrNull(i)?.let { v -> tabScroll.post { tabScroll.smoothScrollTo((v.left - tabScroll.width / 2 + v.width / 2).coerceAtLeast(0), 0) } }
        }
        fun showGridAt(sec: Int) {
            if (!gridShown) { sv.removeAllViews(); sv.addView(grid); gridShown = true }
            sv.post { sv.scrollTo(0, grid.sectionTop(sec)) }
        }
        fun showPhrases(list: List<String>) {
            phrases.removeAllViews()
            list.forEach { t ->
                phrases.addView(TextView(ctx).apply {
                    text = t; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); typeface = Ui.bangla ?: Typeface.DEFAULT
                    background = Ui.bg(th.key, Ui.dp(ctx, 12f).toFloat()); setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 10f), Ui.dp(ctx, 14f), Ui.dp(ctx, 10f))
                    setOnClickListener { onEmoji(t) }
                }, LayoutParams(-1, -2).apply { setMargins(0, Ui.dp(ctx, 3f), 0, Ui.dp(ctx, 3f)) })
            }
            sv.removeAllViews(); sv.addView(phrases); gridShown = false; sv.scrollTo(0, 0)
        }
        val lp = { LayoutParams(Ui.dp(ctx, 42f), Ui.dp(ctx, 36f)).apply { setMargins(Ui.dp(ctx, 1f), Ui.dp(ctx, 3f), Ui.dp(ctx, 1f), Ui.dp(ctx, 3f)) } }
        tabs.addView(Ui.icon(ctx, R.drawable.lc_search, th.accent) { onSearch() }.apply { val pd = Ui.dp(ctx, 8f); setPadding(pd, pd, pd, pd); scaleType = ImageView.ScaleType.FIT_CENTER }, lp())
        secIcons.forEachIndexed { i, res ->
            val iv = Ui.icon(ctx, res, th.text) { select(i); showGridAt(i) }.apply {
                val pd = Ui.dp(ctx, 8.5f); setPadding(pd, pd, pd, pd); scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = secs[i].title
            }
            tabViews.add(iv); tabs.addView(iv, lp())
        }
        // Bangla phrases and kaomoji (text, not emoji) after the emoji categories
        val phraseStart = tabViews.size
        PhraseData.cats.forEachIndexed { k, (icon, l) ->
            val chip = Ui.chip(ctx, icon, th, 17f).apply { setOnClickListener { select(phraseStart + k); showPhrases(l) } }
            tabViews.add(chip); tabs.addView(chip, LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 36f)).apply { setMargins(Ui.dp(ctx, 1f), Ui.dp(ctx, 3f), Ui.dp(ctx, 1f), Ui.dp(ctx, 3f)) })
        }
        // the highlighted tab follows the scroll
        sv.setOnScrollChangeListener { _, _, y, _, _ -> if (gridShown) select(grid.sectionAt(y)) }
        sv.addView(grid); gridShown = true
        select(0)
        addView(tabScroll, LayoutParams(-1, Ui.dp(ctx, 42f)))
        addView(sv, LayoutParams(-1, height - Ui.dp(ctx, 42f) - Ui.dp(ctx, 46f)))
        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val r = Ui.dp(ctx, 10f).toFloat()
        bottom.addView(Ui.chip(ctx, "ABC", th, 15f, true).apply { background = Ui.bg(th.special, r); setOnClickListener { onBack() } }, LayoutParams(0, Ui.dp(ctx, 40f), 1.5f).apply { setMargins(6, 3, 6, 3) })
        bottom.addView(Ui.chip(ctx, "␣", th, 15f).apply { background = Ui.bg(th.key, r); setOnClickListener { onEmoji(" ") } }, LayoutParams(0, Ui.dp(ctx, 40f), 5f).apply { setMargins(6, 3, 6, 3) })
        bottom.addView(Ui.chip(ctx, "⌫", th, 18f).apply { background = Ui.bg(th.special, r); setOnClickListener { onDelete() } }, LayoutParams(0, Ui.dp(ctx, 40f), 1.5f).apply { setMargins(6, 3, 6, 3) })
        addView(bottom, LayoutParams(-1, Ui.dp(ctx, 46f)))
    }
}

/** Text editing panel: arrows, select, copy, cut, paste, select all, case changer, digit converter, word count, date/time. */
class EditPanel(ctx: Context, th: Theme, height: Int, isSelecting: () -> Boolean, onAction: (String) -> Unit, onBack: () -> Unit) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg); setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 4f), Ui.dp(ctx, 6f), Ui.dp(ctx, 4f))
        val rows = listOf(
            listOf("⇤ শুরু" to "home", "▲" to "up", "শেষ ⇥" to "end"),
            listOf("◀" to "left", "সিলেক্ট" to "select", "▶" to "right"),
            listOf("সব সিলেক্ট" to "selectall", "▼" to "down", "কাট" to "cut"),
            listOf("কপি" to "copy", "পেস্ট" to "paste", "⌫" to "del"),
            listOf("Aa কেস" to "case", "১২৩ ⇄ 123" to "digits", "শব্দ গণনা" to "count"),
            listOf("তারিখ" to "date", "সময়" to "time", "ABC" to "back")
        )
        val rowH = (height - Ui.dp(ctx, 8f)) / rows.size
        val r = Ui.dp(ctx, 8f).toFloat()
        var selChip: TextView? = null
        fun paintSel() { selChip?.apply { val on = isSelecting(); background = Ui.bg(if (on) th.accent else th.special, r); setTextColor(if (on) th.accentText else th.text) } }
        rows.forEach { row ->
            val ll = LinearLayout(ctx).apply { orientation = HORIZONTAL }
            row.forEach { (label, id) ->
                val chip = Ui.chip(ctx, label, th, if (label.length > 8) 14f else 15.5f, id == "back").apply {
                    background = Ui.bg(if (id == "back") th.special else th.key, r)
                    setOnClickListener { if (id == "back") onBack() else { onAction(id); if (id == "select") paintSel() } }
                }
                if (id == "select") selChip = chip
                ll.addView(chip, LayoutParams(0, rowH - Ui.dp(ctx, 5f), 1f).apply { setMargins(Ui.dp(ctx, 3f), Ui.dp(ctx, 2.5f), Ui.dp(ctx, 3f), Ui.dp(ctx, 2.5f)) })
            }
            addView(ll)
        }
        paintSel()
    }
}


/** Calculator panel: type a sum, see the answer live, insert the result or the whole line. */
class CalcPanel(ctx: Context, th: Theme, height: Int, bnDigits: Boolean, onInsert: (String) -> Unit, onBack: () -> Unit) : LinearLayout(ctx) {
    private val expr = StringBuilder()
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg); setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 4f), Ui.dp(ctx, 6f), Ui.dp(ctx, 4f))
        val dispH = Ui.dp(ctx, 52f)
        val disp = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL; background = Ui.bg(th.special, Ui.dp(ctx, 12f).toFloat()); setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0) }
        val exprTv = TextView(ctx).apply { setTextColor(th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); gravity = Gravity.END; isSingleLine = true }
        val resTv = TextView(ctx).apply { setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f); gravity = Gravity.END; isSingleLine = true; typeface = Typeface.DEFAULT_BOLD }
        disp.addView(exprTv); disp.addView(resTv)
        addView(disp, LayoutParams(-1, dispH).apply { bottomMargin = Ui.dp(ctx, 4f) })
        fun result(): String? = SmartTools.calc(expr.toString().replace('×', '*').replace('÷', '/').replace('−', '-'))?.let { SmartTools.fmt(it, bnDigits) }
        fun refresh() { exprTv.text = expr.toString().ifEmpty { "0" }; resTv.text = result()?.let { "= $it" } ?: "" }
        refresh()
        val rows = listOf(listOf("C", "(", ")", "⌫"), listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"), listOf("1", "2", "3", "−"), listOf("0", ".", "%", "+"), listOf("ABC", "↵ লাইন", "= বসান"))
        val rowH = (height - dispH - Ui.dp(ctx, 14f)) / rows.size
        val r = Ui.dp(ctx, 10f).toFloat()
        rows.forEach { row ->
            val line = LinearLayout(ctx).apply { orientation = HORIZONTAL }
            row.forEach { k ->
                val special = k !in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ".")
                val primary = k == "= বসান"
                val tv = Ui.chip(ctx, k, th, if (k.length > 2) 14f else 19f, primary).apply {
                    background = Ui.bg(if (primary) th.accent else if (special) th.special else th.key, r)
                    if (primary) setTextColor(th.accentText)
                    setOnClickListener {
                        when (k) {
                            "C" -> expr.clear()
                            "⌫" -> if (expr.isNotEmpty()) expr.setLength(expr.length - 1)
                            "ABC" -> { onBack(); return@setOnClickListener }
                            "= বসান" -> { result()?.let { onInsert(it) }; return@setOnClickListener }
                            "↵ লাইন" -> { result()?.let { onInsert(expr.toString() + " = " + it) }; return@setOnClickListener }
                            else -> expr.append(k)
                        }
                        refresh()
                    }
                }
                line.addView(tv, LayoutParams(0, -1, if (row.size == 3) 4f / 3f else 1f).apply { setMargins(Ui.dp(ctx, 3f), Ui.dp(ctx, 3f), Ui.dp(ctx, 3f), Ui.dp(ctx, 3f)) })
            }
            addView(line, LayoutParams(-1, rowH))
        }
    }
}
