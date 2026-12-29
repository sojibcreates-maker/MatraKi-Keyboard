/*
 *  MatraKi Keyboard — 1.6.0 logic tests (no network, no display):
 *  word recency, recent sentences, speech map, backup round trip, layout
 *  JSON, Google / Gemini parsing (fixtures), spelling corrections,
 *  secret store. Timing checks only with MATRAKI_PERF=1.
 *  Usage: smart-features-test <repo>/data <fixtures dir>
 */

#include <QCoreApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSet>
#include <QSettings>
#include <QTemporaryDir>
#include <cstdio>

#include "../../engine/common/RecentSentences.h"
#include "../../engine/common/UserDictionary.h"
#include "../BackupManager.h"
#include "../LayoutJson.h"
#include "../OnlineSuggest.h"
#include "../SpeechMap.h"
#include "../SpellSuggest.h"

static int failures = 0;
#define CHECK(cond)                                                              \
  do {                                                                           \
    if (!(cond)) {                                                               \
      std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);       \
      ++failures;                                                                \
    }                                                                            \
  } while (0)

static QByteArray readAll(const QString &p) {
  QFile f(p);
  return f.open(QIODevice::ReadOnly) ? f.readAll() : QByteArray();
}

static void testRecency(const QString &dir) {
  auto &d = MatraKi::UserDictionary::instance();
  d.setFilePath(QDir(dir).filePath(QStringLiteral("words.tsv")).toStdString());
  d.setLearningEnabled(true);
  const long long day = 86400, now = 1800000000;
  /* old habit: 10 times, a month ago; new word: 7 times, today */
  d.setClockForTest(now - 30 * day);
  for (int i = 0; i < 10; ++i) d.learn("ভালবাসি");
  d.setClockForTest(now);
  for (int i = 0; i < 7; ++i) d.learn("ভালোবাসি");
  CHECK(d.preferredIndex({"ভালবাসি", "ভালোবাসি"}) == 1);
  /* score: recent beats slightly higher count, very old high count wins */
  CHECK(MatraKi::UserDictionary::score(7, now, now) > MatraKi::UserDictionary::score(10, now - 30 * day, now));
  CHECK(MatraKi::UserDictionary::score(40, now - 30 * day, now) > MatraKi::UserDictionary::score(7, now, now));
  /* last-used survives a save + reload; 2-column files still load */
  d.flush();
  d.reload();
  CHECK(d.lastUsed("ভালোবাসি") == now);
  CHECK(d.count("ভালবাসি") == 10);
  QFile old(QDir(dir).filePath(QStringLiteral("old.tsv")));
  old.open(QIODevice::WriteOnly);
  old.write("আমরা\t4\n");
  old.close();
  CHECK(d.importFile(old.fileName().toStdString()) == 1);
  CHECK(d.count("আমরা") == 4 && d.lastUsed("আমরা") == 0);
  d.setClockForTest(0);
}

static void testSentences(const QString &dir) {
  auto &r = MatraKi::RecentSentences::instance();
  r.setFilePath(QDir(dir).filePath(QStringLiteral("sent.tsv")).toStdString());
  r.setEnabled(true);
  const long long now = 1800000000;
  r.add("আমি  ভাত খাই", now - 10 * 86400);
  r.add("আমি ভাত খাই", now - 10 * 86400);
  r.add("আমি ভাত খেতে ভালোবাসি", now);
  r.add("দুই শব্দ", now);  // too short
  auto c = r.complete("আমি ভাত", 3, now);
  CHECK(c.size() == 2);
  CHECK(!c.empty() && c[0] == "আমি ভাত খেতে ভালোবাসি");  // recent wins over 2× old
  CHECK(r.complete("আমি", 3, now).empty());              // one word: nothing
  CHECK(r.complete("আমি ভা", 3, now).empty());            // inside a word: nothing
  CHECK(MatraKi::RecentSentences::remainder("আমি ভাত খাই", "আমি ভাত") == "খাই");
  r.flush();
  r.reload();
  CHECK(r.entries().size() == 2);
  for (int i = 0; i < 520; ++i) r.add("বাক্য নম্বর " + std::to_string(i) + " শেষ", now + i);
  CHECK(r.entries().size() == MatraKi::RecentSentences::kCap);
  r.setEnabled(false);
  CHECK(r.complete("বাক্য নম্বর", 3, now).empty());
  r.setEnabled(true);
  r.clear();
  CHECK(r.entries().empty());
}

