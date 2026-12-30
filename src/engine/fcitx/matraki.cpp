/*
 *  MatraKi Keyboard — fcitx5 input method add-on (1.6.3, on CoreEngine)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Keys (same rules as the Windows engine and the macOS input method):
 *    a–z, punctuation   -> riti (phonetic or the fixed layout chosen in the
 *                          app), preedit underlined, candidates listed
 *    Space              -> commit the selected word, then the space
 *    Enter / Tab        -> commit the selected word only
 *    1–9                -> pick a candidate (not inside a number)
 *    Up / Down          -> move the selection
 *    Backspace          -> edit the current word
 *    Esc                -> drop the current word
 *    Ctrl / Alt / Super -> commit, then let the shortcut through
 */

#include "matraki.h"

#include <fcitx-utils/capabilityflags.h>
#include <fcitx-utils/key.h>
#include <fcitx-utils/keysym.h>
#include <fcitx-utils/log.h>
#include <fcitx/candidatelist.h>
#include <fcitx/inputcontextmanager.h>
#include <fcitx/inputpanel.h>
#include <fcitx/text.h>
#include <fcitx/userinterface.h>

#include <sys/stat.h>

#include <cctype>
#include <cstdlib>
#include <fstream>
#include <map>
#include <sstream>

#ifndef PROJECT_DATADIR
#define PROJECT_DATADIR "/usr/share/matraki-keyboard"
#endif

