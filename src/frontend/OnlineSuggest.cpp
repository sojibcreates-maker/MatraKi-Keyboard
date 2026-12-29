/*
 *  MatraKi Keyboard — optional online suggestions (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "OnlineSuggest.h"

#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QRegularExpression>
#include <QTimer>
#include <QUrlQuery>

#include "VoiceSettings.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <wincrypt.h>
#endif

/* ------------------------------------------------------------------ */
/*  Settings                                                           */
/* ------------------------------------------------------------------ */

namespace OnlineSettings {
namespace {
QSettings &s() { return VoiceSettings::store(); }
}
bool googleEnabled() { return s().value(QStringLiteral("online/google"), false).toBool(); }
void setGoogleEnabled(bool on) { s().setValue(QStringLiteral("online/google"), on); }
bool geminiEnabled() { return s().value(QStringLiteral("online/gemini"), false).toBool(); }
void setGeminiEnabled(bool on) { s().setValue(QStringLiteral("online/gemini"), on); }
QString geminiKey() {
  const QByteArray sealed = QByteArray::fromBase64(s().value(QStringLiteral("online/geminiKey")).toByteArray());
  if (sealed.isEmpty()) return QString();
  return QString::fromUtf8(SecretStore::unprotect(sealed));
}
void setGeminiKey(const QString &key) {
  const QString k = key.trimmed();
  if (k.isEmpty()) {
    s().remove(QStringLiteral("online/geminiKey"));
    return;
  }
  s().setValue(QStringLiteral("online/geminiKey"), QString::fromLatin1(SecretStore::protect(k.toUtf8()).toBase64()));
}
QString geminiModel() {
  const QString m = s().value(QStringLiteral("online/geminiModel")).toString().trimmed();
  return m.isEmpty() ? QStringLiteral("gemini-2.5-flash") : m;
}
void setGeminiModel(const QString &model) { s().setValue(QStringLiteral("online/geminiModel"), model.trimmed()); }
bool recentSentences() { return s().value(QStringLiteral("smart/recentSentences"), true).toBool(); }
void setRecentSentences(bool on) { s().setValue(QStringLiteral("smart/recentSentences"), on); }
}  // namespace OnlineSettings

/* ------------------------------------------------------------------ */
/*  Secret store                                                       */
/* ------------------------------------------------------------------ */

namespace SecretStore {
namespace {
QByteArray xorMask(const QByteArray &in) {
  static const QByteArray pad = QByteArrayLiteral("MatraKi-Keyboard/obfuscation-only;not-encryption");
  QByteArray out = in;
  for (int i = 0; i < out.size(); ++i) out[i] = char(out[i] ^ pad[i % pad.size()] ^ char(0x5A + i));
  return out;
}
}  // namespace

QByteArray protect(const QByteArray &plain) {
#ifdef _WIN32
  DATA_BLOB in{DWORD(plain.size()), reinterpret_cast<BYTE *>(const_cast<char *>(plain.constData()))};
  DATA_BLOB out{};
  if (CryptProtectData(&in, L"MatraKi Gemini key", nullptr, nullptr, nullptr, CRYPTPROTECT_UI_FORBIDDEN, &out)) {
    QByteArray r = QByteArrayLiteral("D1") + QByteArray(reinterpret_cast<const char *>(out.pbData), int(out.cbData));
    LocalFree(out.pbData);
    return r;
  }
#endif
  return QByteArrayLiteral("X1") + xorMask(plain);
}

QByteArray unprotect(const QByteArray &sealed) {
  if (sealed.startsWith("X1")) return xorMask(sealed.mid(2));
#ifdef _WIN32
  if (sealed.startsWith("D1")) {
    const QByteArray body = sealed.mid(2);
    DATA_BLOB in{DWORD(body.size()), reinterpret_cast<BYTE *>(const_cast<char *>(body.constData()))};
    DATA_BLOB out{};
    if (CryptUnprotectData(&in, nullptr, nullptr, nullptr, nullptr, CRYPTPROTECT_UI_FORBIDDEN, &out)) {
      QByteArray r(reinterpret_cast<const char *>(out.pbData), int(out.cbData));
      SecureZeroMemory(out.pbData, out.cbData);
      LocalFree(out.pbData);
      return r;
    }
  }
#endif
  return QByteArray();
}
}  // namespace SecretStore

/* ------------------------------------------------------------------ */
/*  Request / response helpers                                         */
/* ------------------------------------------------------------------ */