static void testSpeechMap(const QString &dir) {
  using SpeechMap::Entry;
  const QList<Entry> m = {{QStringLiteral("আমার ইমেইল"), QStringLiteral("sojib@example.com")},
                          {QStringLiteral("আমার"), QStringLiteral("[X]")},
                          {QStringLiteral("my phone"), QStringLiteral("+880 1700-000000")}};
  CHECK(SpeechMap::apply(QStringLiteral("এটা আমার ইমেইল"), m) == QStringLiteral("এটা sojib@example.com"));
  CHECK(SpeechMap::apply(QStringLiteral("call MY  Phone now"), m) == QStringLiteral("call +880 1700-000000 now"));
  /* never inside a longer word */
  CHECK(SpeechMap::apply(QStringLiteral("আমারটা"), m) == QStringLiteral("আমারটা"));
  CHECK(SpeechMap::apply(QStringLiteral("আমার বই"), m) == QStringLiteral("[X] বই"));
  CHECK(SpeechMap::apply(QStringLiteral("কিছু না"), {}) == QStringLiteral("কিছু না"));
  SpeechMap::setFilePathForTest(QDir(dir).filePath(QStringLiteral("speech-map.json")));
  CHECK(SpeechMap::save(m));
  CHECK(SpeechMap::load() == m);
  bool ok = true;
  CHECK(SpeechMap::fromJson("not json", &ok).isEmpty() && !ok);
}

static void testBackup(const QString &dir) {
  QDir d(dir);
  d.mkpath(QStringLiteral("src/layouts"));
  d.mkpath(QStringLiteral("dst/layouts"));
  auto put = [](const QString &p, const QByteArray &c) {
    QFile f(p);
    f.open(QIODevice::WriteOnly);
    f.write(c);
  };
  BackupManager::Paths src, dst;
  for (const QString &n : {QStringLiteral("user-words.tsv"), QStringLiteral("snippets.json"),
                           QStringLiteral("speech-map.json"), QStringLiteral("recent-sentences.tsv")}) {
    src.files.insert(n, d.filePath(QStringLiteral("src/") + n));
    dst.files.insert(n, d.filePath(QStringLiteral("dst/") + n));
  }
  src.layoutsDir = d.filePath(QStringLiteral("src/layouts"));
  dst.layoutsDir = d.filePath(QStringLiteral("dst/layouts"));
  put(src.files.value(QStringLiteral("user-words.tsv")), "আমি\t9\t1800000000\n");
  put(src.files.value(QStringLiteral("snippets.json")), "{\"!mail\": \"sojib@example.com\"}\n");
  put(src.files.value(QStringLiteral("speech-map.json")), SpeechMap::toJson({{QStringLiteral("ঠিকানা"), QStringLiteral("রোড ১, ঢাকা")}}));
  put(QDir(src.layoutsDir).filePath(QStringLiteral("Mine.json")), "{\"info\":{}}");
  QSettings in(d.filePath(QStringLiteral("in.ini")), QSettings::IniFormat);
  in.setValue(QStringLiteral("smart/learnWords"), false);
  in.setValue(QStringLiteral("appearance/fontPt"), 14);
  in.setValue(QStringLiteral("appearance/accent"), QStringLiteral("#1F6FEB"));
  in.setValue(QStringLiteral("online/geminiKey"), QStringLiteral("SECRET"));
  const QByteArray b = BackupManager::create(src, in, QStringLiteral("1.6.0"));
  CHECK(!b.contains("SECRET"));
  CHECK(BackupManager::describe(b).contains(QStringLiteral("user-words.tsv")));
  QSettings out(d.filePath(QStringLiteral("out.ini")), QSettings::IniFormat);
  const BackupManager::Result r = BackupManager::restore(b, dst, out);
  CHECK(r.ok);
  CHECK(r.files == 3 && r.layouts == 1);
  CHECK(readAll(dst.files.value(QStringLiteral("user-words.tsv"))) == QByteArray("আমি\t9\t1800000000\n"));
  CHECK(readAll(dst.files.value(QStringLiteral("snippets.json"))).contains("sojib@example.com"));
  CHECK(out.value(QStringLiteral("smart/learnWords")).toBool() == false);
  CHECK(out.value(QStringLiteral("appearance/fontPt")).toInt() == 14);
  CHECK(out.value(QStringLiteral("appearance/accent")).toString() == QStringLiteral("#1F6FEB"));
  CHECK(!out.contains(QStringLiteral("online/geminiKey")));
  CHECK(!BackupManager::restore("{}", dst, out).ok);
  CHECK(!BackupManager::restore("garbage", dst, out).ok);
  /* a file name with a path in a crafted backup never escapes the folder */
  QJsonObject evil = QJsonDocument::fromJson(b).object();
  QJsonObject lay;
  lay.insert(QStringLiteral("../../evil.json"), QStringLiteral("x"));
  evil.insert(QStringLiteral("layouts"), lay);
  const BackupManager::Result r2 = BackupManager::restore(QJsonDocument(evil).toJson(), dst, out);
  CHECK(r2.ok && r2.layouts == 0);
}