namespace fcitx {

namespace {

std::string homeDir() {
  const char *h = std::getenv("HOME");
  return h ? std::string(h) : std::string(".");
}

std::string configFile() {
  const char *xdg = std::getenv("XDG_CONFIG_HOME");
  const std::string base = (xdg && *xdg) ? std::string(xdg) : homeDir() + "/.config";
  return base + "/MatraKi/Keyboard.conf";
}

bool exists(const std::string &p) {
  struct stat st;
  return !p.empty() && ::stat(p.c_str(), &st) == 0;
}

std::time_t mtime(const std::string &p) {
  struct stat st;
  if (p.empty() || ::stat(p.c_str(), &st) != 0) return 0;
  return st.st_mtime;
}

/* Minimal reader for QSettings' INI format: [section] key=value, keys of
   nested groups keep their backslash ("CandidateWin\Horizontal"). */
std::map<std::string, std::string> readIni(const std::string &path) {
  std::map<std::string, std::string> out;
  std::ifstream in(path);
  std::string line, section;
  while (std::getline(in, line)) {
    if (!line.empty() && line.back() == '\r') line.pop_back();
    if (line.empty() || line[0] == ';' || line[0] == '#') continue;
    if (line.front() == '[' && line.back() == ']') {
      section = line.substr(1, line.size() - 2);
      continue;
    }
    const auto eq = line.find('=');
    if (eq == std::string::npos) continue;
    std::string key = line.substr(0, eq), value = line.substr(eq + 1);
    while (!key.empty() && std::isspace(static_cast<unsigned char>(key.back()))) key.pop_back();
    while (!value.empty() && std::isspace(static_cast<unsigned char>(value.front()))) value.erase(value.begin());
    if (value.size() >= 2 && value.front() == '"' && value.back() == '"') value = value.substr(1, value.size() - 2);
    out[(section.empty() || section == "General" ? std::string() : section + "/") + key] = value;
  }
  return out;
}

bool boolValue(const std::map<std::string, std::string> &ini, const std::string &key, bool def) {
  auto it = ini.find(key);
  if (it == ini.end()) return def;
  return it->second == "true" || it->second == "1";
}

std::string baseName(const std::string &p) {
  const auto s = p.find_last_of('/');
  return s == std::string::npos ? p : p.substr(s + 1);
}

class MatraKiCandidate : public CandidateWord {
public:
  MatraKiCandidate(MatraKiEngine *engine, int index, const std::string &text)
      : CandidateWord(Text(text)), engine_(engine), index_(index) {}
  void select(InputContext *ic) const override { engine_->commitIndex(ic, index_); }

private:
  MatraKiEngine *engine_;
  int index_;
};

}  // namespace

MatraKiEngine::MatraKiEngine(Instance *instance) : instance_(instance) {
  /* Data files: the .deb / .rpm put them in PROJECT_DATADIR/data and the
     layouts in PROJECT_DATADIR/layouts (MATRAKI_DATA_DIR overrides). */
  const char *env = std::getenv("MATRAKI_DATA_DIR");
  dataDir_ = (env && *env) ? std::string(env) : std::string(PROJECT_DATADIR "/data");
  layoutsDir_ = exists(dataDir_ + "/avrophonetic.json") ? dataDir_ : std::string(PROJECT_DATADIR "/layouts");
}

MatraKiEngine::~MatraKiEngine() { MatraKi::UserDictionary::instance().flush(); }

void MatraKiEngine::ensureEngine() {
  if (core_) return;
  readSettings(true);
  core_ = std::make_unique<MatraKi::CoreEngine>();
  core_->init(dataDir_, layoutFile_);
}

void MatraKiEngine::readSettings(bool force) {
  const auto now = std::chrono::steady_clock::now();
  if (!force && now - lastCheck_ < std::chrono::seconds(2)) return;
  lastCheck_ = now;

  /* Personal word list edited in Settings › আমার শব্দ: reload. */
  const std::string words = MatraKi::UserDictionary::instance().filePath();
  const std::time_t wt = mtime(words);
  if (wordsTime_ && wt && wt != wordsTime_) {
    MatraKi::UserDictionary::instance().flush();
    MatraKi::UserDictionary::instance().setFilePath(words);
  }
  wordsTime_ = wt;

  const std::string path = configFile();
  const std::time_t t = mtime(path);
  if (!force && t == settingsTime_) return;
  settingsTime_ = t;
  const auto ini = readIni(path);

  std::string layout;
  auto it = ini.find("layout/path");
  if (it != ini.end()) layout = it->second;
  /* The app stores an absolute path; fall back to the same file name in
     our own layouts folder (AppImage paths vanish after it quits). */
  if (!exists(layout) && !layout.empty()) layout = layoutsDir_ + "/" + baseName(layout);
  if (!exists(layout)) layout = layoutsDir_ + "/avrophonetic.json";

  horizontal_ = !boolValue(ini, "smart/candidatesVertical", false);
  if (ini.count("settings/CandidateWin\\Horizontal")) horizontal_ = boolValue(ini, "settings/CandidateWin\\Horizontal", true);
  MatraKi::UserDictionary::instance().setLearningEnabled(boolValue(ini, "smart/learnWords", true));

  if (layout != layoutFile_) {
    layoutFile_ = layout;
    if (core_) core_->updateLayout(layoutFile_);
    FCITX_INFO() << "MatraKi layout: " << layoutFile_;
  }
}

void MatraKiEngine::reloadConfig() { readSettings(true); }

void MatraKiEngine::activate(const InputMethodEntry &, InputContextEvent &event) {
  ensureEngine();
  readSettings(true);
  switchContext(event.inputContext());
}

void MatraKiEngine::deactivate(const InputMethodEntry &, InputContextEvent &event) {
  auto *ic = event.inputContext();
  if (core_ && core_->hasActiveSession()) commitCurrent(ic);
  clearPanel(ic);
  MatraKi::UserDictionary::instance().flush();
}

void MatraKiEngine::reset(const InputMethodEntry &, InputContextEvent &event) {
  if (core_) core_->reset();
  candidates_.clear();
  preedit_.clear();
  selected_ = 0;
  clearPanel(event.inputContext());
}

void MatraKiEngine::switchContext(InputContext *ic) {
  if (ic == currentIC_) return;
  if (core_ && core_->hasActiveSession()) core_->reset();
  candidates_.clear();
  preedit_.clear();
  selected_ = 0;
  currentIC_ = ic;
}

void MatraKiEngine::clearPanel(InputContext *ic) {
  if (!ic) return;
  ic->inputPanel().reset();
  ic->updatePreedit();
  ic->updateUserInterface(UserInterfaceComponent::InputPanel);
}

void MatraKiEngine::showResult(InputContext *ic, const MatraKi::CoreResult &res) {
  candidates_ = res.candidates;
  preedit_ = res.preedit;
  selected_ = res.selectedIndex;
  if (selected_ < 0 || selected_ >= int(candidates_.size())) selected_ = 0;
  if (!candidates_.empty() && core_ && !core_->isSmartMode()) preedit_ = candidates_[size_t(selected_)];
  refreshPanel(ic);
}

void MatraKiEngine::refreshPanel(InputContext *ic) {
  auto &panel = ic->inputPanel();
  panel.reset();
  if (!core_ || !core_->hasActiveSession()) {
    ic->updatePreedit();
    ic->updateUserInterface(UserInterfaceComponent::InputPanel);
    return;
  }
  std::string shown = preedit_;
  if (core_->isSmartMode()) shown = core_->rawInput();
  Text pre;
  pre.append(shown, TextFormatFlag::Underline);
  pre.setCursor(int(shown.size()));
  if (ic->capabilityFlags().test(CapabilityFlag::Preedit)) panel.setClientPreedit(pre);
  else panel.setPreedit(pre);

  if (candidates_.size() > 1 || (core_->isSmartMode() && !candidates_.empty())) {
    auto list = std::make_unique<CommonCandidateList>();
    list->setPageSize(9);
    list->setLayoutHint(horizontal_ ? CandidateLayoutHint::Horizontal : CandidateLayoutHint::Vertical);
    list->setSelectionKey(Key::keyListFromString("1 2 3 4 5 6 7 8 9"));
    for (size_t i = 0; i < candidates_.size(); ++i)
      list->append(std::make_unique<MatraKiCandidate>(this, int(i), candidates_[i]));
    list->setGlobalCursorIndex(selected_);
    panel.setCandidateList(std::move(list));
  }
  ic->updatePreedit();
  ic->updateUserInterface(UserInterfaceComponent::InputPanel);
}

void MatraKiEngine::commitIndex(InputContext *ic, int index) {
  if (!core_ || !ic) return;
  std::string text = preedit_;
  if (index >= 0 && index < int(candidates_.size())) text = candidates_[size_t(index)];
  const std::string out = core_->commitCandidate(size_t(index < 0 ? 0 : index), text);
  candidates_.clear();
  preedit_.clear();
  selected_ = 0;
  clearPanel(ic);
  if (!out.empty()) ic->commitString(out);
}

void MatraKiEngine::commitCurrent(InputContext *ic) {
  if (!core_ || !core_->hasActiveSession()) return;
  commitIndex(ic, candidates_.empty() ? -1 : selected_);
}

void MatraKiEngine::keyEvent(const InputMethodEntry &, KeyEvent &event) {
  if (event.isRelease()) return;
  auto *ic = event.inputContext();
  ensureEngine();
  readSettings(false);
  switchContext(ic);

  const Key key = event.key();
  const bool session = core_->hasActiveSession();
  const KeyStates states = key.states();

  if (states.test(KeyState::Ctrl) || states.test(KeyState::Alt) || states.test(KeyState::Super)) {
    if (session) commitCurrent(ic);
    return;
  }

  const KeySym sym = key.sym();
  if (session) {
    switch (sym) {
      case FcitxKey_BackSpace: {
        const auto res = core_->handleBackspace();
        if (res.handled) {
          showResult(ic, res);
          event.filterAndAccept();
        }
        return;
      }
      case FcitxKey_space:
      case FcitxKey_KP_Space:
        commitCurrent(ic);
        return;  // the space itself goes to the app
      case FcitxKey_Return:
      case FcitxKey_KP_Enter:
      case FcitxKey_Tab:
        commitCurrent(ic);
        event.filterAndAccept();
        return;
      case FcitxKey_Escape:
        core_->reset();
        candidates_.clear();
        preedit_.clear();
        selected_ = 0;
        clearPanel(ic);
        event.filterAndAccept();
        return;
      case FcitxKey_Down:
      case FcitxKey_Up:
        if (candidates_.size() > 1) {
          const int n = int(candidates_.size());
          selected_ = (selected_ + (sym == FcitxKey_Down ? 1 : n - 1)) % n;
          if (!core_->isSmartMode()) preedit_ = candidates_[size_t(selected_)];
          refreshPanel(ic);
          event.filterAndAccept();
          return;
        }
        break;
      default: break;
    }
    /* 1–9 pick a candidate, except inside a number (12, 500tk). */
    if (sym >= FcitxKey_1 && sym <= FcitxKey_9 && candidates_.size() > 1) {
      const std::string &raw = core_->rawInput();
      bool letters = core_->isSmartMode();
      for (char c : raw) letters = letters || std::isalpha(static_cast<unsigned char>(c));
      const int idx = int(sym - FcitxKey_1);
      if (letters && idx < int(candidates_.size())) {
        commitIndex(ic, idx);
        event.filterAndAccept();
        return;
      }
    }
  }

  if (sym >= 0x21 && sym <= 0x7E) {
    const bool shift = states.test(KeyState::Shift);
    const auto res = core_->handleAsciiKey(static_cast<char>(sym), shift);
    if (res.handled) {
      showResult(ic, res);
      event.filterAndAccept();
      return;
    }
  }
  /* Anything else ends the word first, then reaches the app. */
  if (session) commitCurrent(ic);
}

}  // namespace fcitx

FCITX_ADDON_FACTORY(fcitx::MatraKiFactory);