namespace OnlineParse {

bool isSendableWord(const QString &raw) {
  if (raw.size() < 2 || raw.size() > 40) return false;
  for (const QChar c : raw) {
    const ushort u = c.unicode();
    const bool ok = (u >= 'a' && u <= 'z') || (u >= 'A' && u <= 'Z') || u == '\'' || u == '-';
    if (!ok) return false;
  }
  return true;
}

QUrl googleUrl(const QString &word, int num) {
  QUrl url(QStringLiteral("https://inputtools.google.com/request"));
  QUrlQuery q;
  q.addQueryItem(QStringLiteral("text"), word);
  q.addQueryItem(QStringLiteral("itc"), QStringLiteral("bn-t-i0-und"));
  q.addQueryItem(QStringLiteral("num"), QString::number(num));
  q.addQueryItem(QStringLiteral("cp"), QStringLiteral("0"));
  q.addQueryItem(QStringLiteral("cs"), QStringLiteral("1"));
  q.addQueryItem(QStringLiteral("ie"), QStringLiteral("utf-8"));
  q.addQueryItem(QStringLiteral("oe"), QStringLiteral("utf-8"));
  q.addQueryItem(QStringLiteral("app"), QStringLiteral("matraki"));
  url.setQuery(q);
  return url;
}

QStringList parseGoogle(const QByteArray &json) {
  QStringList out;
  const QJsonArray root = QJsonDocument::fromJson(json).array();
  if (root.size() < 2 || root.at(0).toString() != QLatin1String("SUCCESS")) return out;
  const QJsonArray groups = root.at(1).toArray();
  if (groups.isEmpty()) return out;
  const QJsonArray first = groups.at(0).toArray();
  if (first.size() < 2) return out;
  for (const QJsonValue &v : first.at(1).toArray()) {
    const QString s = v.toString().trimmed();
    if (!s.isEmpty() && !out.contains(s) && s.size() <= 60) out << s;
  }
  return out;
}

QByteArray geminiBody(const QString &prompt, int maxTokens, double temperature, bool noThinking) {
  QJsonObject part;
  part.insert(QStringLiteral("text"), prompt);
  QJsonObject content;
  content.insert(QStringLiteral("role"), QStringLiteral("user"));
  content.insert(QStringLiteral("parts"), QJsonArray{part});
  QJsonObject gen;
  gen.insert(QStringLiteral("temperature"), temperature);
  gen.insert(QStringLiteral("maxOutputTokens"), maxTokens);
  if (noThinking) {
    QJsonObject think;
    think.insert(QStringLiteral("thinkingBudget"), 0);
    gen.insert(QStringLiteral("thinkingConfig"), think);
  }
  QJsonObject root;
  root.insert(QStringLiteral("contents"), QJsonArray{content});
  root.insert(QStringLiteral("generationConfig"), gen);
  return QJsonDocument(root).toJson(QJsonDocument::Compact);
}

QUrl geminiUrl(const QString &model) {
  QString m = model.trimmed();
  static const QRegularExpression safe(QStringLiteral("^[A-Za-z0-9._-]{1,64}$"));
  if (!safe.match(m).hasMatch()) m = QStringLiteral("gemini-2.5-flash");
  return QUrl(QStringLiteral("https://generativelanguage.googleapis.com/v1beta/models/%1:generateContent").arg(m));
}

QString parseGemini(const QByteArray &json, QString *error) {
  const QJsonObject root = QJsonDocument::fromJson(json).object();
  if (root.contains(QStringLiteral("error"))) {
    if (error) *error = root.value(QStringLiteral("error")).toObject().value(QStringLiteral("message")).toString();
    return QString();
  }
  const QJsonArray cands = root.value(QStringLiteral("candidates")).toArray();
  if (cands.isEmpty()) {
    if (error) {
      const QString block = root.value(QStringLiteral("promptFeedback")).toObject().value(QStringLiteral("blockReason")).toString();
      *error = block.isEmpty() ? QStringLiteral("no answer") : QStringLiteral("blocked: ") + block;
    }
    return QString();
  }
  QString text;
  for (const QJsonValue &p : cands.at(0).toObject().value(QStringLiteral("content")).toObject().value(QStringLiteral("parts")).toArray()) {
    const QJsonObject po = p.toObject();
    if (po.value(QStringLiteral("thought")).toBool()) continue;
    text += po.value(QStringLiteral("text")).toString();
  }
  if (text.trimmed().isEmpty() && error) *error = QStringLiteral("empty answer");
  return text.trimmed();
}

QStringList splitLines(const QString &text, int max) {
  QStringList out;
  static const QRegularExpression lead(QStringLiteral("^\\s*(?:[-*•·]|\\d+[.)]|[০-৯]+[.)])\\s*"));
  for (QString line : text.split(QLatin1Char('\n'))) {
    line.remove(lead);
    line = line.trimmed();
    while (!line.isEmpty() && (line.startsWith(QLatin1Char('"')) || line.startsWith(QChar(0x201C)) || line.startsWith(QLatin1Char('\''))))
      line.remove(0, 1);
    while (!line.isEmpty() && (line.endsWith(QLatin1Char('"')) || line.endsWith(QChar(0x201D)) || line.endsWith(QLatin1Char('\''))))
      line.chop(1);
    line = line.trimmed();
    if (line.isEmpty() || line.size() > 80 || out.contains(line)) continue;
    out << line;
    if (out.size() >= max) break;
  }
  return out;
}

QString nextWordsPrompt(const QString &sentenceSoFar) {
  return QStringLiteral(
             "You are a Bangla keyboard. Suggest 3 different short continuations (1-3 words each) "
             "for the unfinished Bangla text below. Answer with exactly 3 lines, Bangla script only, "
             "no numbering, no quotes, no explanation.\n\nText: %1")
      .arg(sentenceSoFar.left(400));
}

QString rewritePrompt(const QString &text) {
  return QStringLiteral(
             "Fix the spelling, grammar and punctuation of the text below without changing its meaning, "
             "language or tone. Keep Bangla as Bangla and English as English. Answer with the corrected text "
             "only.\n\n%1")
      .arg(text.left(4000));
}

}  // namespace OnlineParse

