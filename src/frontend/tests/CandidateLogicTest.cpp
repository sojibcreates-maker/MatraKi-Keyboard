/*
 *  MatraKi Keyboard — tests for the 1.5.1 candidate rules
 *  (number keys, highlight, arrows, visible rows, text shortening).
 *  Build: cmake -DMATRAKI_BUILD_TESTS=ON … && ctest
 */

#include <QString>
#include <cstdio>

#include "../../engine/windows/CandidateLogic.h"
#include "../CandidateText.h"

using namespace MatraKi::CandidateKeys;

static int failures = 0;
#define CHECK(cond)                                                     \
  do {                                                                  \
    if (!(cond)) {                                                      \
      std::fprintf(stderr, "FAIL %s:%d  %s\n", __FILE__, __LINE__, #cond); \
      ++failures;                                                       \
    }                                                                   \
  } while (0)

int main() {
  /* Number keys. */
  CHECK(digitSelects("!", 5));          // "!" snippets: 1-9 pick
  CHECK(digitSelects("!sal", 1));       // a single snippet too
  CHECK(digitSelects(":ha", 2));
  CHECK(digitSelects("@to", 1));
  CHECK(!digitSelects("=12", 3));       // math: digits are typed
  CHECK(!digitSelects("=", 0));
  CHECK(digitSelects("ami", 4));        // words with a choice
  CHECK(!digitSelects("ami", 1));       // one candidate: digit is typed
  CHECK(!digitSelects("1", 3));         // numbers: 1500 stays typeable
  CHECK(!digitSelects("15", 2));
  CHECK(!digitSelects("2y", 2));
  CHECK(!digitSelects("", 3));
  CHECK(!digitSelects("ami", 0));

  /* Highlight when the list appears. */
  CHECK(initialSelection("!", 0, 5) == -1);   // lone "!" + Space = "!"
  CHECK(initialSelection(":", 0, 3) == -1);
  CHECK(initialSelection("!s", 0, 3) == 0);
  CHECK(initialSelection("ami", 2, 4) == 2);  // engine's remembered pick
  CHECK(initialSelection("ami", 7, 4) == 0);  // out of range
  CHECK(initialSelection("ami", 0, 0) == -1);

  /* Arrows. */
  CHECK(moveSelection(-1, 1, 5) == 0);
  CHECK(moveSelection(-1, -1, 5) == 4);
  CHECK(moveSelection(4, 1, 5) == 0);
  CHECK(moveSelection(0, -1, 5) == 4);
  CHECK(moveSelection(2, 1, 5) == 3);
  CHECK(moveSelection(0, 1, 0) == -1);

  /* Visible rows (8 at most). */
  CHECK(firstVisibleRow(0, 9, 8) == 0);
  CHECK(firstVisibleRow(7, 9, 8) == 0);
  CHECK(firstVisibleRow(8, 9, 8) == 1);
  CHECK(firstVisibleRow(3, 5, 8) == 0);
  CHECK(firstVisibleRow(-1, 9, 8) == 0);

  /* Shortening: never longer than ~60, trigger kept, conjunct whole. */
  const QString salam = QStringLiteral(
      "ওয়া আলাইকুমুস সালাম ওয়া রাহমাতুল্লাহি ওয়া বারাকাতুহু (!olikum)");
  const QString e = MatraKi::elideCandidate(salam, 40);
  CHECK(e.endsWith(QStringLiteral("… (!olikum)")));
  CHECK(e.size() <= 41);
  CHECK(MatraKi::elideCandidate(QStringLiteral("ভালোবাসি"), 60) == QStringLiteral("ভালোবাসি"));
  const QString longWord = QString(QStringLiteral("ক্ষ")).repeated(30);
  const QString el = MatraKi::elideCandidate(longWord, 20);
  CHECK(el.endsWith(QStringLiteral("…")));
  CHECK(!el.contains(QStringLiteral("্…")));  // no dangling hasanta
  CHECK(MatraKi::elideCandidate(QStringLiteral("a\nb"), 60) == QStringLiteral("a ⏎ b"));

  if (failures) {
    std::fprintf(stderr, "%d check(s) failed\n", failures);
    return 1;
  }
  std::printf("candidate-logic: all checks passed\n");
  return 0;
}
