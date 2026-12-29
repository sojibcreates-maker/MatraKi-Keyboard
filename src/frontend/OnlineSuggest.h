/*
 *  MatraKi Keyboard — optional online suggestions (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Both services are OFF by default and only used after the user turned
 *  them on in Settings (with a privacy note):
 *   - Google Input Tools (inputtools.google.com): the Banglish word being
 *     typed is sent, Bangla spellings come back and are added under
 *     MatraKi's own suggestions.
 *   - Google Gemini with the user's own API key: next words / the end of
 *     the sentence, and "fix / rewrite" of the selected text.
 *  Requests are asynchronous with a short timeout and a cache, never block
 *  typing and are never made for a password field. The pure request /
 *  response helpers are unit-tested on Linux with fixtures (no network).
 */

#ifndef MATRAKI_ONLINE_SUGGEST_H
#define MATRAKI_ONLINE_SUGGEST_H

#include <QByteArray>
#include <QCache>
#include <QHash>
#include <QObject>
#include <QPointer>
#include <QString>
#include <QStringList>
#include <QUrl>
#include <functional>

class QNetworkAccessManager;
class QNetworkReply;

namespace OnlineSettings {
bool googleEnabled();
void setGoogleEnabled(bool on);
bool geminiEnabled();
void setGeminiEnabled(bool on);
/* The key, decrypted (Windows DPAPI for the current user; elsewhere a
   reversible obfuscation). Empty when none. */
QString geminiKey();
void setGeminiKey(const QString &key);
QString geminiModel();
void setGeminiModel(const QString &model);
/* 1.6.0: remember recent sentences (local, on by default). */
bool recentSentences();
void setRecentSentences(bool on);
}  // namespace OnlineSettings

namespace SecretStore {
QByteArray protect(const QByteArray &plain);
QByteArray unprotect(const QByteArray &sealed);
}  // namespace SecretStore

namespace OnlineParse {
/* Only ASCII letters, apostrophe and '-' are sent (a Banglish word). */
bool isSendableWord(const QString &raw);
QUrl googleUrl(const QString &word, int num = 5);
/* ["SUCCESS",[["ami",["আমি",…],…]]] -> the suggestions (empty on error). */
QStringList parseGoogle(const QByteArray &json);

/* @noThinking: thinkingBudget 0 (Flash models; faster). */
QByteArray geminiBody(const QString &prompt, int maxTokens = 160, double temperature = 0.3, bool noThinking = true);
QUrl geminiUrl(const QString &model);
/* candidates[0].content.parts[*].text joined; empty when blocked / error
   (@error gets the API's message). */
QString parseGemini(const QByteArray &json, QString *error = nullptr);
/* One suggestion per line, bullets / numbering / quotes removed, at most
   @max, duplicates dropped. */
QStringList splitLines(const QString &text, int max = 3);

QString nextWordsPrompt(const QString &sentenceSoFar);
QString rewritePrompt(const QString &text);
}  // namespace OnlineParse

class OnlineSuggest : public QObject {
  Q_OBJECT
public:
  static OnlineSuggest &instance();

  using ListCallback = std::function<void(const QStringList &)>;
  using TextCallback = std::function<void(bool ok, const QString &text, const QString &error)>;

  /* Google Input Tools for @word; @done runs on the GUI thread (from the
     cache at once). Nothing happens when switched off. */
  void google(const QString &word, ListCallback done);
  /* Gemini next-word suggestions for the sentence typed so far. */
  void geminiNext(const QString &sentence, ListCallback done);
  /* Gemini: fix spelling / grammar of @text (selected-text tool). */
  void geminiRewrite(const QString &text, TextCallback done);
  /* Settings "test" button. */
  void geminiTest(const QString &key, const QString &model, TextCallback done);

  int timeoutMs() const { return googleTimeoutMs_; }

private:
  explicit OnlineSuggest(QObject *parent = nullptr);
  QNetworkAccessManager *nam();
  void geminiCall(const QString &key, const QString &model, const QString &prompt, int timeoutMs, int maxTokens,
                  TextCallback done);

  QNetworkAccessManager *nam_ = nullptr;
  QCache<QString, QStringList> googleCache_{600};
  QCache<QString, QStringList> geminiCache_{100};
  QPointer<QNetworkReply> googleReply_;
  QPointer<QNetworkReply> geminiReply_;
  int googleTimeoutMs_ = 1200;
};

#endif  // MATRAKI_ONLINE_SUGGEST_H
