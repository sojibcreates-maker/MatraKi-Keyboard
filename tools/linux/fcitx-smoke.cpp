// MatraKi 1.6.3: headless check of the fcitx5 add-on through fcitx5's testfrontend (tools/linux/fcitx-smoke.sh).
#include <fcitx-utils/eventdispatcher.h>
#include <fcitx-utils/key.h>
#include <fcitx/addonmanager.h>
#include <fcitx/event.h>
#include <fcitx/inputcontextmanager.h>
#include <fcitx/inputmethodgroup.h>
#include <fcitx/inputmethodmanager.h>
#include <fcitx/instance.h>
#include <fcitx/addoninstance.h>
#include <fcitx/inputcontext.h>
/* testfrontend's public API (its header is not packaged everywhere). */
FCITX_ADDON_DECLARE_FUNCTION(TestFrontend, createInputContext, ICUUID(const std::string &));
FCITX_ADDON_DECLARE_FUNCTION(TestFrontend, destroyInputContext, void(ICUUID));
FCITX_ADDON_DECLARE_FUNCTION(TestFrontend, keyEvent, void(ICUUID, const Key &, bool isRelease));
FCITX_ADDON_DECLARE_FUNCTION(TestFrontend, sendKeyEvent, bool(ICUUID, const Key &, bool isRelease));
FCITX_ADDON_DECLARE_FUNCTION(TestFrontend, pushCommitExpectation, void(std::string));
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <string>
#include <vector>
using namespace fcitx;

static std::string gCommitted;

static void typeKeys(AddonInstance *tf, ICUUID uuid, const std::vector<std::string> &keys) {
  for (const auto &k : keys) {
    tf->call<ITestFrontend::keyEvent>(uuid, Key(k), false);
    tf->call<ITestFrontend::keyEvent>(uuid, Key(k), true);
  }
}

int main(int argc, char **argv) {
  const std::string layoutPath = argc > 1 ? argv[1] : "";
  char a0[] = "matraki-fcitx-test", a1[] = "--disable=all", a2[] = "--enable=testfrontend,testui,matraki";
  char *args[] = {a0, a1, a2};
  Instance instance(3, args);
  instance.addonManager().registerDefaultLoader(nullptr);
  int failures = 0;
  auto watcher = instance.watchEvent(EventType::InputContextCommitString, EventWatcherPhase::PreInputMethod,
                                     [](Event &e) {
                                       auto &ce = static_cast<CommitStringEvent &>(e);
                                       gCommitted += ce.text();
                                       std::printf("  commit: '%s'\n", ce.text().c_str());
                                     });
  EventDispatcher dispatcher;  // fcitx5 5.0 has no Instance::eventDispatcher()
  dispatcher.attach(&instance.eventLoop());
  dispatcher.schedule([&]() {
    auto *mk = instance.addonManager().addon("matraki", true);
    std::printf("matraki addon loaded: %s\n", mk ? "yes" : "NO");
    if (!mk) { failures++; instance.exit(); return; }
    auto *tf = instance.addonManager().addon("testfrontend", true);
    std::printf("testfrontend: %p\n", (void*)tf); std::fflush(stdout);
    auto uuid = tf->call<ITestFrontend::createInputContext>("testapp");
    auto *ic = instance.inputContextManager().findByUUID(uuid);
    std::printf("ic: %p\n", (void*)ic); std::fflush(stdout);
    auto group = instance.inputMethodManager().currentGroup();
    group.inputMethodList().clear();
    group.inputMethodList().push_back(InputMethodGroupItem("matraki"));
    group.setDefaultInputMethod("matraki");
    instance.inputMethodManager().setGroup(group);
    ic->focusIn();
    std::printf("current IM: %s\n", instance.inputMethod(ic).c_str());
    struct Case { const char *name; std::vector<std::string> keys; std::string expect; };
    std::vector<Case> cases;
    if (layoutPath.empty()) {
      cases = {
          {"amar+space", {"a", "m", "a", "r", "space"}, "আমার"},
          {"ami+Return", {"a", "m", "i", "Return"}, "আমি"},
          {"bhalo backspace", {"v", "a", "l", "o", "o", "BackSpace", "space"}, "ভাল"},
          {"kemon+Ctrl+c", {"k", "e", "m", "o", "n", "Control+c"}, "কেমন"},
          {"Esc drops", {"k", "a", "Escape", "space"}, ""},
      };
    } else {
      cases = {{"fixed j k", {"j", "k", "space"}, "জক"}};  // Probhat: j = জ, k = ক
    }
    for (auto &c : cases) {
      gCommitted.clear();
      std::printf("case %s:\n", c.name);
      std::fflush(stdout);
      typeKeys(tf, uuid, c.keys);
      const bool ok = c.expect.empty() ? gCommitted.empty() : gCommitted.rfind(c.expect, 0) == 0;
      std::printf("  => '%s' %s\n", gCommitted.c_str(), ok ? "OK" : "FAIL");
      if (!ok) failures++;
    }
    instance.exit();
  });
  instance.exec();
  std::printf("failures: %d\n", failures);
  return failures ? 1 : 0;
}
