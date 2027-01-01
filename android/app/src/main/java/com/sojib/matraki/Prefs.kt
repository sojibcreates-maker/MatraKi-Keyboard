package com.sojib.matraki

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

class Theme(val bg: Int, val key: Int, val keyPressed: Int, val special: Int, val text: Int, val hint: Int,
            val accent: Int, val accentText: Int, val strip: Int, val shadow: Int, val border: Int = 0, val dark: Boolean = true,
            /** v3.15: second background colour (vertical gradient, 0 = solid), procedural art id ([ThemeArt]) and its two ink colours */
            val bg2: Int = 0, val art: Int = 0, val ink1: Int = 0, val ink2: Int = 0,
            /** v4.5: opacity of the toolbar strip over an art / gradient background ([Themes.overlay]) */
            val stripA: Int = 0x70)

object Themes {
    private fun t(bg: Long, key: Long, kp: Long, sp: Long, tx: Long, hint: Long, acc: Long, accT: Long, strip: Long, sh: Long, br: Long, dark: Boolean) =
        Theme(bg.toInt(), key.toInt(), kp.toInt(), sp.toInt(), tx.toInt(), hint.toInt(), acc.toInt(), accT.toInt(), strip.toInt(), sh.toInt(), br.toInt(), dark)
    // Onyx Design System (MatraKi): Dark Onyx / Light Paper, brass accent
    val onyx = Theme(0xFF0A0B0C.toInt(), 0xFF191C1F.toInt(), 0xFF2C3033.toInt(), 0xFF121416.toInt(), 0xFFF2EEE6.toInt(), 0xFF96988F.toInt(),
        0xFFC9A961.toInt(), 0xFF15130E.toInt(), 0xFF0E1012.toInt(), 0x66000000, 0xFF2C3033.toInt(), true)
    val paper = Theme(0xFFEDE9E0.toInt(), 0xFFFAF8F3.toInt(), 0xFFEFE6D1.toInt(), 0xFFE2DCCF.toInt(), 0xFF1A1A18.toInt(), 0xFF6E6A60.toInt(),
        0xFF8A6A2F.toInt(), Color.WHITE, 0xFFF1EDE4.toInt(), 0x22000000, 0xFFD8D1C2.toInt(), false)
    /** v4.0 default look (mock-up «কীবোর্ড — হালকা / গাঢ়»): cool grey page, white rounded keys, blue accent. */
    val m4Light = Theme(0xFFE8EBF1.toInt(), 0xFFFFFFFF.toInt(), 0xFFD9DFE8.toInt(), 0xFFD3D9E2.toInt(), 0xFF1B1F27.toInt(), 0xFF5F6875.toInt(),
        0xFF1A73E8.toInt(), Color.WHITE, 0xFFEEF1F5.toInt(), 0x1A000000, 0xFFD7DCE4.toInt(), false)
    val m4Dark = Theme(0xFF16181D.toInt(), 0xFF2B2F37.toInt(), 0xFF3B414B.toInt(), 0xFF3A3F48.toInt(), 0xFFF1F3F7.toInt(), 0xFF9AA3B0.toInt(),
        0xFF5AAEFF.toInt(), 0xFF0B1220.toInt(), 0xFF1B1E24.toInt(), 0x55000000, 0xFF343943.toInt(), true)
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = ((((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt() and 255) shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
    fun lum(c: Int) = (0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)) / 255.0
    fun custom(bg: Int, key: Int, text: Int, accent: Int): Theme {
        val dark = lum(bg) < 0.5
        return Theme(bg, key, mix(key, text, 0.16f), mix(key, bg, 0.45f), text, mix(text, bg, 0.42f), accent,
            if (lum(accent) > 0.55) 0xFF15130E.toInt() else Color.WHITE, mix(bg, key, 0.35f), if (dark) 0x66000000 else 0x22000000, mix(key, text, 0.12f), dark)
    }
    /** v3.15 art / gradient theme: bg→bg2 vertical gradient with [art] drawn by [ThemeArt] in ink1 / ink2. */
    private fun art(bg: Long, bg2: Long, key: Long, tx: Long, hint: Long, acc: Long, accT: Long, dark: Boolean, art: Int, ink1: Long, ink2: Long): Theme {
        val b = bg.toInt(); val k = key.toInt(); val t = tx.toInt()
        return Theme(b, k, mix(k, t, if (dark) 0.18f else 0.10f), mix(k, b, if (dark) 0.40f else 0.30f), t, hint.toInt(), acc.toInt(), accT.toInt(),
            mix(b, k, 0.5f), if (dark) 0x55000000 else 0x1A000000, mix(k, t, if (dark) 0.14f else 0.10f), dark, bg2.toInt(), art, ink1.toInt(), ink2.toInt())
    }
    /** v4.5 shapla themes: [art] plus an own toolbar strip colour [strip] at opacity [stripA] (0 = the usual mix). */
    private fun sart(bg: Long, bg2: Long, key: Long, tx: Long, hint: Long, acc: Long, accT: Long, dark: Boolean, art: Int, ink1: Long, ink2: Long, strip: Long, stripA: Int): Theme {
        val b = art(bg, bg2, key, tx, hint, acc, accT, dark, art, ink1, ink2)
        return Theme(b.bg, b.key, b.keyPressed, b.special, b.text, b.hint, b.accent, b.accentText, if (strip == 0L) b.strip else strip.toInt(), b.shadow, b.border, b.dark,
            b.bg2, b.art, b.ink1, b.ink2, stripA)
    }
    /** Brighter top of a filled key's gradient (number row). */
    fun lift(key: Int, text: Int, dark: Boolean): Int = (key and 0xFF000000.toInt()) or (mix(key, text, if (dark) 0.12f else 0.05f) and 0x00FFFFFF)
    /** Gradient / art themes: see-through keys over the picture (high alpha keeps text readable). */
    fun overlay(b: Theme): Theme {
        if (b.bg2 == 0 && b.art == 0) return b
        fun g(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
        return Theme(0, g(b.key, KEY_A), g(b.keyPressed, 0xF2), g(b.special, SPECIAL_A), b.text, b.hint, b.accent, b.accentText, g(b.strip, b.stripA), 0, g(b.border, 0x90), b.dark,
            b.bg2, b.art, b.ink1, b.ink2, b.stripA)
    }
    const val KEY_A = 0xE2
    const val SPECIAL_A = 0xDA
    val all = linkedMapOf(
        "auto" to ("অটো · হালকা/গাঢ়" to m4Light),
        "m4_light" to ("মাত্রা-কী হালকা" to m4Light),
        "m4_dark" to ("মাত্রা-কী গাঢ়" to m4Dark),
        "onyx" to ("Dark Onyx" to onyx),
        "paper" to ("Light Paper" to paper),
        "amoled" to ("AMOLED কালো" to Theme(Color.BLACK, 0xFF141414.toInt(), 0xFF2A2A2A.toInt(), 0xFF0B0B0B.toInt(), 0xFFEDEDED.toInt(), 0xFF8A8A8A.toInt(), 0xFFC9A961.toInt(), Color.BLACK, Color.BLACK, 0, 0xFF222222.toInt(), true)),
        "green" to ("সবুজ বাংলা" to Theme(0xFF06281F.toInt(), 0xFF0C3B2E.toInt(), 0xFF13533F.toInt(), 0xFF082F25.toInt(), 0xFFF2EEE6.toInt(), 0xFF8FB8A8.toInt(), 0xFFD96A55.toInt(), Color.WHITE, 0xFF052219.toInt(), 0x44000000, 0xFF164A3A.toInt(), true)),
        "rose" to ("গোলাপি" to t(0xFFF3E9EA, 0xFFFFFFFF, 0xFFF6D3D7, 0xFFF0D5D8, 0xFF9E2A38, 0xFFB57A82, 0xFFE85A6A, 0xFFFFFFFF, 0xFFF8F0F1, 0x18000000, 0xFFEBD8DA, false)),
        "sky" to ("আকাশি" to t(0xFFE6EEF6, 0xFFFFFFFF, 0xFFCFE0F2, 0xFFD3E1EF, 0xFF15304D, 0xFF6C819A, 0xFF1F6FD1, 0xFFFFFFFF, 0xFFF0F5FA, 0x18000000, 0xFFD2DEEA, false)),
        "mint" to ("পুদিনা" to t(0xFFE5F1EC, 0xFFFFFFFF, 0xFFCDE7DC, 0xFFD2E6DD, 0xFF153A2E, 0xFF6A8A7E, 0xFF14876A, 0xFFFFFFFF, 0xFFEFF7F3, 0x18000000, 0xFFD0E2DA, false)),
        "lavender" to ("ল্যাভেন্ডার" to t(0xFFECE8F5, 0xFFFFFFFF, 0xFFDCD3F0, 0xFFDDD6EE, 0xFF2D2148, 0xFF7E7596, 0xFF7651C9, 0xFFFFFFFF, 0xFFF4F1FA, 0x18000000, 0xFFDCD5EC, false)),
        "sand" to ("বালুকা" to t(0xFFF1E6D3, 0xFFFFFBF3, 0xFFEBD7B4, 0xFFE6D3B3, 0xFF3B2A12, 0xFF8C7656, 0xFFC0782A, 0xFFFFFFFF, 0xFFF7EEDF, 0x1A000000, 0xFFE3D2B4, false)),
        "midnight" to ("মিডনাইট নীল" to t(0xFF0B1220, 0xFF16203A, 0xFF24345C, 0xFF101A30, 0xFFE8EEFB, 0xFF8796B8, 0xFF5B8CFF, 0xFFFFFFFF, 0xFF0D1526, 0x66000000, 0xFF22304F, true)),
        "plum" to ("বেগুনি রাত" to t(0xFF160E1F, 0xFF241830, 0xFF3A2650, 0xFF1C1328, 0xFFF1E9F8, 0xFFA393B5, 0xFFC27BFF, 0xFF160E1F, 0xFF1A1124, 0x66000000, 0xFF33244A, true)),
        "coffee" to ("কফি" to t(0xFF1E1612, 0xFF2C211B, 0xFF453329, 0xFF241B16, 0xFFF3E7DC, 0xFFB09A88, 0xFFD9A066, 0xFF1E1612, 0xFF221914, 0x66000000, 0xFF3A2C24, true)),
        "teal" to ("নীলাভ সবুজ" to t(0xFF07211F, 0xFF0F3431, 0xFF175049, 0xFF0B2A27, 0xFFE6F5F2, 0xFF86ABA5, 0xFF2EC4A9, 0xFF07211F, 0xFF092522, 0x55000000, 0xFF184541, true)),
        "crimson" to ("লাল-সবুজ" to t(0xFF0D2A1E, 0xFF14382A, 0xFF1F4E3B, 0xFF0F3023, 0xFFF4F1EA, 0xFF95B5A6, 0xFFE63946, 0xFFFFFFFF, 0xFF0B2419, 0x55000000, 0xFF1E4A38, true)),
        "graphite" to ("গ্রাফাইট" to t(0xFF202124, 0xFF3C4043, 0xFF5F6368, 0xFF2D2E31, 0xFFE8EAED, 0xFF9AA0A6, 0xFF8AB4F8, 0xFF202124, 0xFF202124, 0x44000000, 0xFF4A4E52, true)),
        "snow" to ("সাদা" to t(0xFFF1F3F4, 0xFFFFFFFF, 0xFFDADCE0, 0xFFDDE1E5, 0xFF202124, 0xFF70757A, 0xFF1A73E8, 0xFFFFFFFF, 0xFFF8F9FA, 0x14000000, 0xFFDADCE0, false)),
        // ---- v3.15 modern
        "aurora" to ("অরোরা" to art(0xFF0B1020, 0xFF1A1033, 0xFF1A2036, 0xFFEAF0FF, 0xFF98A2C4, 0xFF6EE7C8, 0xFF0B1020, true, ThemeArt.BLOBS, 0xFF2EC4A9, 0xFF7B5CFF)),
        "sunset" to ("সূর্যাস্ত" to art(0xFF2A1020, 0xFF4A1E1A, 0xFF3A1A26, 0xFFFFF1E8, 0xFFC9A79B, 0xFFFF8A5B, 0xFF2A1020, true, ThemeArt.BLOBS, 0xFFFF7A59, 0xFFFFB347)),
        "ocean" to ("সাগর" to art(0xFF04223A, 0xFF021624, 0xFF0B3350, 0xFFE6F4FF, 0xFF8FB3CC, 0xFF4FC3F7, 0xFF04223A, true, ThemeArt.WAVES, 0xFF1E88E5, 0xFF26C6DA)),
        "neon" to ("নিয়ন" to art(0xFF07070B, 0xFF120A1C, 0xFF14141C, 0xFFF5F5FF, 0xFF9A9AB0, 0xFF00E5FF, 0xFF07070B, true, ThemeArt.NEON_GRID, 0xFFFF2E88, 0xFF00E5FF)),
        "nord" to ("নর্ড" to t(0xFF2E3440, 0xFF3B4252, 0xFF4C566A, 0xFF343A47, 0xFFECEFF4, 0xFF9AA3B5, 0xFF88C0D0, 0xFF2E3440, 0xFF2B303B, 0x44000000, 0xFF4C566A, true)),
        "frost" to ("কাচ-নীল" to art(0xFFEAF2F8, 0xFFD6E4F2, 0xFFFFFFFF, 0xFF10243A, 0xFF5E7389, 0xFF2F7BD9, 0xFFFFFFFF, false, ThemeArt.BLOBS, 0xFF9CC7F0, 0xFFC9B8F2)),
        "blossom" to ("ফুলেল" to art(0xFFFBEFF3, 0xFFF3E6FA, 0xFFFFFFFF, 0xFF3A1F2B, 0xFF8A6A78, 0xFFD6457A, 0xFFFFFFFF, false, ThemeArt.BLOBS, 0xFFF8BBD0, 0xFFD1C4E9)),
        // ---- v3.15 Bangladesh national days (flag green #006A4E, red #F42A41)
        "ekushe" to ("একুশে · ভাষা দিবস" to art(0xFF111213, 0xFF1C1A1A, 0xFF1E1F21, 0xFFF7F3EE, 0xFFA09C96, 0xFFF42A41, 0xFFFFFFFF, true, ThemeArt.SHAHEED_MINAR, 0xFFFFFFFF, 0xFFF42A41)),
        "shadhinota" to ("স্বাধীনতা দিবস" to art(0xFF00543D, 0xFF003325, 0xFF0A4A37, 0xFFF4F1EA, 0xFF9CC4B3, 0xFFF42A41, 0xFFFFFFFF, true, ThemeArt.SMRITI_SOUDHO, 0xFF2FA37B, 0xFFF42A41)),
        "bijoy" to ("বিজয় দিবস" to art(0xFF006A4E, 0xFF00412F, 0xFF07523D, 0xFFFFFFFF, 0xFFA8D1C1, 0xFFF42A41, 0xFFFFFFFF, true, ThemeArt.VICTORY, 0xFFFFD166, 0xFFF42A41)),
        // ---- v3.15 festivals
        "boishakh" to ("পহেলা বৈশাখ" to art(0xFFFFF6EC, 0xFFFBE6D2, 0xFFFFFFFF, 0xFF5A0F0F, 0xFF9A5A4A, 0xFFD62828, 0xFFFFFFFF, false, ThemeArt.ALPONA, 0xFFD62828, 0xFFF2B705)),
        "falgun" to ("বসন্ত · ফাল্গুন" to art(0xFFFFF3D6, 0xFFFFE0A8, 0xFFFFFDF6, 0xFF4A2A00, 0xFF8C6A3A, 0xFFE65100, 0xFFFFFFFF, false, ThemeArt.MARIGOLD, 0xFFFF8F00, 0xFFD84315)),
        "barsha" to ("বর্ষা উৎসব" to art(0xFF10202E, 0xFF0B1720, 0xFF18303F, 0xFFEAF4FB, 0xFF8EA9BC, 0xFF5DADE2, 0xFF0B1720, true, ThemeArt.RAIN, 0xFF7FB3D5, 0xFFFFC93C)),
        "nabanna" to ("নবান্ন" to art(0xFF2B2410, 0xFF1C1708, 0xFF352C14, 0xFFFFF6DD, 0xFFB5A77E, 0xFFE0B84A, 0xFF1C1708, true, ThemeArt.PADDY, 0xFFE0B84A, 0xFF9CB64A)),
        "shakrain" to ("ঘুড়ি উৎসব · সাকরাইন" to art(0xFFE3F2FD, 0xFFFFF0DC, 0xFFFFFFFF, 0xFF1A2B3C, 0xFF5F7182, 0xFFF4511E, 0xFFFFFFFF, false, ThemeArt.KITES, 0xFFF4511E, 0xFFF42A41)),
        // ---- v3.15 Islamic festivals (crescent, stars, lanterns, geometric patterns; no figures, no sacred text)
        "eid_fitr" to ("ঈদুল ফিতর" to art(0xFF0B2A26, 0xFF061816, 0xFF123A34, 0xFFF8F1E1, 0xFFA9BFB4, 0xFFE9C46A, 0xFF0B2A26, true, ThemeArt.CRESCENT, 0xFFE9C46A, 0xFFF4E3B2)),
        "eid_adha" to ("ঈদুল আযহা" to art(0xFF0E2233, 0xFF081521, 0xFF16324A, 0xFFF5EFE0, 0xFFA3B2C0, 0xFFD4AF37, 0xFF0E2233, true, ThemeArt.GEOMETRIC, 0xFFD4AF37, 0xFFF3E2B3)),
        "ramadan" to ("রমজান" to art(0xFF1A1236, 0xFF0D0920, 0xFF241A47, 0xFFFBF3E4, 0xFFB0A6C8, 0xFFFFB74D, 0xFF1A1236, true, ThemeArt.LANTERNS, 0xFFFFA726, 0xFFFFE0A3)),
        "shab" to ("শবে বরাত · শবে কদর" to art(0xFF0A1128, 0xFF050A18, 0xFF131D3B, 0xFFEEF2FF, 0xFF9AA6C8, 0xFFF2D57E, 0xFF0A1128, true, ThemeArt.NIGHT_DOMES, 0xFFFFF3C4, 0xFF16204A)),
        "milad" to ("ঈদে মিলাদুন্নবী" to art(0xFF0F3D2E, 0xFF082419, 0xFF145040, 0xFFF7F2E3, 0xFFA9C4B6, 0xFFE8D18B, 0xFF0F3D2E, true, ThemeArt.MILAD, 0xFFE8D18B, 0xFF0B2E22)),
        "hijri" to ("হিজরি নববর্ষ" to art(0xFF101826, 0xFF080D16, 0xFF18233A, 0xFFEEF3FA, 0xFF97A6BD, 0xFF9DB8D9, 0xFF101826, true, ThemeArt.MOON_PHASES, 0xFFDDE6F0, 0xFF0C1424)),
        // ---- v3.16 minimal: flat, quiet colours, no artwork (lightest to draw)
        "kagoj" to ("কাগজ" to t(0xFFF6F3EC, 0xFFFFFFFF, 0xFFE9E3D6, 0xFFEAE5DA, 0xFF1C1B19, 0xFF6F6A60, 0xFF2B2A27, 0xFFFFFFFF, 0xFFF6F3EC, 0x14000000, 0xFFE4DED2, false)),
        "mono" to ("মনো" to t(0xFFEDEDED, 0xFFFFFFFF, 0xFFDCDCDC, 0xFFE0E0E0, 0xFF111111, 0xFF6B6B6B, 0xFF111111, 0xFFFFFFFF, 0xFFEDEDED, 0x12000000, 0xFFDADADA, false)),
        "mono_dark" to ("মনো কালো" to t(0xFF111111, 0xFF1E1E1E, 0xFF333333, 0xFF181818, 0xFFF2F2F2, 0xFF8C8C8C, 0xFFF2F2F2, 0xFF111111, 0xFF111111, 0x44000000, 0xFF2A2A2A, true)),
        "slate" to ("স্লেট" to t(0xFF1D242C, 0xFF29323C, 0xFF3A4551, 0xFF222A33, 0xFFE9EEF3, 0xFF93A1B0, 0xFF9FB4C8, 0xFF1D242C, 0xFF1D242C, 0x44000000, 0xFF35404B, true)),
        "stone" to ("পাথর" to t(0xFF1E1C1A, 0xFF2A2825, 0xFF3D3A36, 0xFF242220, 0xFFEFEAE2, 0xFF9E978C, 0xFFC9B79C, 0xFF1E1C1A, 0xFF1E1C1A, 0x44000000, 0xFF37342F, true)),
        "sage" to ("সেজ সবুজ" to t(0xFFE7ECE4, 0xFFF8FAF6, 0xFFD9E2D4, 0xFFDCE3D7, 0xFF1D2A1F, 0xFF62705C, 0xFF4A6A4D, 0xFFFFFFFF, 0xFFEEF2EB, 0x14000000, 0xFFD5DDD0, false)),
        "mist" to ("কুয়াশা" to t(0xFFE6EAF0, 0xFFF8FAFC, 0xFFD6DDE7, 0xFFDAE0E8, 0xFF19212E, 0xFF627085, 0xFF3F5F82, 0xFFFFFFFF, 0xFFEDF0F5, 0x14000000, 0xFFD3DAE4, false)),
        "pure_black" to ("খাঁটি কালো" to t(0xFF000000, 0xFF000000, 0xFF262626, 0xFF0A0A0A, 0xFFFFFFFF, 0xFF8E8E8E, 0xFFFFFFFF, 0xFF000000, 0xFF000000, 0, 0xFF2E2E2E, true)),
        "pure_white" to ("খাঁটি সাদা" to t(0xFFFFFFFF, 0xFFFFFFFF, 0xFFEDEDED, 0xFFF5F5F5, 0xFF000000, 0xFF6E6E6E, 0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF, 0, 0xFFDDDDDD, false)),
        // ---- v3.16 love (hearts, roses, a line drawing; no couples or faces)
        "l_hearts" to ("হৃদয়" to art(0xFF2A0E18, 0xFF16070D, 0xFF3A1622, 0xFFFFEEF2, 0xFFD3A3B1, 0xFFFF6B94, 0xFF2A0E18, true, ThemeArt.HEARTS, 0xFFFF5C8A, 0xFFFFB3C7)),
        "l_rose" to ("গোলাপ" to art(0xFFFFF1F3, 0xFFF9E1E6, 0xFFFFFFFF, 0xFF4A1020, 0xFF8E5A68, 0xFFC2185B, 0xFFFFFFFF, false, ThemeArt.ROSES, 0xFFE0436B, 0xFF6BA368)),
        "l_glow" to ("গোলাপি আভা" to art(0xFFFFE3EC, 0xFFFFEBDD, 0xFFFFFFFF, 0xFF3D1426, 0xFF8A6070, 0xFFC2185B, 0xFFFFFFFF, false, ThemeArt.BLOBS, 0xFFFF8FB1, 0xFFFFC09F)),
        "l_line" to ("ভালোবাসার রেখা" to art(0xFFFBF6F4, 0xFFF6ECEA, 0xFFFFFFFF, 0xFF2B1B1F, 0xFF85707A, 0xFFAD2E4C, 0xFFFFFFFF, false, ThemeArt.LOVE_LINE, 0xFFE57A94, 0xFFF2B8C6)),
        // ---- v3.16 Liberation War 1971 (flag green #006A4E and red; sun, paddy, eternal flame, memorials, the map; no people)
        "mukti71" to ("মুক্তিযুদ্ধ ১৯৭১" to art(0xFF006A4E, 0xFF003A2B, 0xFF0A4D3A, 0xFFFFFFFF, 0xFFA8D1C1, 0xFFC8102E, 0xFFFFFFFF, true, ThemeArt.MUKTI_SUN, 0xFFF42A41, 0xFF2FA37B)),
        "shikha" to ("শিখা চিরন্তন" to art(0xFF14110F, 0xFF0A0807, 0xFF221D1A, 0xFFF8F1E7, 0xFFB3A69A, 0xFFE8A33D, 0xFF14110F, true, ThemeArt.SHIKHA, 0xFFFF7A2F, 0xFFF42A41)),
        "rayer" to ("শহীদ বুদ্ধিজীবী স্মৃতিসৌধ" to art(0xFF1B1F2A, 0xFF2A1B1E, 0xFF262A35, 0xFFF3EEE8, 0xFFA8A2A0, 0xFFD9826A, 0xFF140F0E, true, ThemeArt.RAYER_BAZAR, 0xFFB5523B, 0xFF6F8FAF)),
        "bijoy16" to ("১৬ ডিসেম্বর · বিজয়" to art(0xFF0A1A14, 0xFF04100B, 0xFF13291F, 0xFFFFFFFF, 0xFF9CC4B3, 0xFFC8102E, 0xFFFFFFFF, true, ThemeArt.BD_MAP, 0xFF006A4E, 0xFFF42A41)),
        // ---- v3.17 Qatar (flag maroon #8A1538 and white; skyline, dunes, National Day, pearls; no people, no logos)
        "q_flag" to ("কাতারের পতাকা" to art(0xFF8A1538, 0xFF5E0D26, 0xFF6A1030, 0xFFFFFFFF, 0xFFEBC3CF, 0xFFFFFFFF, 0xFF8A1538, true, ThemeArt.QATAR_FLAG, 0xFFFFFFFF, 0xFFB52A55)),
        "q_doha" to ("দোহার রাত" to art(0xFF0B1430, 0xFF1C0F2E, 0xFF1A2444, 0xFFF3F1FA, 0xFFA7ADC8, 0xFFE0B25A, 0xFF0B1430, true, ThemeArt.DOHA_SKYLINE, 0xFF222C52, 0xFFFFC870)),
        "q_dunes" to ("মরুভূমির সূর্যাস্ত" to art(0xFF3B1A2A, 0xFF8A3E22, 0xFF3A1E1A, 0xFFFFF3E6, 0xFFD9B8A4, 0xFFFFA64D, 0xFF2A140E, true, ThemeArt.DUNES, 0xFFFFB45C, 0xFFB8612E)),
        "q_national" to ("১৮ ডিসেম্বর · কাতার জাতীয় দিবস" to art(0xFF5A0E26, 0xFF2C0613, 0xFF6A1532, 0xFFFFFFFF, 0xFFE3B3C3, 0xFFFFFFFF, 0xFF8A1538, true, ThemeArt.QATAR_DAY, 0xFFFFFFFF, 0xFFD0436E)),
        "q_pearl" to ("মুক্তা ও সাগর" to art(0xFFEAF4F6, 0xFFCFE5EC, 0xFFFFFFFF, 0xFF0E2A36, 0xFF4A6874, 0xFF8A1538, 0xFFFFFFFF, false, ThemeArt.PEARL_SEA, 0xFF3F8FA3, 0xFFFFFFFF)),
        // ---- v3.24 winter
        "w_snow" to ("তুষারপাত" to art(0xFF0C1B33, 0xFF16304F, 0xFF1A2B45, 0xFFF2F7FF, 0xFF9DB0C9, 0xFF8FD3FF, 0xFF0C1B33, true, ThemeArt.SNOWFALL, 0xFF5FA8E8, 0xFFFFFFFF)),
        "w_fog" to ("শীতের সকাল · কুয়াশা" to art(0xFFE9EDEF, 0xFFF6F1E6, 0xFFFFFFFF, 0xFF1F2A2E, 0xFF667378, 0xFFA85A12, 0xFFFFFFFF, false, ThemeArt.WINTER_FOG, 0xFFFFB86B, 0xFFFFFFFF)),
        "w_khejur" to ("খেজুরের রস" to art(0xFF2B1E2E, 0xFF8C4A2F, 0xFF33242F, 0xFFFFF2E4, 0xFFD2B4A6, 0xFFFFA15C, 0xFF2B1E2E, true, ThemeArt.KHEJUR, 0xFFFFB066, 0xFF1A1014)),
        "w_pitha" to ("পিঠা উৎসব" to art(0xFFFFF5E6, 0xFFF6E2C4, 0xFFFFFFFF, 0xFF3D2614, 0xFF8A6A4E, 0xFFB5651D, 0xFFFFFFFF, false, ThemeArt.PITHA, 0xFFFFFBF2, 0xFF8B4513)),
        "w_pine" to ("শীতের রাত" to art(0xFF0A1424, 0xFF14253B, 0xFF16233A, 0xFFEEF4FB, 0xFF93A5BC, 0xFFBFD9F2, 0xFF0A1424, true, ThemeArt.PINE_NIGHT, 0xFFF3F6FF, 0xFF1F4A3A)),
        // ---- v4.1 classic: each one comes with its own key shape ([classicLook])
        "c_dotpop" to ("ডট পপ" to t(0xFF0E0F12, 0xFF23262C, 0xFF353A42, 0xFF1A1C21, 0xFFF4F4F4, 0xFF9EA3AB, 0xFFE5383B, 0xFFFFFFFF, 0xFF0E0F12, 0x66000000, 0xFF2E3238, true)),
        "c_pixel" to ("পিক্সেল রেট্রো" to t(0xFFD6D2C6, 0xFFF4F1E8, 0xFFDCD7CA, 0xFFC4BEAE, 0xFF1D1D24, 0xFF5A574F, 0xFF2D6CDF, 0xFFFFFFFF, 0xFFE0DCD1, 0x33000000, 0xFF2A2A33, false)),
        "c_typewriter" to ("টাইপরাইটার ক্লাসিক" to t(0xFFE3E4E8, 0xFFF6F4EE, 0xFFE2DED3, 0xFFD5D7DD, 0xFF26262A, 0xFF66666E, 0xFF2F7D4F, 0xFFFFFFFF, 0xFFECEDF0, 0x1A000000, 0xFFC9CBD2, false)),
        "c_vintage" to ("ভিন্টেজ টাইপরাইটার" to t(0xFFEDE3CF, 0xFFFBF6EA, 0xFFEADFC7, 0xFFE0D3B8, 0xFF3A2C20, 0xFF7A6A55, 0xFFB0352B, 0xFFFFFFFF, 0xFFF3EBDA, 0x1A000000, 0xFFD6C8AC, false)),
        "c_matcha" to ("উষ্ণ মাটি ও ম্যাচা" to art(0xFFF4E8D8, 0xFFE8EFD9, 0xFFFFFFFF, 0xFF2E2A20, 0xFF6F6655, 0xFF5E8A2E, 0xFFFFFFFF, false, ThemeArt.BLOBS, 0xFFE9C9A8, 0xFFB9D39A)),
        "c_pink" to ("পুকি পিঙ্ক" to art(0xFFFDE7F0, 0xFFF9D5E5, 0xFFFFFFFF, 0xFF4A1830, 0xFF8E5A72, 0xFFC93A74, 0xFFFFFFFF, false, ThemeArt.HEARTS, 0xFFF8A5C2, 0xFFFFD1E3)),
        "c_frost" to ("ফ্রস্ট স্নো" to art(0xFFDCEFFC, 0xFFBFE1F7, 0xFFFFFFFF, 0xFF12324F, 0xFF55708A, 0xFF2F7BC8, 0xFFFFFFFF, false, ThemeArt.SNOWFALL, 0xFFFFFFFF, 0xFF9FD0F2)),
        "c_choco" to ("ক্লাসিক চকলেট" to art(0xFF4A2A18, 0xFF2E190D, 0xFF6B3F24, 0xFFFFF1E0, 0xFFD9B99A, 0xFFF0A040, 0xFF2A160A, true, ThemeArt.GEOMETRIC, 0xFF8A5530, 0xFFC98A4B)),
        "c_rgb" to ("RGB ওয়েভ" to t(0xFF0E1014, 0xFF1D2027, 0xFF2D323C, 0xFF171A20, 0xFFF2F4F8, 0xFF8D95A3, 0xFF7C5CFF, 0xFFFFFFFF, 0xFF0E1014, 0x66000000, 0xFF2A2E37, true)),
        "c_cyber" to ("সাইবার ম্যাট্রিক্স" to art(0xFF04140A, 0xFF082414, 0xFF061C0F, 0xFF5CFF8A, 0xFF2FA85A, 0xFF39FF6A, 0xFF04140A, true, ThemeArt.NEON_GRID, 0xFF0F5A2A, 0xFF1E7A3C)),
        // ---- v4.5 shapla (from the new icon: water lily pink, Bangladesh green, the red disc, gold ring)
        "s_shapla" to ("শাপলা" to sart(0xFFE6F3E6, 0xFFFFF8EA, 0xFFFFFFFF, 0xFF143323, 0xFF5D7366, 0xFFD62839, 0xFFFFFFFF, false, ThemeArt.SHAPLA, 0xFFEC6A9C, 0xFF3F8F5A, 0, 0x70)),
        "s_shapla_night" to ("শাপলা রাত" to sart(0xFF06261A, 0xFF03140D, 0xFF10392A, 0xFFF6F1E4, 0xFFA3C5B3, 0xFFE8B84A, 0xFF1A1405, true, ThemeArt.SHAPLA_NIGHT, 0xFFFF7EB6, 0xFFE8B84A, 0, 0x70)),
        "s_lalsobuj" to ("লাল-সবুজ শাপলা" to sart(0xFF00704F, 0xFF00553C, 0xFFFFF8E8, 0xFF10291E, 0xFF5B6F63, 0xFFE8283E, 0xFFFFFFFF, false, ThemeArt.SHAPLA_SUN, 0xFFF42A41, 0xFFFFF4DC, 0xFFFBF4E2, 0xF2)),
        "s_krishnachura" to ("কৃষ্ণচূড়া" to sart(0xFFFFF6E7, 0xFFFBE7D0, 0xFFFFFFFF, 0xFF3A140A, 0xFF85574A, 0xFF1E7A4C, 0xFFFFFFFF, false, ThemeArt.KRISHNACHURA, 0xFFE8361F, 0xFF4C9A4A, 0, 0x70)),
        "s_padma" to ("পদ্মপুকুর" to sart(0xFF0C5C62, 0xFF063A40, 0xFF145A60, 0xFFF4FCFB, 0xFFB2DCD8, 0xFFE0457F, 0xFFFFFFFF, true, ThemeArt.LOTUS_POND, 0xFF3FA36B, 0xFFF59AC0, 0, 0x70))
    )
    /** v4.5 shapla themes: the key shape each one brings (set when the theme is picked; the user can change it after). */
    val shaplaLook = mapOf("s_shapla" to KeyShape.SQUIRCLE, "s_shapla_night" to KeyShape.SQUIRCLE, "s_lalsobuj" to KeyShape.SOFT3D,
        "s_krishnachura" to KeyShape.OCTAGON, "s_padma" to KeyShape.SOFT3D)
    /** v4.1 classic themes: the key shape each one sets, and whether it turns the RGB-wave letters on. */
    val classicLook = mapOf("c_dotpop" to (KeyShape.PIXEL to false), "c_pixel" to (KeyShape.PIXEL to false), "c_typewriter" to (KeyShape.TYPEWRITER to false),
        "c_vintage" to (KeyShape.TYPEWRITER to false), "c_matcha" to (KeyShape.SOFT3D to false), "c_pink" to (KeyShape.SOFT3D to false),
        "c_frost" to (KeyShape.SOFT3D to false), "c_choco" to (KeyShape.KEYCAP to false), "c_rgb" to (KeyShape.NORMAL to true), "c_cyber" to (KeyShape.CYBER to false))
    class Group(val id: String, val bn: String, val en: String, val ids: List<String>)
    /** v3.15 Settings › থিম sections (every theme id appears exactly once; «নিজের ছবি» holds the custom colour + photo builders). */
    val groups = listOf(
        Group("shapla", "শাপলা", "Shapla", listOf("s_shapla", "s_shapla_night", "s_lalsobuj", "s_krishnachura", "s_padma")),
        Group("modern", "মডার্ন", "Modern", listOf("auto", "m4_light", "m4_dark", "onyx", "paper", "amoled", "aurora", "sunset", "ocean", "neon", "nord", "frost", "blossom", "graphite", "snow", "midnight")),
        Group("classic", "ক্লাসিক থিম", "Classic themes", listOf("c_dotpop", "c_pixel", "c_typewriter", "c_vintage", "c_matcha", "c_pink", "c_frost", "c_choco", "c_rgb", "c_cyber")),
        Group("winter", "শীতকাল", "Winter", listOf("w_snow", "w_fog", "w_khejur", "w_pitha", "w_pine")),
        Group("minimal", "মিনিমাল", "Minimal", listOf("kagoj", "mono", "mono_dark", "slate", "stone", "sage", "mist", "pure_black", "pure_white")),
        Group("color", "রঙিন", "Colourful", listOf("rose", "sky", "mint", "lavender", "sand", "plum", "coffee", "teal")),
        Group("love", "ভালোবাসা", "Love", listOf("l_hearts", "l_rose", "l_glow", "l_line")),
        Group("bd", "বাংলাদেশের দিবস", "Bangladesh national days", listOf("ekushe", "shadhinota", "bijoy", "green", "crimson")),
        Group("mukti", "মুক্তিযুদ্ধ", "Liberation War 1971", listOf("mukti71", "shikha", "rayer", "bijoy16")),
        Group("qatar", "কাতার", "Qatar", listOf("q_flag", "q_doha", "q_dunes", "q_national", "q_pearl")),
        Group("fest", "উৎসব", "Festivals", listOf("boishakh", "falgun", "barsha", "nabanna", "shakrain")),
        Group("islamic", "ইসলামিক উৎসব", "Islamic festivals", listOf("eid_fitr", "eid_adha", "ramadan", "shab", "milad", "hijri")))
    val en = mapOf("auto" to "Auto · light/dark", "m4_light" to "MatraKi Light", "m4_dark" to "MatraKi Dark", "onyx" to "Dark Onyx", "paper" to "Light Paper", "amoled" to "AMOLED Black", "green" to "Bangla Green",
        "rose" to "Rose", "sky" to "Sky", "mint" to "Mint", "lavender" to "Lavender", "sand" to "Sand", "midnight" to "Midnight Blue", "plum" to "Plum Night",
        "coffee" to "Coffee", "teal" to "Teal", "crimson" to "Red & Green", "graphite" to "Graphite", "snow" to "Snow",
        "aurora" to "Aurora", "sunset" to "Sunset", "ocean" to "Ocean", "neon" to "Neon", "nord" to "Nord", "frost" to "Frost", "blossom" to "Blossom",
        "ekushe" to "Ekushe · Language Day", "shadhinota" to "Independence Day", "bijoy" to "Victory Day",
        "boishakh" to "Pohela Boishakh", "falgun" to "Spring · Falgun", "barsha" to "Monsoon", "nabanna" to "Nabanna harvest", "shakrain" to "Kite festival · Shakrain",
        "eid_fitr" to "Eid ul-Fitr", "eid_adha" to "Eid ul-Adha", "ramadan" to "Ramadan", "shab" to "Shab-e-Barat · Qadr", "milad" to "Eid-e-Milad", "hijri" to "Hijri New Year",
        "kagoj" to "Paper", "mono" to "Mono", "mono_dark" to "Mono Dark", "slate" to "Slate", "stone" to "Stone", "sage" to "Sage", "mist" to "Mist",
        "pure_black" to "Pure Black", "pure_white" to "Pure White",
        "l_hearts" to "Hearts", "l_rose" to "Roses", "l_glow" to "Pink Glow", "l_line" to "Love Line",
        "mukti71" to "Liberation War 1971", "shikha" to "Eternal Flame", "rayer" to "Martyred Intellectuals Memorial", "bijoy16" to "16 December · Victory",
        "q_flag" to "Qatar Flag", "q_doha" to "Doha Nights", "q_dunes" to "Desert Sunset", "q_national" to "18 December · Qatar National Day", "q_pearl" to "Pearls & Sea",
        "w_snow" to "Snowfall", "w_fog" to "Winter morning · Fog", "w_khejur" to "Date-palm sap", "w_pitha" to "Pitha festival", "w_pine" to "Winter night",
        "c_dotpop" to "Dot pop", "c_pixel" to "Pixel retro", "c_typewriter" to "Typewriter classic", "c_vintage" to "Vintage typewriter", "c_matcha" to "Warm earth & matcha",
        "c_pink" to "Pookie pink", "c_frost" to "Frost snow", "c_choco" to "Classic chocolate", "c_rgb" to "RGB wave", "c_cyber" to "Cyber matrix",
        "s_shapla" to "Shapla · water lily", "s_shapla_night" to "Shapla night", "s_lalsobuj" to "Red & green shapla", "s_krishnachura" to "Krishnachura", "s_padma" to "Lotus pond")
}

val DEFAULT_EMOJI = listOf("❤️", "😂", "🥰", "😍", "😊", "👍", "🙏", "🤲", "😭", "🤣", "🥺", "🔥")

const val GAP_H_DEF = 56
const val GAP_V_DEF = 84

class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("matraki", Context.MODE_PRIVATE)
    var theme: String get() = sp.getString("theme", "auto")!!; set(v) = sp.edit().putString("theme", v).apply()
    var vibrate: Boolean get() = sp.getBoolean("vibrate", true); set(v) = sp.edit().putBoolean("vibrate", v).apply()
    var vibrateMs: Int get() = sp.getInt("vibrate_ms", 18); set(v) = sp.edit().putInt("vibrate_ms", v).apply()
    var sound: Boolean get() = sp.getBoolean("sound", false); set(v) = sp.edit().putBoolean("sound", v).apply()
    var popup: Boolean get() = sp.getBoolean("popup", true); set(v) = sp.edit().putBoolean("popup", v).apply()
    var numberRow: Boolean get() = sp.getBoolean("number_row", true); set(v) = sp.edit().putBoolean("number_row", v).apply()
    // v3.21: 80–130 % (older builds allowed 75–135; such values are clamped)
    var heightPct: Int get() = sp.getInt("height", 100).coerceIn(80, 130); set(v) = sp.edit().putInt("height", v.coerceIn(80, 130)).apply()
    var autoCorrect: Boolean get() = sp.getBoolean("autocorrect", true); set(v) = sp.edit().putBoolean("autocorrect", v).apply()
    var autoCap: Boolean get() = sp.getBoolean("autocap", true); set(v) = sp.edit().putBoolean("autocap", v).apply()
    var doubleSpace: Boolean get() = sp.getBoolean("double_space", true); set(v) = sp.edit().putBoolean("double_space", v).apply()
    var phoneticDict: Boolean get() = sp.getBoolean("phonetic_dict", true); set(v) = sp.edit().putBoolean("phonetic_dict", v).apply()
    var banglaDigits: Boolean get() = sp.getBoolean("bangla_digits", true); set(v) = sp.edit().putBoolean("bangla_digits", v).apply()
    var nextWord: Boolean get() = sp.getBoolean("next_word", true); set(v) = sp.edit().putBoolean("next_word", v).apply()
    /** v3.13 «মাত্রাকি এআই»: the on-device language model (predictions, completion, voice/spell rescoring, personal learning). */
    var aiOn: Boolean get() = sp.getBoolean("ai_on", true); set(v) = sp.edit().putBoolean("ai_on", v).apply()
    var aiStamp: Long get() = sp.getLong("ai_stamp", 0); set(v) = sp.edit().putLong("ai_stamp", v).apply()
    var mode: String get() = sp.getString("mode", "PHONETIC")!!; set(v) = sp.edit().putString("mode", v).apply()
    var enabledModes: Set<String>
        get() = sp.getStringSet("modes", setOf("ENGLISH", "PHONETIC", "PROBHAT"))!!
        set(v) = sp.edit().putStringSet("modes", v).apply()
    // clips/pins/snippets are joined with \u0001 in one pref, so an item containing it would split into two;
    // the separator character itself is stored as a space.
    var pins: List<String>
        get() = (sp.getString("clip_pins", "") ?: "").split("\u0001").filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("clip_pins", v.joinToString("\u0001") { it.replace('\u0001', ' ') }).apply()
    var clips: List<String>
        get() = (sp.getString("clips", "") ?: "").split("\u0001").filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("clips", v.joinToString("\u0001") { it.replace('\u0001', ' ') }).apply()
    var recentEmoji: List<String>
        get() = (sp.getString("recent_emoji", "") ?: "").split(" ").filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("recent_emoji", v.joinToString(" ")).apply()

    var keyBorders: Boolean get() = sp.getBoolean("key_borders", true); set(v) = sp.edit().putBoolean("key_borders", v).apply()
    var glide: Boolean get() = sp.getBoolean("glide", true); set(v) = sp.edit().putBoolean("glide", v).apply()
    var glideTrail: Boolean get() = sp.getBoolean("glide_trail", true); set(v) = sp.edit().putBoolean("glide_trail", v).apply()
    var oneHand: Int get() = sp.getInt("one_hand", 0); set(v) = sp.edit().putInt("one_hand", v).apply()
    var incognito: Boolean get() = sp.getBoolean("incognito", false); set(v) = sp.edit().putBoolean("incognito", v).apply()
    var smartTools: Boolean get() = sp.getBoolean("smart_tools", true); set(v) = sp.edit().putBoolean("smart_tools", v).apply()
    var emojiSuggest: Boolean get() = sp.getBoolean("emoji_suggest", true); set(v) = sp.edit().putBoolean("emoji_suggest", v).apply()
    var spellFix: Boolean get() = sp.getBoolean("spell_fix", true); set(v) = sp.edit().putBoolean("spell_fix", v).apply()
    var banglaFont: Boolean get() = sp.getBoolean("tiro_font", true); set(v) = sp.edit().putBoolean("tiro_font", v).apply()
    var showLogo: Boolean get() = sp.getBoolean("show_logo", true); set(v) = sp.edit().putBoolean("show_logo", v).apply()
    /** v4.5 «লোগো এনিমেশন»: the toolbar logo loops the shapla animation while the keyboard is shown */
    var logoAnim: Boolean get() = sp.getBoolean("logo_anim", true); set(v) = sp.edit().putBoolean("logo_anim", v).apply()
    var emojiRow: Boolean get() = sp.getBoolean("emoji_row", true); set(v) = sp.edit().putBoolean("emoji_row", v).apply()
    private var freqCache: LinkedHashMap<String, Int>? = null
    private var freqRaw: String? = null
    /** Re-reads when the stored string changed (restore / reset from the app), so a stale cache never overwrites it. */
    private fun emojiFreq(): LinkedHashMap<String, Int> {
        val raw = sp.getString("emoji_freq", "") ?: ""
        freqCache?.let { if (raw == freqRaw) return it }
        val m = LinkedHashMap<String, Int>()
        raw.split('\u0001').forEach { val i = it.lastIndexOf('\t'); if (i > 0) m[it.substring(0, i)] = it.substring(i + 1).toIntOrNull() ?: 0 }
        freqCache = m; freqRaw = raw
        return m
    }
    fun countEmoji(e: String) {
        val m = emojiFreq(); m[e] = (m[e] ?: 0) + 1
        if (m.size > 60) m.entries.sortedBy { it.value }.take(m.size - 60).forEach { m.remove(it.key) }
        val raw = m.entries.joinToString("\u0001") { "${it.key}\t${it.value}" }
        freqRaw = raw; sp.edit().putString("emoji_freq", raw).apply()
    }
    fun topEmoji(n: Int): List<String> {
        val used = emojiFreq().entries.sortedByDescending { it.value }.map { it.key }
        return (used + DEFAULT_EMOJI.filter { it !in used }).take(n)
    }
    var uiEnglish: Boolean get() = sp.getBoolean("ui_en", false); set(v) = sp.edit().putBoolean("ui_en", v).apply()
    /** 0 = system tick, 1 light, 2 medium, 3 strong, 4 custom ms */
    var hapticLevel: Int get() = sp.getInt("haptic_level", 2); set(v) = sp.edit().putInt("haptic_level", v).apply()
    var soundVol: Int get() = sp.getInt("sound_vol", 50); set(v) = sp.edit().putInt("sound_vol", v).apply()
    var textScale: Int get() = sp.getInt("text_scale", 100); set(v) = sp.edit().putInt("text_scale", v).apply()
    var keyRadius: Int get() = sp.getInt("key_radius", 12); set(v) = sp.edit().putInt("key_radius", v).apply()
    /** v3.13 single spacing percentage (40-180), kept only to migrate into the v3.14 dp gaps. */
    private val keyGapOld: Int get() = sp.getInt("key_gap", 100)
    /**
     * v3.14 space between neighbouring keys in tenths of a dp (the visible gap, both sides together): horizontal 0-10 dp
     * (default 5.6 dp), vertical 0-14 dp (default 8.4 dp); the defaults are exactly the v3.13 look. A v3.13 user's
     * spacing percentage carries over until they move the new sliders.
     */
    var keyGapH: Int get() = sp.getInt("key_gap_h", (GAP_H_DEF * keyGapOld / 100).coerceIn(0, 100)); set(v) = sp.edit().putInt("key_gap_h", v).apply()
    var keyGapV: Int get() = sp.getInt("key_gap_v", (GAP_V_DEF * keyGapOld / 100).coerceIn(0, 140)); set(v) = sp.edit().putInt("key_gap_v", v).apply()
    fun resetKeyGaps() { sp.edit().putInt("key_gap_h", GAP_H_DEF).putInt("key_gap_v", GAP_V_DEF).remove("key_gap").apply() }
    var spaceCursor: Boolean get() = sp.getBoolean("space_cursor", true); set(v) = sp.edit().putBoolean("space_cursor", v).apply()
    var swipeDelete: Boolean get() = sp.getBoolean("swipe_delete", true); set(v) = sp.edit().putBoolean("swipe_delete", v).apply()
    var showHints: Boolean get() = sp.getBoolean("show_hints", true); set(v) = sp.edit().putBoolean("show_hints", v).apply()
    var suggestions: Boolean get() = sp.getBoolean("suggestions", true); set(v) = sp.edit().putBoolean("suggestions", v).apply()
    var autoSpace: Boolean get() = sp.getBoolean("auto_space", true); set(v) = sp.edit().putBoolean("auto_space", v).apply()
    var clipHistory: Boolean get() = sp.getBoolean("clip_history", true); set(v) = sp.edit().putBoolean("clip_history", v).apply()
    // v4.3
    /** «আনডু বোতাম»: an undo button in the toolbar (hold it for redo). */
    var undoButton: Boolean get() = sp.getBoolean("undo_button", true); set(v) = sp.edit().putBoolean("undo_button", v).apply()
    /** «স্মার্ট টাচ»: touches between letter keys go to the likelier letter, and the keyboard learns where you tap. */
    var touchCorrection: Boolean get() = sp.getBoolean("touch_correction", true); set(v) = sp.edit().putBoolean("touch_correction", v).apply()
    /** [TouchCalibration.encode] of the learned tap offsets (no text). */
    var touchCal: String get() = sp.getString("touch_cal", "") ?: ""; set(v) = sp.edit().putString("touch_cal", v).apply()
    /** «সংবেদনশীল ক্লিপ লুকান»: OTP / card-like clips are masked in the panel and removed after [clipCodeMin] minutes. */
    var clipHideSensitive: Boolean get() = sp.getBoolean("clip_hide_sensitive", true); set(v) = sp.edit().putBoolean("clip_hide_sensitive", v).apply()
    /** Minutes a copied verification code stays in the clipboard history (unpinned), 0 = until the normal expiry. */
    var clipCodeMin: Int get() = sp.getInt("clip_code_min", 10); set(v) = sp.edit().putInt("clip_code_min", v).apply()
    var skinTone: Int get() = sp.getInt("skin_tone", 0); set(v) = sp.edit().putInt("skin_tone", v).apply()
    var bnFontName: String get() = sp.getString("bn_font", "tiro")!!; set(v) = sp.edit().putString("bn_font", v).apply()
    var mixEnglish: Boolean get() = sp.getBoolean("mix_en", true); set(v) = sp.edit().putBoolean("mix_en", v).apply()
    var otpCards: Boolean get() = sp.getBoolean("otp_cards", true); set(v) = sp.edit().putBoolean("otp_cards", v).apply()
    var dictStamp: Long get() = sp.getLong("dict_stamp", 0); set(v) = sp.edit().putLong("dict_stamp", v).apply()
    fun cColor(k: String, def: Int) = sp.getInt("c_$k", def)
    fun setCColor(k: String, v: Int) = sp.edit().putInt("c_$k", v).apply()
    fun customSig() = listOf("bg", "key", "text", "accent", "grad").joinToString(",") { sp.getInt("c_$it", 0).toString() }
    var fancy: Int get() = sp.getInt("fancy", 0); set(v) = sp.edit().putInt("fancy", v).apply()
    var bgImage: Boolean get() = sp.getBoolean("bg_image", false); set(v) = sp.edit().putBoolean("bg_image", v).apply()
    var bgDim: Int get() = sp.getInt("bg_dim", 35); set(v) = sp.edit().putInt("bg_dim", v).apply()
    var bgStamp: Long get() = sp.getLong("bg_stamp", 0); set(v) = sp.edit().putLong("bg_stamp", v).apply()
    /** v3.15 photo position in the keyboard: 0 middle, 1 top, 2 bottom */
    var bgFocus: Int get() = sp.getInt("bg_focus", 0); set(v) = sp.edit().putInt("bg_focus", v).apply()
    /** v3.15 soft (blurred) photo */
    var bgBlur: Boolean get() = sp.getBoolean("bg_blur", false); set(v) = sp.edit().putBoolean("bg_blur", v).apply()
    /**
     * v3.16 key animations (Settings › থিম › «অ্যানিমেশন»): master switch, the press effect ([KeyAnim] style id) and
     * an optional slide-up when the keyboard opens. On by default with the subtle ripple; the system's
     * «অ্যানিমেশন স্কেল» 0 turns them all off.
     */
    var animOn: Boolean get() = sp.getBoolean("anim_on", true); set(v) = sp.edit().putBoolean("anim_on", v).apply()
    /** v3.24 backlight ([Backlight] mode id) and its brightness 1..3; key style 0 classic, 1 modern. */
    var backlight: Int get() = sp.getInt("backlight", 0); set(v) = sp.edit().putInt("backlight", v).apply()
    var backlightLevel: Int get() = sp.getInt("backlight_lvl", 2).coerceIn(1, 3); set(v) = sp.edit().putInt("backlight_lvl", v).apply()
    var keyStyle: Int get() = sp.getInt("key_style", 1); set(v) = sp.edit().putInt("key_style", v).apply()
    var keyAnim: Int get() = sp.getInt("key_anim", KeyAnim.RIPPLE); set(v) = sp.edit().putInt("key_anim", v).apply()
    // ---- v4.1
    /** «কী-গুলোর শেপ» ([KeyShape]) and «পপ-আপ ও সাব-কী শেপ» ([PopupShape], 0 = auto). */
    var keyShape: Int get() = KeyShape.valid(sp.getInt("key_shape", KeyShape.NORMAL)); set(v) = sp.edit().putInt("key_shape", KeyShape.valid(v)).apply()
    var popupShape: Int get() = PopupShape.valid(sp.getInt("popup_shape", PopupShape.AUTO)); set(v) = sp.edit().putInt("popup_shape", PopupShape.valid(v)).apply()
    /** «RGB Wave ফন্ট ইফেক্ট»: a rainbow sliding over the key letters (off by default). */
    var rgbLabels: Boolean get() = sp.getBoolean("rgb_labels", false); set(v) = sp.edit().putBoolean("rgb_labels", v).apply()
    /** «টুলবার আউটলাইন কানেক্টর»: animated rim on the toolbar's top edge (off by default) and its style ([RimFx]). */
    var rimOn: Boolean get() = sp.getBoolean("rim_on", false); set(v) = sp.edit().putBoolean("rim_on", v).apply()
    var rimStyle: Int get() = RimFx.valid(sp.getInt("rim_style", RimFx.AURORA)); set(v) = sp.edit().putInt("rim_style", RimFx.valid(v)).apply()
    /** The toolbar's shortcuts, in order (at most 6, [ToolbarTools]). */
    var toolbar: List<String> get() = ToolbarTools.parse(sp.getString("toolbar_tools", null)); set(v) = sp.edit().putString("toolbar_tools", ToolbarTools.encode(v)).apply()
    var animOpen: Boolean get() = sp.getBoolean("anim_open", false); set(v) = sp.edit().putBoolean("anim_open", v).apply()
    /** v4.1.1 «ভয়েস গাইড»: spoken Bangla help in the intro and setup ([VoiceGuide]); on by default. */
    var voiceGuide: Boolean get() = sp.getBoolean("voice_guide", true); set(v) = sp.edit().putBoolean("voice_guide", v).apply()
    /** v3.15 first-open intro slideshow shown */
    var introSeen: Boolean get() = sp.getBoolean("intro_seen", false)
        set(v) { val e = sp.edit().putBoolean("intro_seen", v); if (v) e.putInt("intro_ver", IntroGate.CURRENT); e.apply() }
    /** v4.2: which intro the user last finished (0 = before 4.1.1, i.e. never saw the voice intro). */
    val introVersion: Int get() = sp.getInt("intro_ver", 0)
    /** v3.17: the app (Settings) takes the keyboard theme's colours; off = the premium light look. */
    /** v4.0 app look: light (default), dark, auto (follows the phone), lux (the v3.17 ivory and gold). */
    var appLook: String get() = sp.getString("app_look", "light") ?: "light"; set(v) = sp.edit().putString("app_look", v).apply()
    var appFollowTheme: Boolean get() = sp.getBoolean("app_follow_theme", false); set(v) = sp.edit().putBoolean("app_follow_theme", v).apply()
    // typing statistics (counts only, never the words)
    fun countSugg() = sp.edit().putInt("stat_sugg", sp.getInt("stat_sugg", 0) + 1).apply()
    fun countWord(bangla: Boolean) {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val e = sp.edit()
        if (sp.getString("stat_day", "") != today) { e.putString("stat_day", today); e.putInt("stat_today", 0) }
        e.putInt("stat_today", (if (sp.getString("stat_day", "") == today) sp.getInt("stat_today", 0) else 0) + 1)
        e.putInt("stat_words", sp.getInt("stat_words", 0) + 1)
        e.putInt(if (bangla) "stat_bn" else "stat_en", sp.getInt(if (bangla) "stat_bn" else "stat_en", 0) + 1)
        e.apply()
    }
    fun stat(k: String): Int {
        if (k == "stat_today") {
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            if (sp.getString("stat_day", "") != today) return 0
        }
        return sp.getInt(k, 0)
    }
    var spaceLabel: Boolean get() = sp.getBoolean("space_label", true); set(v) = sp.edit().putBoolean("space_label", v).apply()
    var startMode: String get() = sp.getString("start_mode", "LAST") ?: "LAST"; set(v) = sp.edit().putString("start_mode", v).apply()
    var deleteRepeatMs: Int get() = sp.getInt("del_repeat", 45); set(v) = sp.edit().putInt("del_repeat", v).apply()
    var bottomPad: Int get() = sp.getInt("bottom_pad", 0); set(v) = sp.edit().putInt("bottom_pad", v).apply()
    var emojiCount: Int get() = sp.getInt("emoji_count", 9); set(v) = sp.edit().putInt("emoji_count", v).apply()
    var longPressMs: Int get() = sp.getInt("long_press", 320); set(v) = sp.edit().putInt("long_press", v).apply()
    /** user snippets: "trigger\tvalue" lines */
    var snippets: List<Pair<String, String>>
        get() = (sp.getString("snippets", "") ?: "").split("\u0001").mapNotNull { val i = it.indexOf('\t'); if (i > 0) it.substring(0, i) to it.substring(i + 1) else null }
        set(v) = sp.edit().putString("snippets", v.joinToString("\u0001") { "${it.first.replace('\u0001', ' ').replace('\t', ' ')}\t${it.second.replace('\u0001', ' ')}" }).apply()

    // v3.1
    var voiceClean: Boolean get() = sp.getBoolean("voice_clean", true); set(v) = sp.edit().putBoolean("voice_clean", v).apply()
    var hwLang: String get() = sp.getString("hw_lang", "bn") ?: "bn"; set(v) = sp.edit().putString("hw_lang", v).apply()
    var translateOn: Boolean get() = sp.getBoolean("translate_on", true); set(v) = sp.edit().putBoolean("translate_on", v).apply()
    var swipeUp: Boolean get() = sp.getBoolean("swipe_up", true); set(v) = sp.edit().putBoolean("swipe_up", v).apply()
    /**
     * Clipboard items older than this many hours are removed (pins stay). 0 = keep. v3.20: a phone that never chose
     * gets 1 hour when its clipboard history is still empty (new installs); one that already keeps items keeps «never».
     */
    var clipExpireH: Int
        get() {
            if (!sp.contains("clip_expire_h")) { val d = if (sp.getString("clips", "").isNullOrEmpty()) 1 else 0; sp.edit().putInt("clip_expire_h", d).apply(); return d }
            return sp.getInt("clip_expire_h", 0)
        }
        set(v) = sp.edit().putInt("clip_expire_h", v).apply()
    /** v3.20 the time each clipboard item was copied (same order as [clips]). */
    fun clipTimesList(): List<Long> = clipTimes

    // v3.20 voice: how tech / AI names are spelled («en» ChatGPT, «bn» চ্যাটজিপিটি, «off») and the user's own words
    var voiceBrandStyle: String get() = sp.getString("voice_brand_style", "en") ?: "en"; set(v) = sp.edit().putString("voice_brand_style", v).apply()
    var voiceCustomVocab: String get() = sp.getString("voice_custom_vocab", "") ?: ""; set(v) = sp.edit().putString("voice_custom_vocab", v).apply()
    // v3.20 «আমার তথ্য»: quick insert with @name, @phone, @email, @addr (and offered in email / phone fields)
    var meName: String get() = sp.getString("me_name", "") ?: ""; set(v) = sp.edit().putString("me_name", v).apply()
    var mePhone: String get() = sp.getString("me_phone", "") ?: ""; set(v) = sp.edit().putString("me_phone", v).apply()
    var meEmail: String get() = sp.getString("me_email", "") ?: ""; set(v) = sp.edit().putString("me_email", v).apply()
    var meAddr: String get() = sp.getString("me_addr", "") ?: ""; set(v) = sp.edit().putString("me_addr", v).apply()
    /** v4.2 «আমার তথ্য»: show matching saved details in the bar while typing (the list itself is in [InfoStore]). */
    var infoChips: Boolean get() = sp.getBoolean("info_chips", true); set(v) = sp.edit().putBoolean("info_chips", v).apply()
    /** v4.2 Settings › থিম: favourite themes, recently used ones (newest first) and the open category ([ThemeCats]). */
    var themeFavs: List<String> get() = ThemeCats.parseList(sp.getString("theme_favs", "")); set(v) = sp.edit().putString("theme_favs", v.joinToString(",")).apply()
    var themeRecent: List<String> get() = ThemeCats.parseList(sp.getString("theme_recent", "")); set(v) = sp.edit().putString("theme_recent", v.joinToString(",")).apply()
    var themeCat: String get() = sp.getString("theme_cat", ThemeCats.ALL) ?: ThemeCats.ALL; set(v) = sp.edit().putString("theme_cat", v).apply()
    /** v3.20: a typed word that is one of the user's shortcuts (without «!») offers its text in the bar. */
    // v3.21 private mode: on by itself in password / «no personalized learning» fields (the manual switch is incognito)
    var privateAuto: Boolean get() = sp.getBoolean("private_auto", true); set(v) = sp.edit().putBoolean("private_auto", v).apply()
    // v3.21 split keyboard on wide screens (tablets, landscape; width ≥ 600 dp)
    var splitKeys: Boolean get() = sp.getBoolean("split_keys", true); set(v) = sp.edit().putBoolean("split_keys", v).apply()
    // v3.21 currency rates cache (USD based) and when they were fetched
    fun rates(): Currency.Rates? = Currency.Rates.decode(sp.getString("cur_rates", null), sp.getLong("cur_rates_at", 0L))
    fun saveRates(r: Currency.Rates) { sp.edit().putString("cur_rates", r.encode()).putLong("cur_rates_at", r.at).apply() }
    var snipSuggest: Boolean get() = sp.getBoolean("snip_suggest", true); set(v) = sp.edit().putBoolean("snip_suggest", v).apply()
    private var clipTimes: List<Long>
        get() = (sp.getString("clip_ts", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }
        set(v) = sp.edit().putString("clip_ts", v.joinToString(",")).apply()
    /** Adds a copied text at the top of the history, with its time. */
    fun addClip(t: String) {
        clipExpireH // settles the v3.20 default before the first item is stored
        val old = clips; val times = clipTimes
        val now = System.currentTimeMillis()
        val pairs = (listOf(t to now) + old.mapIndexed { i, c -> c to (times.getOrNull(i) ?: now) }.filter { it.first != t }).take(30)
        clips = pairs.map { it.first }; clipTimes = pairs.map { it.second }
    }
    /** Drops clipboard items past the auto-expire time. */
    fun pruneClips() {
        val h = clipExpireH; val codeMin = if (clipHideSensitive) clipCodeMin else 0
        val old = clips; val times = clipTimes; val now = System.currentTimeMillis(); val pinned = pins.toHashSet()
        // v4.3: unpinned verification codes go after clipCodeMin minutes (ClipSafety), everything else after h hours
        val keep = old.indices.filter { i -> val ts = times.getOrNull(i) ?: now
            ClipSafety.keep(old[i], old[i] in pinned, now - ts, h, codeMin) }
        if (keep.size != old.size) { clips = keep.map { old[it] }; clipTimes = keep.map { times.getOrNull(it) ?: now } }
    }
    fun removeClip(t: String) {
        val old = clips; val times = clipTimes
        val keep = old.indices.filter { old[it] != t }
        clips = keep.map { old[it] }; clipTimes = keep.map { times.getOrNull(it) ?: System.currentTimeMillis() }
    }
    fun clearClips(keepPinned: Boolean) {
        val pins = this.pins; val old = clips; val times = clipTimes
        val keep = if (keepPinned) old.indices.filter { old[it] in pins } else emptyList()
        clips = keep.map { old[it] }; clipTimes = keep.map { times.getOrNull(it) ?: System.currentTimeMillis() }
        // an explicit full clear also drops the pins themselves and any remembered one-time codes
        if (!keepPinned) sp.edit().remove("clip_pins").remove("otp_seen").remove("otp_used").apply()
    }

    // update check (v3.6.1: check and notify only, the browser downloads)
    var updAuto: Boolean get() = sp.getBoolean("upd_auto", true); set(v) = sp.edit().putBoolean("upd_auto", v).apply()
    var updNotify: Boolean get() = sp.getBoolean("upd_notify", true); set(v) = sp.edit().putBoolean("upd_notify", v).apply()
    var updLastCheck: Long get() = sp.getLong("upd_last_check", 0); set(v) = sp.edit().putLong("upd_last_check", v).apply()
    var updFeed: String get() = sp.getString("upd_feed", "") ?: ""; set(v) = sp.edit().putString("upd_feed", v).apply()
    var updNotified: String get() = sp.getString("upd_notified", "") ?: ""; set(v) = sp.edit().putString("upd_notified", v).apply()
    var updAskedNotif: Boolean get() = sp.getBoolean("upd_asked_notif", false); set(v) = sp.edit().putBoolean("upd_asked_notif", v).apply()
    /** Drops settings that only v3.6's in-app download used. */
    fun dropOldUpdateKeys() { if (listOf("upd_auto_dl", "upd_wifi", "upd_ready").any { sp.contains(it) }) sp.edit().remove("upd_auto_dl").remove("upd_wifi").remove("upd_ready").apply() }

    // v3.8 Whisper voice (Groq). v3.9: a built-in key ships with the app, so Whisper works with no setup.
    /** The user's own optional key; it lives only in these local prefs, is left out of backups and overrides the built-in key. */
    var groqKey: String get() = sp.getString("groq_key", "") ?: ""; set(v) = sp.edit().putString("groq_key", v.trim()).apply()
    val hasBuiltInKey get() = BuiltInKey.value.isNotEmpty()
    val usingOwnKey get() = groqKey.isNotBlank()
    /** The key a Whisper call uses: the user's own when set, else the built-in one ("" in builds without it). */
    val activeKey: String get() = groqKey.ifBlank { BuiltInKey.value }
    /**
     * v3.10: "smart" = Bangla through the phone's own recognizer (Google) inside the keyboard, English through Whisper;
     * "phone" = always the phone's recognizer; "whisper" = always Whisper on Groq. Smart is the default for everyone:
     * an engine chosen in v3.8/v3.9 is reset to smart once (the "voice_v310" flag), later choices are kept.
     */
    var voiceEngine: String
        get() {
            if (!sp.getBoolean("voice_v310", false)) { sp.edit().putString("voice_engine", "smart").putBoolean("voice_v310", true).apply(); return "smart" }
            return when (val v = sp.getString("voice_engine", null)) { "phone", "whisper", "smart" -> v; else -> "smart" }
        }
        set(v) = sp.edit().putString("voice_engine", v).putBoolean("voice_v310", true).apply()
    /** Whisper can run at all (a key is available). */
    val whisperReady get() = activeKey.isNotBlank()
    val useWhisper get() = voiceEngine == "whisper" && whisperReady
    /** Longest single recording in seconds (default 60, at most 120) to protect the shared quota. */
    var voiceMaxS: Int get() = sp.getInt("voice_max_s", 60).coerceIn(15, 120); set(v) = sp.edit().putInt("voice_max_s", v.coerceIn(15, 120)).apply()
    /** "layout" (follow the current layout), "auto", "bn", "en" */
    var voiceLang: String get() = sp.getString("voice_lang", "layout") ?: "layout"; set(v) = sp.edit().putString("voice_lang", v).apply()
    var voiceAiClean: Boolean get() = sp.getBoolean("voice_ai_clean", true); set(v) = sp.edit().putBoolean("voice_ai_clean", v).apply()
    var voiceFast: Boolean get() = sp.getBoolean("voice_fast", false); set(v) = sp.edit().putBoolean("voice_fast", v).apply()
    /** Seconds of silence before recording stops by itself; 0 = only the ✓ button. */
    var voiceSilenceS: Int get() = sp.getInt("voice_silence_s", 2); set(v) = sp.edit().putInt("voice_silence_s", v).apply()

    // v3.12
    /** Long dictation: listen again after every pause until ✓ or a long silence. */
    var voiceLong: Boolean get() = sp.getBoolean("voice_long", true); set(v) = sp.edit().putBoolean("voice_long", v).apply()
    /** Show the words in the text field while speaking (composing text). */
    var voiceLive: Boolean get() = sp.getBoolean("voice_live", true); set(v) = sp.edit().putBoolean("voice_live", v).apply()
    /** «দাঁড়ি», «কমা», «নতুন লাইন», «মুছে ফেলো» … */
    var voiceCommands: Boolean get() = sp.getBoolean("voice_cmds", true); set(v) = sp.edit().putBoolean("voice_cmds", v).apply()
    /** । or ? at the end of an utterance that has no end mark. */
    var voiceAutoPunct: Boolean get() = sp.getBoolean("voice_auto_punct", true); set(v) = sp.edit().putBoolean("voice_auto_punct", v).apply()
    /** Prefer the phone's offline recognizer when the language is installed for offline use (Android 13+). */
    /**
     * v4.6 voice engine: "auto" = offline tinyasr for Bangla when its model is downloaded, else the phone's recognizer;
     * "tiny" = always offline (tinyasr) for Bangla, the model is downloaded on first use; "google" = as before v4.6.
     */
    var voiceAsr: String
        get() = when (val v = sp.getString("voice_asr", "auto")) { "auto", "tiny", "google" -> v!!; else -> "auto" }
        set(v) = sp.edit().putString("voice_asr", v).apply()
    var voiceOffline: Boolean get() = sp.getBoolean("voice_offline", true); set(v) = sp.edit().putBoolean("voice_offline", v).apply()
    /** Bangla spell check: corrections for a misspelled word in the suggestion strip. */
    var spellCheck: Boolean get() = sp.getBoolean("spell_check", true); set(v) = sp.edit().putBoolean("spell_check", v).apply()
    /** Floating keyboard: smaller, movable, the app stays usable around it. */
    var floating: Boolean get() = sp.getBoolean("floating", false); set(v) = sp.edit().putBoolean("floating", v).apply()
    var floatX: Int get() = sp.getInt("float_x", -1); set(v) = sp.edit().putInt("float_x", v).apply()
    var floatY: Int get() = sp.getInt("float_y", -1); set(v) = sp.edit().putInt("float_y", v).apply()
    var floatW: Int get() = sp.getInt("float_w", 78).coerceIn(55, 95); set(v) = sp.edit().putInt("float_w", v.coerceIn(55, 95)).apply()

    fun baseTheme(ctx: Context): Theme {
        if (theme == "custom") return Themes.custom(cColor("bg", 0xFF101826.toInt()), cColor("key", 0xFF1E2A3D.toInt()), cColor("text", 0xFFF2EEE6.toInt()), cColor("accent", 0xFFC9A961.toInt()))
        if (theme == "auto") {
            val night = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            // v4.0: «অটো» follows the phone's dark mode with the new minimal MatraKi light / dark look
            return if (night) Themes.m4Dark else Themes.m4Light
        }
        return (Themes.all[theme] ?: Themes.all["onyx"]!!).second
    }

    /** Second color of the custom theme's gradient background, 0 = none. */
    fun gradient() = if (theme == "custom") cColor("grad", 0) else 0

    fun themeObj(ctx: Context): Theme {
        val b = baseTheme(ctx)
        if (gradient() != 0 && !(bgImage && java.io.File(ctx.filesDir, "kb_bg.jpg").exists())) {
            fun g(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
            return Theme(0, g(b.key, 0xD0), g(b.keyPressed, 0xF0), g(b.special, 0xC0), b.text, b.hint, b.accent, b.accentText, g(b.strip, 0x60), 0, g(b.border, 0x99), b.dark)
        }
        if (!bgImage || !java.io.File(ctx.filesDir, "kb_bg.jpg").exists()) return Themes.overlay(b)
        fun a(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
        // photo theme: see-through keys over the user's picture
        return Theme(0, a(b.key, 0xB8), a(b.keyPressed, 0xE0), a(b.special, 0xC8), b.text, b.hint, b.accent, b.accentText, a(b.strip, 0x8C), 0, a(b.border, 0x99), b.dark)
    }
}
