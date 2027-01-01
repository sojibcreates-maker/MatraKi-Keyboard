/* 1.7.0 offline voice typing test (build with -DMATRAKI_BUILD_TESTS=ON).
 *
 *   offline-asr-test <model dir> <fixtures/asr dir> [max WER %, default 35]
 *
 * 1. downloads the pinned Bangla tinyasr model + Silero VAD into <model dir>
 *    with the app's own OfflineAsrDownloader (size + SHA-256 check, gunzip);
 * 2. checks OfflineAsrModel::isInstalled() and that a second start() is a
 *    no-op;
 * 3. streams each FLEURS clip in refs.tsv through OfflineAsrEngine (the
 *    app's recognizer thread) in 100 ms pieces + 1 s of silence, exactly as
 *    VoiceRecognizer does, and prints the transcript, WER and CER;
 * 4. checks the text tidy-up and the gzip error path.
 * Exit code 0 = all checks passed.
 */
#include "../OfflineAsr.h"

#include <QCoreApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QFile>
#include <QFileInfo>
#include <QRegularExpression>
#include <QStringList>
#include <QTimer>
#include <QVector>

#include <cstdio>

extern "C" int matraki_asr_gunzip(const char *src, const char *dst, char *err, size_t err_len);

static int failures = 0;
static void check(bool ok, const char *what) {
  std::printf("%s %s\n", ok ? "PASS" : "FAIL", what);
  std::fflush(stdout);
  if (!ok) ++failures;
}

static QStringList words(const QString &s) {
  QString t = s.normalized(QString::NormalizationForm_C);
  t.remove(QChar(0x200C));
  t.remove(QChar(0x200D));
  static const QRegularExpression punct(QStringLiteral("[\u0964,.?!;:\"'\u201C\u201D\u2018\u2019()\\-\u2013\u2014]"));
  t.replace(punct, QStringLiteral(" "));
  return t.split(QLatin1Char(' '), Qt::SkipEmptyParts);
}

template <typename T>
static int editDistance(const QVector<T> &a, const QVector<T> &b) {
  QVector<int> d(b.size() + 1);
  for (int j = 0; j <= b.size(); ++j) d[j] = j;
  for (int i = 1; i <= a.size(); ++i) {
    int prev = d[0];
    d[0] = i;
    for (int j = 1; j <= b.size(); ++j) {
      const int cur = d[j];
      d[j] = qMin(qMin(d[j] + 1, d[j - 1] + 1), prev + (a[i - 1] == b[j - 1] ? 0 : 1));
      prev = cur;
    }
  }
  return d[b.size()];
}

static QVector<float> readWav16kMono(const QString &path) {
  QFile f(path);
  QVector<float> out;
  if (!f.open(QIODevice::ReadOnly)) return out;
  const QByteArray d = f.readAll();
  int p = 12;
  while (p + 8 <= d.size()) {
    const QByteArray id = d.mid(p, 4);
    const quint32 size = quint32(uchar(d[p + 4])) | quint32(uchar(d[p + 5])) << 8 | quint32(uchar(d[p + 6])) << 16 |
                         quint32(uchar(d[p + 7])) << 24;
    if (id == "data") {
      const int n = int(qMin<qint64>(size, d.size() - p - 8) / 2);
      out.reserve(n);
      const uchar *s = reinterpret_cast<const uchar *>(d.constData() + p + 8);
      for (int i = 0; i < n; ++i) out.append(float(qint16(s[2 * i] | (s[2 * i + 1] << 8))) / 32768.0f);
      break;
    }
    p += 8 + int(size) + int(size & 1);
  }
  return out;
}

