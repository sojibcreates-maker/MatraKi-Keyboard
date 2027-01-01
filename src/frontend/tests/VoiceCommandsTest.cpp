/* Unit test for VoiceCommands (build with -DMATRAKI_BUILD_TESTS=ON). */
#include "../VoiceCommands.h"
#include <cstdio>

static int failures = 0;
static void expect(const char *name, const QVector<VoiceAction> &got, const QVector<VoiceAction> &want) {
  /* Element by element: QVector::operator== of Qt 5.15.2 does not compile
     with MSVC 14.5x (stdext::make_checked_array_iterator is gone). */
  bool same = got.size() == want.size();
  for (int i = 0; same && i < got.size(); ++i) same = got.at(i) == want.at(i);
  if (same) { std::printf("PASS %s\n", name); return; }
  ++failures;
  std::printf("FAIL %s: got", name);
  for (const auto &a : got) std::printf(" [%d '%s']", a.kind, a.text.toUtf8().constData());
  std::printf("\n");
}
static VoiceAction T(const char *s) { return {VoiceAction::Text, QString::fromUtf8(s)}; }
static VoiceAction P(const char *s) { return {VoiceAction::Punctuation, QString::fromUtf8(s)}; }
static VoiceAction NL() { return {VoiceAction::NewLine, QStringLiteral("\n")}; }
static VoiceAction DEL() { return {VoiceAction::DeleteLast, QString()}; }

int main() {
  using VoiceCommands::parse;
  const QString bn = QStringLiteral("bn-BD"), en = QStringLiteral("en-US");
  expect("bn plain", parse(QString::fromUtf8("আমি ভালো আছি"), bn), {T("আমি ভালো আছি")});
  expect("bn whole dari", parse(QString::fromUtf8("দাঁড়ি"), bn), {P("।")});
  expect("bn dari no chandrabindu", parse(QString::fromUtf8("দাড়ি"), bn), {P("।")});
  expect("bn trailing dari", parse(QString::fromUtf8("আমি ভালো আছি দাঁড়ি"), bn), {T("আমি ভালো আছি"), P("।")});
  expect("bn trailing comma", parse(QString::fromUtf8("হ্যালো কমা"), bn), {T("হ্যালো"), P(",")});
  expect("bn question", parse(QString::fromUtf8("কেমন আছেন প্রশ্নবোধক"), bn), {T("কেমন আছেন"), P("?")});
  expect("bn newline", parse(QString::fromUtf8("নতুন লাইন"), bn), {NL()});
  expect("bn dari + newline", parse(QString::fromUtf8("ধন্যবাদ দাঁড়ি নতুন লাইন"), bn), {T("ধন্যবাদ"), P("।"), NL()});
  expect("bn delete", parse(QString::fromUtf8("মুছে ফেলো"), bn), {DEL()});
  expect("bn delete not trailing", parse(QString::fromUtf8("সব মুছে ফেলো"), bn), {T("সব মুছে ফেলো")});
  expect("bn word inside kept", parse(QString::fromUtf8("কমা দিয়ে লিখুন"), bn), {T("কমা দিয়ে লিখুন")});
  expect("en full stop", parse(QStringLiteral("hello world full stop"), en), {T("hello world"), P(".")});
  expect("en Full Stop case", parse(QStringLiteral("Full stop"), en), {P(".")});
  expect("en full stop in bn mode", parse(QStringLiteral("full stop"), bn), {P("।")});
  expect("en comma", parse(QStringLiteral("yes comma"), en), {T("yes"), P(",")});
  expect("en question", parse(QStringLiteral("how are you question mark"), en), {T("how are you"), P("?")});
  expect("en new line", parse(QStringLiteral("New line"), en), {NL()});
  expect("en delete", parse(QStringLiteral("delete that"), en), {DEL()});
  expect("en delete trailing ignored", parse(QStringLiteral("please delete that"), en), {T("please delete that")});
  expect("en period word inside", parse(QStringLiteral("the period of time"), en), {T("the period of time")});
  expect("empty", parse(QStringLiteral("   "), en), {});
  /* 1.7.0 offline engine output carries its own punctuation. */
  expect("offline trailing dari", parse(QString::fromUtf8("আমি ভালো আছি, দাঁড়ি।"), bn), {T("আমি ভালো আছি"), P("।")});
  expect("offline whole dari", parse(QString::fromUtf8("দাঁড়ি।"), bn), {P("।")});
  expect("offline newline", parse(QString::fromUtf8("ধন্যবাদ। নতুন লাইন।"), bn), {T("ধন্যবাদ।"), NL()});
  expect("offline plain keeps dari", parse(QString::fromUtf8("আমি ভালো আছি।"), bn), {T("আমি ভালো আছি।")});
  if (VoiceCommands::backspaceCount(QString::fromUtf8("আমি 😀\n")) != 6) { ++failures; std::printf("FAIL backspaceCount\n"); }
  else std::printf("PASS backspaceCount\n");
  std::printf(failures ? "%d FAILED\n" : "ALL PASSED\n", failures);
  return failures ? 1 : 0;
}
