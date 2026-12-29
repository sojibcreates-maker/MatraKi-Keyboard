/*
 *  MatraKi Keyboard — tests for the shared input core (1.5.1 fixes):
 *  - a candidate index beyond riti's own list never aborts the app,
 *  - "!" + Backspace no longer turns the next word into a snippet,
 *  - a lone "!" commits as "!" (raw), a picked snippet as its text.
 *  Needs the data folder: argv[1] = <repo>/data (CTest passes it).
 */

#include <cstdio>
#include <cstdlib>
#include <string>

#include "MatraKiCoreEngine.h"

static int failures = 0;
#define CHECK(cond)                                                     \
  do {                                                                  \
    if (!(cond)) {                                                      \
      std::fprintf(stderr, "FAIL %s:%d  %s\n", __FILE__, __LINE__, #cond); \
      ++failures;                                                       \
    }                                                                   \
  } while (0)

static MatraKi::CoreResult type(MatraKi::CoreEngine &e, const std::string &s) {
  MatraKi::CoreResult r;
  for (char c : s) r = e.handleAsciiKey(c, c >= 'A' && c <= 'Z');
  return r;
}

int main(int argc, char **argv) {
  if (argc < 2) {
    std::fprintf(stderr, "usage: core-engine-test <data dir>\n");
    return 2;
  }
  const std::string data = argv[1];
  /* Personal files go to a scratch folder, never the developer's. */
  MATRAKI_SETENV("HOME", "/tmp/matraki-core-test");
  MATRAKI_SETENV("XDG_DATA_HOME", "/tmp/matraki-core-test/share");
  MATRAKI_SETENV("XDG_CONFIG_HOME", "/tmp/matraki-core-test/config");
  MatraKi::CoreEngine e;
  e.init(data, data + "/avrophonetic.json");

  /* 1. Index past riti's list (front-end extra candidates). */
  {
    auto r = type(e, "ami");
    CHECK(r.handled);
    CHECK(!r.candidates.empty());
    const std::string out = e.commitCandidate(r.candidates.size() + 5, "আমি");
    CHECK(out == "আমি");  // and the process is still alive
    CHECK(!e.hasActiveSession());
  }
  /* 2. ritiIndexOf maps shown text to riti's index. */
  {
    e.setRitiCandidatesForTest({"ক", "খ", "গ"});
    CHECK(e.ritiIndexOf("গ", 0) == 2);
    CHECK(e.ritiIndexOf("খ", 1) == 1);
    CHECK(e.ritiIndexOf("৳৫০০", 0) == -1);
    e.reset();
  }
  /* 3. "!" + Backspace, then a word: committed as the word. */
  {
    auto r = type(e, "!");
    CHECK(e.isSmartMode());
    CHECK(!r.candidates.empty());
    auto b = e.handleBackspace();
    CHECK(b.handled);
    CHECK(!e.hasActiveSession());
    r = type(e, "ami");
    CHECK(!e.isSmartMode());
    const std::string chosen = r.candidates.empty() ? std::string() : r.candidates[0];
    const std::string out = e.commitCandidate(0, chosen);
    CHECK(out == chosen);
    CHECK(out.find("আসসালামু") == std::string::npos);
  }
  /* 4. Lone "!" committed raw; "!" + pick commits the snippet text. */
  {
    type(e, "!");
    CHECK(e.rawInput() == "!");
    std::string out = e.commitCandidate(static_cast<size_t>(-1), "!");
    CHECK(out == "!");
    type(e, "!");
    const std::string want = e.smartCommitText(1);
    CHECK(!want.empty());
    out = e.commitCandidate(1, "display text (!olikum)");
    CHECK(out == want);
    CHECK(out.find("(!") == std::string::npos);  // never the display text
  }
  /* 5. Math keeps digits: "=12+30" -> ৪২. */
  {
    auto r = type(e, "=12+30");
    CHECK(e.isSmartMode());
    CHECK(!r.candidates.empty());
    CHECK(e.smartCommitText(0) == "৪২");
    e.reset();
  }

  if (failures) {
    std::fprintf(stderr, "%d check(s) failed\n", failures);
    return 1;
  }
  std::printf("core-engine: all checks passed\n");
  return 0;
}