int main(int argc, char **argv) {
  QCoreApplication app(argc, argv);
  if (argc < 3) {
    std::printf("usage: offline-asr-test <model dir> <fixtures/asr dir> [max WER %%]\n");
    return 2;
  }
  const QString modelDir = QDir(QString::fromLocal8Bit(argv[1])).absolutePath();
  const QString fixtures = QString::fromLocal8Bit(argv[2]);
  const double maxWer = argc > 3 ? QString::fromLocal8Bit(argv[3]).toDouble() : 35.0;
  qputenv("MATRAKI_ASR_DIR", modelDir.toUtf8());

  /* --- tidy-up + gzip error path (no network) */
  check(OfflineAsrEngine::tidy(QString::fromUtf8("বলে।.")) == QString::fromUtf8("বলে।"), "tidy: dari + full stop");
  check(OfflineAsrEngine::tidy(QString::fromUtf8("আমি ভালো আছি ।")) == QString::fromUtf8("আমি ভালো আছি।"),
        "tidy: space before dari");
  check(OfflineAsrEngine::joinWords(QStringLiteral("[{\"type\":\"commit\",\"words\":[{\"text\":\"আমি\"},{\"text\":\"ভালো\"}]},"
                                                    "{\"type\":\"partial\",\"open\":[{\"text\":\"আছি\"}],\"tail\":[]}]"),
                                    QStringLiteral("commit")) == QString::fromUtf8("আমি ভালো"),
        "joinWords: commit");
  check(OfflineAsrEngine::joinWords(QStringLiteral("[{\"type\":\"partial\",\"open\":[{\"text\":\"আছি\"}],"
                                                    "\"tail\":[{\"text\":\"কেমন\"}]}]"),
                                    QStringLiteral("partial")) == QString::fromUtf8("আছি কেমন"),
        "joinWords: partial open + tail");
  {
    QDir().mkpath(modelDir);
    const QString bogus = modelDir + QStringLiteral("/not-gzip.bin");
    QFile b(bogus);
    b.open(QIODevice::WriteOnly);
    b.write("hello, not a gzip file at all........");
    b.close();
    char err[256] = {0};
    const int r = matraki_asr_gunzip(bogus.toUtf8().constData(), (bogus + QStringLiteral(".out")).toUtf8().constData(),
                                     err, sizeof err);
    check(r == 0 && err[0] != 0, "gunzip rejects a non-gzip file");
    QFile::remove(bogus);
  }

  /* --- download with the app's downloader */
  QElapsedTimer t;
  t.start();
  {
    OfflineAsrDownloader &dl = OfflineAsrDownloader::instance();
    QEventLoop loop;
    bool ok = false;
    QString error;
    int lastPct = -1;
    QObject::connect(&dl, &OfflineAsrDownloader::progress, [&](qint64 r, qint64 total) {
      const int pct = total > 0 ? int(r * 100 / total) : 0;
      if (pct / 25 != lastPct / 25) std::printf("  download %d%%\n", pct);
      lastPct = pct;
    });
    QObject::connect(&dl, &OfflineAsrDownloader::finished, [&](bool o, const QString &e) {
      ok = o;
      error = e;
      loop.quit();
    });
    QTimer::singleShot(0, &dl, &OfflineAsrDownloader::start);
    QTimer::singleShot(10 * 60 * 1000, &loop, &QEventLoop::quit);
    loop.exec();
    std::printf("download: %s in %.1f s %s\n", ok ? "ok" : "FAILED", t.elapsed() / 1000.0, error.toUtf8().constData());
    check(ok, "model download (size + SHA-256 + gunzip)");
    check(OfflineAsrModel::isInstalled(), "model installed");
    std::printf("  %s = %lld bytes, %s = %lld bytes\n", OfflineAsrModel::modelPath().toUtf8().constData(),
                QFileInfo(OfflineAsrModel::modelPath()).size(), OfflineAsrModel::vadPath().toUtf8().constData(),
                QFileInfo(OfflineAsrModel::vadPath()).size());
    bool again = false;
    QObject::connect(&dl, &OfflineAsrDownloader::finished, [&](bool o, const QString &) { again = o; });
    dl.start();  // already installed: finishes at once
    check(again && !dl.isRunning(), "second download start is a no-op");
    check(OfflineAsrChoice::resolve(QStringLiteral("auto"), QStringLiteral("bn-BD")) == OfflineAsrChoice::Offline,
          "auto + Bangla + model = offline");
    check(OfflineAsrChoice::resolve(QStringLiteral("auto"), QStringLiteral("en-US")) == OfflineAsrChoice::Online,
          "auto + English = online");
    check(OfflineAsrChoice::resolve(QStringLiteral("online"), QStringLiteral("bn-BD")) == OfflineAsrChoice::Online,
          "online setting = online");
    check(OfflineAsrChoice::resolve(QStringLiteral("offline"), QStringLiteral("en-US")) ==
              OfflineAsrChoice::OfflineUnsupportedLanguage,
          "offline + English = unsupported");
  }
  if (!OfflineAsrModel::isInstalled()) {
    std::printf("RESULT: %d failure(s)\n", failures);
    return 1;
  }

  /* --- recognition, the way VoiceRecognizer streams it */
  OfflineAsrEngine &asr = OfflineAsrEngine::instance();
  bool loadOk = false;
  QObject::connect(&asr, &OfflineAsrEngine::modelLoaded, [&](bool ok, const QString &e) {
    loadOk = ok;
    std::printf("model load: %s %s\n", ok ? "ok" : "FAILED", e.toUtf8().constData());
  });

  QFile refs(fixtures + QStringLiteral("/refs.tsv"));
  check(refs.open(QIODevice::ReadOnly | QIODevice::Text), "refs.tsv readable");
  int totalErr = 0, totalWords = 0, totalCharErr = 0, totalChars = 0, clips = 0;
  double audioSec = 0, wallSec = 0;
  while (!refs.atEnd()) {
    const QStringList parts = QString::fromUtf8(refs.readLine()).trimmed().split(QLatin1Char('\t'));
    if (parts.size() < 2) continue;
    QVector<float> pcm = readWav16kMono(fixtures + QLatin1Char('/') + parts[0]);
    check(!pcm.isEmpty(), "fixture wav readable");
    if (pcm.isEmpty()) continue;
    audioSec += pcm.size() / 16000.0;
    pcm += QVector<float>(16000, 0.0f);  // 1 s of silence, as after speaking

    QString text;
    int partials = 0;
    QEventLoop loop;
    const int id = asr.begin(QStringLiteral("bn-BD"));
    auto c1 = QObject::connect(&asr, &OfflineAsrEngine::committed, [&](int s, const QString &w) {
      if (s != id) return;
      if (!text.isEmpty()) text += QLatin1Char(' ');
      text += w;
    });
    auto c2 = QObject::connect(&asr, &OfflineAsrEngine::partial, [&](int s, const QString &) {
      if (s == id) ++partials;
    });
    auto c3 = QObject::connect(&asr, &OfflineAsrEngine::finished, [&](int s) {
      if (s == id) loop.quit();
    });
    auto c4 = QObject::connect(&asr, &OfflineAsrEngine::failed, [&](int s, const QString &e) {
      if (s != id) return;
      std::printf("session failed: %s\n", e.toUtf8().constData());
      loop.quit();
    });
    QElapsedTimer w;
    w.start();
    for (int o = 0; o < pcm.size(); o += 1600) asr.push(id, pcm.mid(o, 1600));
    asr.finish(id);
    QTimer::singleShot(5 * 60 * 1000, &loop, &QEventLoop::quit);
    loop.exec();
    wallSec += w.elapsed() / 1000.0;
    QObject::disconnect(c1);
    QObject::disconnect(c2);
    QObject::disconnect(c3);
    QObject::disconnect(c4);

    const QStringList r = words(parts[1]), h = words(text);
    const QVector<QString> rv(r.begin(), r.end()), hv(h.begin(), h.end());
    const int e = editDistance(rv, hv);
    const QString rc = r.join(QString()), hc = h.join(QString());
    const QVector<QChar> rcv(rc.begin(), rc.end()), hcv(hc.begin(), hc.end());
    const int ce = editDistance(rcv, hcv);
    totalErr += e;
    totalWords += r.size();
    totalCharErr += ce;
    totalChars += rc.size();
    ++clips;
    std::printf("\n%s\n  REF: %s\n  HYP: %s\n  WER %d/%d = %.1f%%, CER %.1f%%, %d live partial updates, %.2f s\n",
                parts[0].toUtf8().constData(), parts[1].toUtf8().constData(), text.toUtf8().constData(), e,
                int(r.size()), r.isEmpty() ? 0.0 : 100.0 * e / r.size(), rc.isEmpty() ? 0.0 : 100.0 * ce / rc.size(),
                partials, w.elapsed() / 1000.0);
    check(!text.isEmpty(), "transcript not empty");
    check(partials > 0, "live partial text while speaking");
    check(!text.contains(QString::fromUtf8("।.")), "no doubled sentence end");
  }
  check(loadOk, "tinyasr model loaded");
  check(clips > 0, "at least one clip");
  const double wer = totalWords ? 100.0 * totalErr / totalWords : 100.0;
  std::printf("\nTOTAL: %d clips, %.1f s audio, WER %d/%d = %.1f%%, CER %.1f%%, recognition %.1f s (%.2fx real time)\n",
              clips, audioSec, totalErr, totalWords, wer, totalChars ? 100.0 * totalCharErr / totalChars : 100.0, wallSec,
              audioSec > 0 ? wallSec / audioSec : 0.0);
  check(wer <= maxWer, "WER under the limit");

  /* --- delete */
  check(OfflineAsrModel::remove() && !OfflineAsrModel::isInstalled(), "model delete («মডেল মুছুন»)");

  std::printf("RESULT: %d failure(s)\n", failures);
  return failures ? 1 : 0;
}