/* ------------------------------------------------------------------ */
/*  Client                                                             */
/* ------------------------------------------------------------------ */

OnlineSuggest &OnlineSuggest::instance() {
  static OnlineSuggest *inst = new OnlineSuggest();
  return *inst;
}

OnlineSuggest::OnlineSuggest(QObject *parent) : QObject(parent) {}

QNetworkAccessManager *OnlineSuggest::nam() {
  if (!nam_) nam_ = new QNetworkAccessManager(this);
  return nam_;
}

void OnlineSuggest::google(const QString &word, ListCallback done) {
  if (!OnlineSettings::googleEnabled() || !OnlineParse::isSendableWord(word)) return;
  const QString key = word.toLower();
  if (QStringList *hit = googleCache_.object(key)) {
    done(*hit);
    return;
  }
  /* Only the newest word matters: an older request still in flight is
     dropped (typing is faster than the network). */
  if (googleReply_) googleReply_->abort();
  QNetworkRequest req(OnlineParse::googleUrl(word));
  req.setHeader(QNetworkRequest::UserAgentHeader, QStringLiteral("MatraKi-Keyboard/" PROJECT_VERSION));
  req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
  QNetworkReply *r = nam()->get(req);
  googleReply_ = r;
  QTimer::singleShot(googleTimeoutMs_, r, [r]() {
    if (r->isRunning()) r->abort();
  });
  connect(r, &QNetworkReply::finished, this, [this, r, key, done]() {
    r->deleteLater();
    if (r->error() != QNetworkReply::NoError) return;
    const QStringList list = OnlineParse::parseGoogle(r->readAll());
    googleCache_.insert(key, new QStringList(list));
    if (!list.isEmpty()) done(list);
  });
}

void OnlineSuggest::geminiCall(const QString &key, const QString &model, const QString &prompt, int timeoutMs,
                               int maxTokens, TextCallback done) {
  if (key.isEmpty()) {
    done(false, QString(), QStringLiteral("API key নেই"));
    return;
  }
  QNetworkRequest req(OnlineParse::geminiUrl(model));
  req.setHeader(QNetworkRequest::ContentTypeHeader, QStringLiteral("application/json"));
  req.setRawHeader("x-goog-api-key", key.toUtf8());
  req.setHeader(QNetworkRequest::UserAgentHeader, QStringLiteral("MatraKi-Keyboard/" PROJECT_VERSION));
  QNetworkReply *r = nam()->post(
      req, OnlineParse::geminiBody(prompt, maxTokens, 0.3, model.contains(QLatin1String("flash"), Qt::CaseInsensitive)));
  QTimer::singleShot(timeoutMs, r, [r]() {
    if (r->isRunning()) r->abort();
  });
  connect(r, &QNetworkReply::finished, this, [r, done]() {
    r->deleteLater();
    const QByteArray body = r->readAll();
    QString err;
    const QString text = OnlineParse::parseGemini(body, &err);
    if (r->error() == QNetworkReply::OperationCanceledError) err = QStringLiteral("সময় শেষ (timeout)");
    else if (err.isEmpty() && r->error() != QNetworkReply::NoError) err = r->errorString();
    done(!text.isEmpty(), text, err);
  });
}

void OnlineSuggest::geminiNext(const QString &sentence, ListCallback done) {
  if (!OnlineSettings::geminiEnabled()) return;
  const QString s = sentence.simplified();
  if (s.isEmpty()) return;
  if (QStringList *hit = geminiCache_.object(s)) {
    done(*hit);
    return;
  }
  if (geminiReply_) geminiReply_->abort();
  geminiCall(OnlineSettings::geminiKey(), OnlineSettings::geminiModel(), OnlineParse::nextWordsPrompt(s), 4000, 160,
             [this, s, done](bool ok, const QString &text, const QString &) {
               if (!ok) return;
               const QStringList list = OnlineParse::splitLines(text, 3);
               geminiCache_.insert(s, new QStringList(list));
               if (!list.isEmpty()) done(list);
             });
}

void OnlineSuggest::geminiRewrite(const QString &text, TextCallback done) {
  if (!OnlineSettings::geminiEnabled()) {
    done(false, QString(), QStringLiteral("Gemini বন্ধ — সেটিংসে চালু করুন"));
    return;
  }
  geminiCall(OnlineSettings::geminiKey(), OnlineSettings::geminiModel(), OnlineParse::rewritePrompt(text), 20000,
             4096, done);
}

void OnlineSuggest::geminiTest(const QString &key, const QString &model, TextCallback done) {
  geminiCall(key.trimmed(), model, QStringLiteral("Reply with the single Bangla word: ঠিক"), 15000, 32, done);
}
