// BijoyConverter.cpp — Bijoy (SutonnyMJ) <-> Unicode Bengali. C++17, QtCore only.
#include "BijoyConverter.h"
#include <QHash>
#include <QTextCodec>
#include <algorithm>

namespace matraki {
namespace {

struct Pair { const char *a; const char *b; };

// ---------- Bijoy glyph -> Unicode (visual order; reordered afterwards) ----------
// Reph '©' maps to a private marker so it can never be confused with a real র্.
constexpr char16_t REPH_MARK = 0xE000;

const Pair kB2U[] = {
    {"Av", "আ"}, {"i¨", "র\u200D্য"}, {"yy", "ু"}, {"vv", "া"}, {"„„", "ৃ"},
    {"A", "অ"}, {"B", "ই"}, {"C", "ঈ"}, {"D", "উ"}, {"E", "ঊ"}, {"F", "ঋ"},
    {"G", "এ"}, {"H", "ঐ"}, {"I", "ও"}, {"J", "ঔ"},
    {"K", "ক"}, {"L", "খ"}, {"M", "গ"}, {"N", "ঘ"}, {"O", "ঙ"}, {"P", "চ"},
    {"Q", "ছ"}, {"R", "জ"}, {"S", "ঝ"}, {"T", "ঞ"}, {"U", "ট"}, {"V", "ঠ"},
    {"W", "ড"}, {"X", "ঢ"}, {"Y", "ণ"}, {"Z", "ত"}, {"_", "থ"}, {"`", "দ"},
    {"a", "ধ"}, {"b", "ন"}, {"c", "প"}, {"d", "ফ"}, {"e", "ব"}, {"f", "ভ"},
    {"g", "ম"}, {"h", "য"}, {"i", "র"}, {"j", "ল"}, {"k", "শ"}, {"l", "ষ"},
    {"m", "স"}, {"n", "হ"},
    {"o", "\u09A1\u09BC"}, {"p", "\u09A2\u09BC"}, {"q", "\u09AF\u09BC"},
    {"r", "ৎ"}, {"s", "ং"}, {"t", "ঃ"}, {"u", "ঁ"},
    {"0", "০"}, {"1", "১"}, {"2", "২"}, {"3", "৩"}, {"4", "৪"},
    {"5", "৫"}, {"6", "৬"}, {"7", "৭"}, {"8", "৮"}, {"9", "৯"},
    {"v", "া"}, {"w", "ি"}, {"x", "ী"}, {"y", "ু"}, {"z", "ু"}, {"“", "ু"},
    {"–", "ু"}, {"æ", "ু"}, {"~", "ূ"}, {"ƒ", "ূ"}, {"‚", "ূ"}, {"„", "ৃ"},
    {"…", "ৃ"}, {"†", "ে"}, {"‡", "ে"}, {"ˆ", "ৈ"}, {"‰", "ৈ"}, {"Š", "ৗ"},
    {"|", "।"}, {"&", "্\u200C"}, {"Ð", "–"}, {"Ñ", "—"},
    {"Ò", "“"}, {"Ó", "”"}, {"Ô", "‘"}, {"Õ", "’"},
    {"•", "ঙ্"}, {"”", "চ্"}, {"˜", "দ্"}, {"™", "দ্"}, {"š", "ন্"}, {"›", "ন্"},
    {"¤", "ম্"}, {"®", "ষ্"}, {"¯", "স্"},
    {"^", "্ব"}, {"Ÿ", "্ব"}, {"¡", "্ব"}, {"¦", "্ব"}, {"‘", "্তু"}, {"’", "্থ"},
    {"‹", "্ক"}, {"Œ", "্ক্র"}, {"—", "্ত"}, {"œ", "্ন"}, {"è", "্ন"}, {"¢", "্ভ"},
    {"£", "্ভ্র"}, {"¥", "্ম"}, {"§", "্ম"}, {"¨", "্য"}, {"ª", "্র"}, {"«", "্র"},
    {"Ö", "্র"}, {"¬", "্ল"}, {"\u00AD", "্ল"}, {"ø", "্ল"}, {"¿", "্ত্র"}, {"ú", "্প"},
    {"Í", "ত"},
    {"©", "\uE000"},
    {"°", "ক্ক"}, {"±", "ক্ট"}, {"²", "ক্ষ্ম"}, {"³", "ক্ত"}, {"´", "ক্ম"},
    {"µ", "ক্র"}, {"¶", "ক্ষ"}, {"ÿ", "ক্ষ"}, {"·", "ক্স"}, {"¸", "গু"},
    {"¹", "জ্ঞ"}, {"Á", "জ্ঞ"}, {"º", "গ্দ"}, {"»", "গ্ধ"}, {"¼", "ঙ্ক"},
    {"½", "ঙ্গ"}, {"¾", "জ্জ"}, {"À", "জ্ঝ"}, {"Â", "ঞ্চ"}, {"Ã", "ঞ্ছ"},
    {"Ä", "ঞ্জ"}, {"Å", "ঞ্ঝ"}, {"Æ", "ট্ট"}, {"Ç", "ড্ড"}, {"È", "ণ্ট"},
    {"É", "ণ্ঠ"}, {"Ê", "ণ্ড"}, {"Ë", "ত্ত"}, {"Ì", "ত্থ"}, {"Î", "ত্র"},
    {"Ï", "দ্দ"}, {"×", "দ্ধ"}, {"Ø", "দ্ব"}, {"Ù", "দ্ম"}, {"Ú", "ন্ঠ"},
    {"Û", "ন্ড"}, {"Ü", "ন্ধ"}, {"Ý", "ন্স"}, {"Þ", "প্ট"}, {"ß", "প্ত"},
    {"à", "প্প"}, {"á", "প্স"}, {"â", "ব্জ"}, {"ã", "ব্দ"}, {"ä", "ব্ধ"},
    {"å", "ভ্র"}, {"ç", "ম্ফ"}, {"é", "ল্ক"}, {"ê", "ল্গ"}, {"ë", "ল্ট"},
    {"ì", "ল্ড"}, {"í", "ল্প"}, {"î", "ল্ফ"}, {"ï", "শু"}, {"ð", "শ্চ"},
    {"ñ", "শ্ছ"}, {"ò", "ষ্ণ"}, {"ó", "ষ্ট"}, {"ô", "ষ্ঠ"}, {"õ", "ষ্ফ"},
    {"ö", "স্খ"}, {"÷", "স্ট"}, {"ù", "স্ফ"}, {"û", "হু"}, {"ü", "হৃ"},
    {"ý", "হ্ন"}, {"þ", "হ্ম"},
};

// ---------- Unicode -> Bijoy (keys are NFD) ----------
const Pair kU2B[] = {
    {"অ", "A"}, {"আ", "Av"}, {"ই", "B"}, {"ঈ", "C"}, {"উ", "D"}, {"ঊ", "E"},
    {"ঋ", "F"}, {"এ", "G"}, {"ঐ", "H"}, {"ও", "I"}, {"ঔ", "J"},
    {"ক", "K"}, {"খ", "L"}, {"গ", "M"}, {"ঘ", "N"}, {"ঙ", "O"}, {"চ", "P"},
    {"ছ", "Q"}, {"জ", "R"}, {"ঝ", "S"}, {"ঞ", "T"}, {"ট", "U"}, {"ঠ", "V"},
    {"ড", "W"}, {"ঢ", "X"}, {"ণ", "Y"}, {"ত", "Z"}, {"থ", "_"}, {"দ", "`"},
    {"ধ", "a"}, {"ন", "b"}, {"প", "c"}, {"ফ", "d"}, {"ব", "e"}, {"ভ", "f"},
    {"ম", "g"}, {"য", "h"}, {"র", "i"}, {"ল", "j"}, {"শ", "k"}, {"ষ", "l"},
    {"স", "m"}, {"হ", "n"},
    {"\u09A1\u09BC", "o"}, {"\u09A2\u09BC", "p"}, {"\u09AF\u09BC", "q"},
    {"ৎ", "r"}, {"ং", "s"}, {"ঃ", "t"}, {"ঁ", "u"},
    {"০", "0"}, {"১", "1"}, {"২", "2"}, {"৩", "3"}, {"৪", "4"},
    {"৫", "5"}, {"৬", "6"}, {"৭", "7"}, {"৮", "8"}, {"৯", "9"},
    {"া", "v"}, {"ি", "w"}, {"ী", "x"}, {"ু", "y"}, {"ূ", "~"}, {"ৃ", "„"},
    {"ে", "‡"}, {"ৈ", "ˆ"}, {"ৗ", "Š"}, {"।", "|"}, {"্", "&"},
    {"্ব", "¦"}, {"্য", "¨"}, {"্র", "Ö"}, {"্ল", "¬"}, {"্ন", "œ"}, {"্ম", "¥"},
    {"্ত", "—"}, {"্থ", "’"}, {"্ক", "‹"}, {"্ভ", "¢"}, {"্প", "ú"},
    {"্ত্র", "¿"}, {"্ক্র", "Œ"}, {"্ভ্র", "£"},
    {"ঙ্", "•"}, {"চ্", "”"}, {"দ্", "˜"}, {"ন্", "š"}, {"ম্", "¤"}, {"ষ্", "®"}, {"স্", "¯"},
    {"ক্ক", "°"}, {"ক্ট", "±"}, {"ক্ষ্ম", "²"}, {"ক্ত", "³"}, {"ক্ম", "´"},
    {"ক্র", "µ"}, {"ক্ষ", "¶"}, {"ক্স", "·"}, {"জ্ঞ", "Á"}, {"গ্দ", "º"},
    {"গ্ধ", "»"}, {"ঙ্ক", "¼"}, {"ঙ্গ", "½"}, {"ঙ্ক্ষ", "•¶"}, {"জ্জ", "¾"},
    {"জ্ঝ", "À"}, {"ঞ্চ", "Â"}, {"ঞ্ছ", "Ã"}, {"ঞ্জ", "Ä"}, {"ঞ্ঝ", "Å"},
    {"ট্ট", "Æ"}, {"ড্ড", "Ç"}, {"ণ্ট", "È"}, {"ণ্ঠ", "É"}, {"ণ্ড", "Ê"},
    {"ত্ত", "Ë"}, {"ত্থ", "Ì"}, {"ত্র", "Î"}, {"দ্দ", "Ï"}, {"দ্ধ", "×"},
    {"দ্ব", "Ø"}, {"দ্ম", "Ù"}, {"ন্ঠ", "Ú"}, {"ন্ড", "Û"}, {"ন্ধ", "Ü"},
    {"ন্স", "Ý"}, {"প্ট", "Þ"}, {"প্ত", "ß"}, {"প্প", "à"}, {"প্স", "á"},
    {"ব্জ", "â"}, {"ব্দ", "ã"}, {"ব্ধ", "ä"}, {"ভ্র", "å"}, {"ম্ফ", "ç"},
    {"ল্ক", "é"}, {"ল্গ", "ê"}, {"ল্ট", "ë"}, {"ল্ড", "ì"}, {"ল্প", "í"},
    {"ল্ফ", "î"}, {"শ্চ", "ð"}, {"শ্ছ", "ñ"}, {"ষ্ণ", "ò"}, {"ষ্ট", "ó"},
    {"ষ্ঠ", "ô"}, {"ষ্ফ", "õ"}, {"স্খ", "ö"}, {"স্ট", "÷"}, {"স্ফ", "ù"},
    {"হ্ন", "ý"}, {"হ্ম", "þ"},
    {"ন্ত", "šÍ"}, {"স্ত", "¯Í"}, {"ন্ত্র", "š¿"}, {"স্ত্র", "¯¿"}, {"ন্থ", "š’"},
    {"স্থ", "¯’"}, {"স্ক", "¯‹"}, {"স্ক্র", "¯Œ"}, {"স্প", "¯ú"}, {"স্ম", "¯§"},
    {"স্ন", "¯œ"}, {"স্ব", "¯^"}, {"জ্ব", "R¡"}, {"ত্ব", "Z¡"},
    {"ম্প", "¤c"}, {"ম্প্র", "¤cÖ"}, {"ম্ব", "¤^"}, {"ম্ভ", "¤¢"},
    {"ল্ল", "jø"}, {"ম্ম", "¤§"}, {"র\u200D্য", "i¨"},
};

const Pair kU2BKar[] = {
    {"গু", "¸"}, {"শু", "ï"}, {"হু", "û"}, {"হৃ", "ü"}, {"রু", "iæ"}, {"রূ", "iƒ"},
    {"ন্তু", "š‘"}, {"স্তু", "¯‘"},
};

struct Table {
    QHash<QString, QString> map;
    int maxLen = 1;
    template <size_t N> explicit Table(const Pair (&p)[N]) {
        for (const Pair &e : p) {
            const QString k = QString::fromUtf8(e.a);
            map.insert(k, QString::fromUtf8(e.b));
            maxLen = std::max(maxLen, int(k.size()));
        }
    }
    QString apply(const QString &s) const {
        QString out;
        out.reserve(s.size() * 2);
        for (int i = 0; i < s.size();) {
            int n = std::min(maxLen, int(s.size()) - i);
            for (; n > 0; --n) {
                auto it = map.constFind(s.mid(i, n));
                if (it != map.constEnd()) { out += *it; break; }
            }
            if (n == 0) { out += s.at(i); n = 1; }
            i += n;
        }
        return out;
    }
};

const Table &b2u() { static const Table t(kB2U); return t; }
const Table &u2b() {
    static const Table t = [] {
        Table x(kU2B);
        const char *halves[] = {"ঙ", "চ", "দ", "ন", "ম", "ষ", "স"};
        const char *phalas[] = {"র", "য", "ব", "ল", "ন"};
        for (const char *h : halves)
            for (const char *p : phalas) {
                const QString base = QString::fromUtf8(h), ph = QString::fromUtf8(p);
                const QString key = base + QChar(0x09CD) + ph;
                if (!x.map.contains(key))
                    x.map.insert(key, x.map.value(base) + x.map.value(QChar(0x09CD) + ph));
            }
        return x;
    }();
    return t;
}
const Table &u2bKar() { static const Table t(kU2BKar); return t; }

constexpr char16_t HASANTA = 0x09CD, NUKTA = 0x09BC, RA = 0x09B0, ZWJ = 0x200D,
                   E_KAR = 0x09C7, AA_KAR = 0x09BE, AU_LEN = 0x09D7, CANDRA = 0x0981;

inline bool isCons(QChar c) {
    const char16_t u = c.unicode();
    return (u >= 0x0995 && u <= 0x09B9) || u == 0x09DC || u == 0x09DD || u == 0x09DF;
}
inline bool isPreKar(QChar c) { const auto u = c.unicode(); return u == 0x09BF || u == 0x09C7 || u == 0x09C8; }
inline bool isPostKar(QChar c) {
    const auto u = c.unicode();
    return u == 0x09BE || (u >= 0x09C0 && u <= 0x09C4) || u == 0x09CB || u == 0x09CC || u == 0x09D7;
}
inline bool isVowelSign(QChar c) { return isPreKar(c) || isPostKar(c); }
inline QChar at(const QString &s, int i) { return (i >= 0 && i < s.size()) ? s.at(i) : QChar(); }

int clusterLen(const QString &s, int i) {
    if (!isCons(at(s, i))) return 0;
    int j = i + 1;
    if (at(s, j) == QChar(NUKTA)) ++j;
    for (;;) {
        int k = j;
        if (at(s, k) == QChar(ZWJ)) ++k;
        if (at(s, k) == QChar(HASANTA) && isCons(at(s, k + 1))) {
            j = k + 2;
            if (at(s, j) == QChar(NUKTA)) ++j;
        } else break;
    }
    return j - i;
}

QString moveReph(QString s) {
    for (int i = 0; i < s.size(); ++i) {
        if (s.at(i) != QChar(REPH_MARK)) continue;
        s.remove(i, 1);
        int k = i - 1;
        while (k >= 0 && (isPostKar(s.at(k)) || s.at(k) == QChar(CANDRA))) --k;
        if (k >= 0 && s.at(k) == QChar(NUKTA)) --k;
        if (k < 0 || !isCons(s.at(k))) { s.insert(i, QStringLiteral(u"র্")); ++i; continue; }
        while (k >= 2 && s.at(k - 1) == QChar(HASANTA)) {
            int p = k - 2;
            if (s.at(p) == QChar(NUKTA)) --p;
            if (p >= 0 && isCons(s.at(p))) k = p; else break;
        }
        s.insert(k, QStringLiteral(u"র্"));
        ++i;
    }
    return s;
}

QString movePreKars(const QString &s) {
    QString out;
    out.reserve(s.size());
    for (int i = 0; i < s.size();) {
        const QChar c = s.at(i);
        int len = isPreKar(c) ? clusterLen(s, i + 1) : 0;
        if (!len) { out += c; ++i; continue; }
        out += s.mid(i + 1, len);
        int j = i + 1 + len;
        const bool candraFirst = at(s, j) == QChar(CANDRA);
        const QChar next = at(s, candraFirst ? j + 1 : j);
        QChar kar = c;
        if (c == QChar(E_KAR) && next == QChar(AA_KAR)) kar = QChar(0x09CB);
        else if (c == QChar(E_KAR) && next == QChar(AU_LEN)) kar = QChar(0x09CC);
        out += kar;
        if (kar != c) {
            if (candraFirst) { out += QChar(CANDRA); j += 2; } else j += 1;
        }
        i = j;
    }
    return out;
}

QString fixCandrabindu(QString s) {
    for (int i = 0; i + 1 < s.size(); ++i)
        if (s.at(i) == QChar(CANDRA) && isVowelSign(s.at(i + 1))) {
            const QChar v = s.at(i + 1);
            s[i + 1] = s.at(i);
            s[i] = v;
            ++i;
        }
    return s;
}

} // namespace

QString decodeCp1252(const QByteArray &raw) {
    QTextCodec *c = QTextCodec::codecForName("Windows-1252");
    return c ? c->toUnicode(raw) : QString::fromLatin1(raw);
}

QString bijoyToUnicode(const QString &bijoy, bool nfc) {
    QString s = b2u().apply(bijoy);
    s.replace(QStringLiteral(u"্্"), QStringLiteral(u"্"));
    s = moveReph(s);
    s = movePreKars(s);
    s = fixCandrabindu(s);
    s.replace(QStringLiteral(u"অা"), QStringLiteral(u"আ"));
    return nfc ? s.normalized(QString::NormalizationForm_C) : s;
}

QString unicodeToBijoy(const QString &unicode) {
    const QString s = unicode.normalized(QString::NormalizationForm_D);
    QString out;
    out.reserve(s.size() * 2);
    int i = 0;
    while (i < s.size()) {
        bool reph = false;
        int start = i;
        if (s.at(i) == QChar(RA) && at(s, i + 1) == QChar(HASANTA) && isCons(at(s, i + 2))) {
            reph = true;
            start = i + 2;
        }
        const int len = clusterLen(s, start);
        if (!len) {
            int n = std::min(u2b().maxLen, int(s.size()) - i);
            for (; n > 0; --n) {
                auto it = u2b().map.constFind(s.mid(i, n));
                if (it != u2b().map.constEnd()) { out += *it; break; }
            }
            if (n == 0) { if (s.at(i) != QChar(ZWJ) && s.at(i) != QChar(0x200C)) out += s.at(i); n = 1; }
            i += n;
            continue;
        }
        QString cluster = s.mid(start, len);
        int j = start + len;
        if (at(s, j) == QChar(HASANTA) && !isCons(at(s, j + 1))) {
            cluster += QChar(HASANTA);
            ++j;
            if (at(s, j) == QChar(0x200C)) ++j;
        }
        QString pre, post;
        while (j < s.size() && isVowelSign(s.at(j))) {
            (isPreKar(s.at(j)) ? pre : post) += s.at(j);
            ++j;
        }
        QString tail;
        while (j < s.size() && (s.at(j) == QChar(CANDRA) || s.at(j) == QChar(0x0982) || s.at(j) == QChar(0x0983)))
            tail += s.at(j++);

        QString body;
        if (!post.isEmpty()) {
            auto it = u2bKar().map.constFind(cluster + post.at(0));
            if (it != u2bKar().map.constEnd()) { body = *it; post.remove(0, 1); }
        }
        if (body.isEmpty()) body = u2b().apply(cluster);
        out += u2b().apply(pre) + body + (reph ? QStringLiteral(u"©") : QString())
             + u2b().apply(post) + u2b().apply(tail);
        i = j;
    }
    return out;
}

} // namespace matraki
