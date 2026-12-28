/*
 *  MatraKi Keyboard — Start with Windows for the MSIX (Microsoft Store) build
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Packaged apps cannot use the HKCU Run key; they declare a
 *  desktop:StartupTask (TaskId "MatraKiStartup", Enabled="false") in
 *  Package.appxmanifest and turn it on with
 *  Windows.ApplicationModel.StartupTask.RequestEnableAsync() when the user
 *  asks. Kept in its own translation unit (C++/WinRT, no Qt). Blocking
 *  calls: run them on a worker thread.
 */

#ifndef WINSTARTUPTASK_H
#define WINSTARTUPTASK_H

namespace MatraKiStartupTask {

/* StartupTaskState as int, or -1 when unavailable (not packaged, no
   C++/WinRT, or the task is missing from the manifest). */
int state();

/* Enable (RequestEnableAsync, may prompt) or Disable; returns new state. */
int setEnabled(bool enable);

}  // namespace MatraKiStartupTask

#endif  // WINSTARTUPTASK_H
