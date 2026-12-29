package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * v4.2 «আমার তথ্য» tool inside the keyboard: every saved name, phone number, e-mail and address, one tap types it;
 * below, «তারিখ ও সময়» chips (today in Bangla and English, বঙ্গাব্দ, হিজরি, the time). Shows a short notice instead of
 * the entries in password fields and in private mode.
 */
@SuppressLint("ViewConstructor")
class MyInfoPanel(ctx: Context, th: Theme, h: Int, en: Boolean, entries: List<InfoEntry>, blocked: String?, dates: List<String>,
                  onInsert: (String) -> Unit, onEdit: () -> Unit, onBack: () -> Unit) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL
        val pal = ToolPal.of(th)
        setBackgroundColor(pal.bg)
        val d = { v: Float -> Ui.dp(ctx, v) }
        val face = Ui.bangla ?: ClipPanel.tiroFace(ctx)
        fun L(bn: String, e: String) = if (en) e else bn
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, d(8f), 0) }
        head.addView(Ui.icon(ctx, R.drawable.lc_chevron_left, pal.text) { onBack() }.apply { contentDescription = L("ফিরে যান", "Back") }, LayoutParams(d(44f), d(42f)))
        head.addView(TextView(ctx).apply { text = L("আমার তথ্য", "My details"); setTextColor(pal.text); textSize = 15.5f; typeface = face; isSingleLine = true }, LayoutParams(0, -2, 1f))
        head.addView(TextView(ctx).apply {
            text = L("সম্পাদনা", "Edit"); typeface = face; textSize = 13f; setTextColor(pal.accent); gravity = Gravity.CENTER
            background = Ui.bgStroke(0, d(15f).toFloat(), (pal.accent and 0x00FFFFFF) or 0x88000000.toInt(), d(1f)); setPadding(d(14f), 0, d(14f), 0)
            setOnClickListener { onEdit() }
        }, LayoutParams(-2, d(30f)))
        addView(head, LayoutParams(-1, d(42f)))
        val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(d(10f), 0, d(10f), d(8f)) }
        fun note(t: String) = TextView(ctx).apply { text = t; typeface = face; textSize = 14f; setTextColor(pal.mut); setPadding(d(8f), d(10f), d(8f), d(10f)) }
        when {
            blocked != null -> col.addView(note(blocked))
            entries.isEmpty() -> col.addView(note(L("এখনো কিছু সেভ করা নেই। «সম্পাদনা» চেপে নাম, ফোন, ইমেইল আর ঠিকানা যোগ করুন (যত খুশি, যেমন বাড়ি / অফিস)।",
                "Nothing saved yet. Tap «Edit» to add names, phone numbers, e-mails and addresses (as many as you like, e.g. home / office).")))
            else -> for (e in entries) {
                val row = LinearLayout(ctx).apply {
                    orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(10f), d(8f), d(12f), d(8f))
                    background = Ui.bg(pal.card, d(14f).toFloat()); isClickable = true; setOnClickListener { onInsert(e.value) }
                    contentDescription = L(e.type.bn, e.type.en) + ": " + e.value
                }
                val tile = FrameLayout(ctx).apply { background = Ui.bg((pal.accent and 0x00FFFFFF) or 0x24000000, d(16f).toFloat()) }
                tile.addView(ImageView(ctx).apply { setImageResource(iconOf(e.type)); setColorFilter(pal.accent) }, FrameLayout.LayoutParams(d(18f), d(18f), Gravity.CENTER))
                row.addView(tile, LayoutParams(d(32f), d(32f)))
                val tx = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(d(10f), 0, 0, 0) }
                tx.addView(TextView(ctx).apply { text = (if (e.label.isNotEmpty()) e.label + " · " else "") + L(e.type.bn, e.type.en); typeface = face; textSize = 11.5f; setTextColor(pal.mut); isSingleLine = true })
                tx.addView(TextView(ctx).apply {
                    text = e.value.replace('\n', ' '); textSize = 15f; setTextColor(pal.text); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                    typeface = if (e.value.any { it in '\u0980'..'\u09FF' }) face else Typeface.DEFAULT
                })
                row.addView(tx, LayoutParams(0, -2, 1f))
                col.addView(row, LayoutParams(-1, -2).apply { topMargin = d(6f) })
            }
        }
        if (dates.isNotEmpty()) {
            col.addView(TextView(ctx).apply { text = L("তারিখ ও সময়", "Date & time"); typeface = face; textSize = 12.5f; setTextColor(pal.mut); setPadding(d(6f), d(12f), 0, d(4f)) })
            val r = LinearLayout(ctx).apply { orientation = HORIZONTAL }
            for (t in dates) r.addView(Ui.chip(ctx, t, th, 14f).apply {
                setTextColor(pal.text); background = Ui.bg(pal.card, d(16f).toFloat()); setOnClickListener { onInsert(t) }
                if (Ui.bangla == null && t.any { it in '\u0980'..'\u09FF' }) typeface = face
            }, LayoutParams(-2, d(34f)).apply { rightMargin = d(6f) })
            col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(r) })
        }
        addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) }, LayoutParams(-1, 0, 1f))
        layoutParams = LayoutParams(-1, h)
    }
    companion object {
        fun iconOf(t: InfoType) = when (t) { InfoType.NAME -> R.drawable.lc_user; InfoType.PHONE -> R.drawable.lc_phone; InfoType.EMAIL -> R.drawable.lc_mail; InfoType.ADDR -> R.drawable.lc_map_pin }
    }
}