static void testLayouts(const QString &dataDir) {
  for (const QString &n : {QStringLiteral("Probhat.json"), QStringLiteral("National_Jatiya.json"),
                           QStringLiteral("Munir_Optima.json"), QStringLiteral("Borno.json"), QStringLiteral("Avro_Easy.json")}) {
    const QJsonObject o = QJsonDocument::fromJson(readAll(QDir(dataDir).filePath(n))).object();
    QString err;
    const bool ok = LayoutJson::validate(o, &err);
    if (!ok) std::fprintf(stderr, "  %s: %s\n", qPrintable(n), qPrintable(err));
    CHECK(ok);
  }
  const QJsonObject ph = QJsonDocument::fromJson(readAll(QDir(dataDir).filePath(QStringLiteral("avrophonetic.json")))).object();
  CHECK(LayoutJson::isPhonetic(ph));
  CHECK(!LayoutJson::validate(ph));
  const QJsonObject probhat = QJsonDocument::fromJson(readAll(QDir(dataDir).filePath(QStringLiteral("Probhat.json")))).object();
  CHECK(LayoutJson::value(probhat, 'a', LayoutJson::Mod::Normal) == QStringLiteral("অ") ||
        !LayoutJson::value(probhat, 'a', LayoutJson::Mod::Normal).isEmpty());
  CHECK(LayoutJson::value(probhat, '1', LayoutJson::Mod::Normal) == QStringLiteral("১"));
  CHECK(LayoutJson::jsonKey('!', LayoutJson::Mod::AltGr) == QStringLiteral("Key_Exclaim_AltGr"));
  CHECK(LayoutJson::keys().size() == 47);
  QMap<QString, QString> map;
  map.insert(LayoutJson::jsonKey('k', LayoutJson::Mod::Normal), QStringLiteral("ক"));
  map.insert(LayoutJson::jsonKey('K', LayoutJson::Mod::Normal), QStringLiteral("খ"));
  LayoutJson::Meta meta;
  meta.name = QStringLiteral("আমার লেআউট");
  const QJsonObject built = LayoutJson::build(meta, map);
  QString err;
  CHECK(LayoutJson::validate(built, &err));
  CHECK(LayoutJson::value(built, 'K', LayoutJson::Mod::Normal) == QStringLiteral("খ"));
  CHECK(built.value(QStringLiteral("layout")).toObject().value(QStringLiteral("Num1")).toString() == QStringLiteral("১"));
  QJsonObject bad = built;
  QJsonObject bl = bad.value(QStringLiteral("layout")).toObject();
  bl.insert(QStringLiteral("Key_a_Weird"), QStringLiteral("x"));
  bad.insert(QStringLiteral("layout"), bl);
  CHECK(!LayoutJson::validate(bad, &err) && err.contains(QStringLiteral("Key_a_Weird")));
  CHECK(LayoutJson::fileNameFor(QStringLiteral("My: Layout?")) == QStringLiteral("My_Layout_.json"));
}

