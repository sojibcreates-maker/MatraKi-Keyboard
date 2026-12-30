/*
 *  MatraKi Keyboard — fcitx5 input method add-on
 *  Copyright (C) 2012-2012 Yichao Yu
 *  Copyright (C) 2020-2025 CSSlayer <wengxt@gmail.com>
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  1.6.3: rebuilt on MatraKi::CoreEngine — the same typing core as the
 *  Windows engine and the macOS input method (riti phonetic + fixed
 *  layouts, smart inputs = ! @ :, the personal word list shared with
 *  Settings › আমার শব্দ, next-word learning). The layout and options
 *  come from the app's settings file (~/.config/MatraKi/Keyboard.conf),
 *  re-read whenever it changes.
 */
#ifndef _FCITX5_MATRAKI_MATRAKI_H_
#define _FCITX5_MATRAKI_MATRAKI_H_

#include "../common/MatraKiCoreEngine.h"

#include <fcitx-config/configuration.h>
#include <fcitx-config/option.h>
#include <fcitx-utils/i18n.h>
#include <fcitx/addonfactory.h>
#include <fcitx/addoninstance.h>
#include <fcitx/addonmanager.h>
#include <fcitx/event.h>
#include <fcitx/inputcontext.h>
#include <fcitx/inputmethodengine.h>
#include <fcitx/instance.h>

#include <chrono>
#include <ctime>
#include <memory>
#include <string>
#include <vector>

namespace fcitx {

FCITX_CONFIGURATION(MatraKiConfig,
                    ExternalOption config{this, "MatraKiKeyboard", _("MatraKi"), BIN_DIR "/matraki-gui --settings"};);

class MatraKiEngine final : public InputMethodEngine {
public:
  explicit MatraKiEngine(Instance *instance);
  ~MatraKiEngine() override;

  void activate(const InputMethodEntry &entry, InputContextEvent &event) override;
  void deactivate(const InputMethodEntry &entry, InputContextEvent &event) override;
  void keyEvent(const InputMethodEntry &entry, KeyEvent &keyEvent) override;
  void reset(const InputMethodEntry &entry, InputContextEvent &event) override;
  void reloadConfig() override;
  const Configuration *getConfig() const override { return &config_; }

  /* Candidate window: commit candidate @index (mouse click / number key). */
  void commitIndex(InputContext *ic, int index);

private:
  void ensureEngine();
  void readSettings(bool force);
  void commitCurrent(InputContext *ic);
  void clearPanel(InputContext *ic);
  void showResult(InputContext *ic, const MatraKi::CoreResult &res);
  void refreshPanel(InputContext *ic);
  void switchContext(InputContext *ic);

  Instance *instance_;
  MatraKiConfig config_;
  std::unique_ptr<MatraKi::CoreEngine> core_;
  std::vector<std::string> candidates_;
  std::string preedit_;
  int selected_ = 0;
  InputContext *currentIC_ = nullptr;

  std::string dataDir_;
  std::string layoutsDir_;
  std::string layoutFile_;
  bool horizontal_ = true;
  bool enterCommitsOnly_ = true;
  std::time_t settingsTime_ = 0;
  std::time_t wordsTime_ = 0;
  std::chrono::steady_clock::time_point lastCheck_{};
};

class MatraKiFactory : public AddonFactory {
public:
  AddonInstance *create(AddonManager *manager) override { return new MatraKiEngine(manager->instance()); }
};

}  // namespace fcitx

#endif  // _FCITX5_MATRAKI_MATRAKI_H_
