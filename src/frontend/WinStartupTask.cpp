/*
 *  MatraKi Keyboard — Start with Windows for the MSIX (Microsoft Store) build
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "WinStartupTask.h"

#if defined(_WIN32) && defined(__has_include)
#if __has_include(<winrt/Windows.ApplicationModel.h>)
#define MATRAKI_HAVE_CPPWINRT 1
#endif
#endif

#ifdef MATRAKI_HAVE_CPPWINRT
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <winrt/base.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Foundation.Collections.h>
#include <winrt/Windows.ApplicationModel.h>

namespace {
const wchar_t *kTaskId = L"MatraKiStartup";

struct Apartment {
  /* Worker thread: own multi-threaded apartment, so .get() may block. */
  Apartment() {
    try {
      winrt::init_apartment(winrt::apartment_type::multi_threaded);
    } catch (...) {
    }
  }
  ~Apartment() { winrt::uninit_apartment(); }
};
}  // namespace

namespace MatraKiStartupTask {

int state() {
  Apartment apt;
  try {
    auto task = winrt::Windows::ApplicationModel::StartupTask::GetAsync(kTaskId).get();
    return static_cast<int>(task.State());
  } catch (...) {
    return -1;
  }
}

int setEnabled(bool enable) {
  Apartment apt;
  try {
    auto task = winrt::Windows::ApplicationModel::StartupTask::GetAsync(kTaskId).get();
    if (enable) {
      return static_cast<int>(task.RequestEnableAsync().get());
    }
    task.Disable();
    return static_cast<int>(task.State());
  } catch (...) {
    return -1;
  }
}

}  // namespace MatraKiStartupTask

#else  // no C++/WinRT (Linux, macOS, old SDK)

namespace MatraKiStartupTask {
int state() { return -1; }
int setEnabled(bool) { return -1; }
}  // namespace MatraKiStartupTask

#endif