static void testOnline(const QString &fx) {
  const QStringList g = OnlineParse::parseGoogle(readAll(fx + QStringLiteral("/google-ami.json")));
  CHECK(g.size() == 5 && g.first() == QStringLiteral("আমি"));
  CHECK(OnlineParse::parseGoogle(readAll(fx + QStringLiteral("/google-fail.json"))).isEmpty());
  CHECK(OnlineParse::parseGoogle("<html>").isEmpty());
  const QString url = OnlineParse::googleUrl(QStringLiteral("ami")).toString();
  CHECK(url.startsWith(QStringLiteral("https://inputtools.google.com/request?")));
  CHECK(url.contains(QStringLiteral("itc=bn-t-i0-und")) && url.contains(QStringLiteral("text=ami")));
  CHECK(OnlineParse::isSendableWord(QStringLiteral("valobashi")));
  CHECK(!OnlineParse::isSendableWord(QStringLiteral("a")));
  CHECK(!OnlineParse::isSendableWord(QStringLiteral("pass word")));
  CHECK(!OnlineParse::isSendableWord(QStringLiteral("user@mail")));
  CHECK(!OnlineParse::isSendableWord(QStringLiteral("12345")));
  QString err;
  const QString text = OnlineParse::parseGemini(readAll(fx + QStringLiteral("/gemini-ok.json")), &err);
  CHECK(text.contains(QStringLiteral("ভালো আছি")));
  const QStringList lines = OnlineParse::splitLines(text, 3);
  CHECK(lines == (QStringList{QStringLiteral("ভালো আছি"), QStringLiteral("খুব ভালো"), QStringLiteral("আলহামদুলিল্লাহ")}));
  CHECK(OnlineParse::parseGemini(readAll(fx + QStringLiteral("/gemini-error.json")), &err).isEmpty());
  CHECK(err.contains(QStringLiteral("API key not valid")));
  CHECK(OnlineParse::parseGemini(readAll(fx + QStringLiteral("/gemini-blocked.json")), &err).isEmpty());
  CHECK(err.contains(QStringLiteral("SAFETY")));
  const QJsonObject body = QJsonDocument::fromJson(OnlineParse::geminiBody(QStringLiteral("hi"))).object();
  CHECK(body.value(QStringLiteral("contents")).toArray().size() == 1);
  CHECK(!OnlineParse::geminiBody(QStringLiteral("x"), 10, 0.3, false).contains("thinkingBudget"));
  CHECK(OnlineParse::geminiUrl(QStringLiteral("gemini-2.5-flash")).toString().endsWith(QStringLiteral("models/gemini-2.5-flash:generateContent")));
  CHECK(OnlineParse::geminiUrl(QStringLiteral("../evil?x")).toString().contains(QStringLiteral("gemini-2.5-flash")));
  const QByteArray sealed = SecretStore::protect("AIza-test-key");
  CHECK(!sealed.contains("AIza-test-key"));
  CHECK(SecretStore::unprotect(sealed) == QByteArray("AIza-test-key"));
}

static void testSpell(const QString &dataDir) {
  const QSet<QString> dict = {QStringLiteral("কাল"), QStringLiteral("দিন"), QStringLiteral("বাড়ি"), QStringLiteral("ভালো"), QStringLiteral("কালি")};
  auto known = [&](const QString &w) { return dict.contains(w); };
  CHECK(SpellSuggest::corrections(QStringLiteral("দীন"), known).contains(QStringLiteral("দিন")));  // ী -> ি
  CHECK(SpellSuggest::corrections(QStringLiteral("ভাল"), known).contains(QStringLiteral("ভালো")));  // insertion
  CHECK(SpellSuggest::corrections(QStringLiteral("কালল"), known).contains(QStringLiteral("কাল")));  // deletion
  CHECK(SpellSuggest::corrections(QStringLiteral("দিন"), known).size() <= 3);
  CHECK(!SpellSuggest::corrections(QStringLiteral("দিন"), known).contains(QStringLiteral("দিন")));
  CHECK(SpellSuggest::isCheckable(QStringLiteral("বাংলা")));
  CHECK(!SpellSuggest::isCheckable(QStringLiteral("১২৩")));
  CHECK(!SpellSuggest::isCheckable(QStringLiteral("ami")));
  if (qEnvironmentVariableIntValue("MATRAKI_PERF") == 1) {
    /* worst case (no hit) on a real-size set stays far below a key press */
    QSet<QString> big;
    QFile f(QDir(dataDir).filePath(QStringLiteral("dictionary.json")));
    if (f.open(QIODevice::ReadOnly)) {
      const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
      for (auto it = o.begin(); it != o.end(); ++it)
        for (const QJsonValue &v : it.value().toArray()) big.insert(v.toString());
    }
    QElapsedTimer t;
    t.start();
    SpellSuggest::corrections(QStringLiteral("ক্ষযক্ষতিরর"), [&](const QString &w) { return big.contains(w); });
    std::printf("  corrections() on %d words: %lld ms\n", int(big.size()), t.elapsed());
    CHECK(t.elapsed() < 30);
  }
}

int main(int argc, char **argv) {
  QCoreApplication app(argc, argv);
  const QString dataDir = argc > 1 ? QString::fromLocal8Bit(argv[1]) : QStringLiteral("data");
  const QString fixtures = argc > 2 ? QString::fromLocal8Bit(argv[2]) : QStringLiteral("fixtures");
  QTemporaryDir tmp;
  testRecency(tmp.path());
  testSentences(tmp.path());
  testSpeechMap(tmp.path());
  testBackup(tmp.path());
  testLayouts(dataDir);
  testOnline(fixtures);
  testSpell(dataDir);
  if (failures) {
    std::fprintf(stderr, "%d check(s) failed\n", failures);
    return 1;
  }
  std::printf("smart-features: all checks passed\n");
  return 0;
}
