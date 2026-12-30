/*
 *  MatraKi Keyboard — key code tables for Linux and macOS (1.6.3)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  The on-screen keyboard, the shortcut parser and the settings all speak
 *  Win32 virtual-key codes (VK_*). These tables translate one US-position
 *  VK into what the other platforms need:
 *    - an X11 keysym (XTest / xdotool / wtype on Linux),
 *    - a Linux evdev code (ydotool / uinput on Wayland),
 *    - a macOS virtual key code (kVK_*, CGEvent / Carbon hot keys).
 *  Pure data, no platform headers, so the test builds everywhere.
 */

#ifndef MATRAKI_PLATFORMKEYS_H
#define MATRAKI_PLATFORMKEYS_H

#include <cstdint>

namespace PlatformKeys {

struct KeyCodes {
  unsigned int vk;       // Win32 VK_*
  unsigned long keysym;  // X11 keysym (unshifted, US)
  int evdev;             // linux/input-event-codes.h KEY_*
  int mac;               // macOS kVK_* (ANSI positions)
  const char *name;      // xdotool / wtype keysym name
};

/* -1 = not available on that platform. */
inline const KeyCodes *table(int *count) {
  static const KeyCodes t[] = {
      // letters
      {0x41, 0x61, 30, 0, "a"},    {0x42, 0x62, 48, 11, "b"},  {0x43, 0x63, 46, 8, "c"},
      {0x44, 0x64, 32, 2, "d"},    {0x45, 0x65, 18, 14, "e"},  {0x46, 0x66, 33, 3, "f"},
      {0x47, 0x67, 34, 5, "g"},    {0x48, 0x68, 35, 4, "h"},   {0x49, 0x69, 23, 34, "i"},
      {0x4A, 0x6A, 36, 38, "j"},   {0x4B, 0x6B, 37, 40, "k"},  {0x4C, 0x6C, 38, 37, "l"},
      {0x4D, 0x6D, 50, 46, "m"},   {0x4E, 0x6E, 49, 45, "n"},  {0x4F, 0x6F, 24, 31, "o"},
      {0x50, 0x70, 25, 35, "p"},   {0x51, 0x71, 16, 12, "q"},  {0x52, 0x72, 19, 15, "r"},
      {0x53, 0x73, 31, 1, "s"},    {0x54, 0x74, 20, 17, "t"},  {0x55, 0x75, 22, 32, "u"},
      {0x56, 0x76, 47, 9, "v"},    {0x57, 0x77, 17, 13, "w"},  {0x58, 0x78, 45, 7, "x"},
      {0x59, 0x79, 21, 16, "y"},   {0x5A, 0x7A, 44, 6, "z"},
      // digits
      {0x30, 0x30, 11, 29, "0"},   {0x31, 0x31, 2, 18, "1"},   {0x32, 0x32, 3, 19, "2"},
      {0x33, 0x33, 4, 20, "3"},    {0x34, 0x34, 5, 21, "4"},   {0x35, 0x35, 6, 23, "5"},
      {0x36, 0x36, 7, 22, "6"},    {0x37, 0x37, 8, 26, "7"},   {0x38, 0x38, 9, 28, "8"},
      {0x39, 0x39, 10, 25, "9"},
      // punctuation (VK_OEM_*)
      {0xBA, 0x3B, 39, 41, "semicolon"},   {0xBB, 0x3D, 13, 24, "equal"},
      {0xBC, 0x2C, 51, 43, "comma"},       {0xBD, 0x2D, 12, 27, "minus"},
      {0xBE, 0x2E, 52, 47, "period"},      {0xBF, 0x2F, 53, 44, "slash"},
      {0xC0, 0x60, 41, 50, "grave"},       {0xDB, 0x5B, 26, 33, "bracketleft"},
      {0xDC, 0x5C, 43, 42, "backslash"},   {0xDD, 0x5D, 27, 30, "bracketright"},
      {0xDE, 0x27, 40, 39, "apostrophe"},
      // editing / navigation
      {0x08, 0xFF08, 14, 51, "BackSpace"}, {0x09, 0xFF09, 15, 48, "Tab"},
      {0x0D, 0xFF0D, 28, 36, "Return"},    {0x1B, 0xFF1B, 1, 53, "Escape"},
      {0x20, 0x20, 57, 49, "space"},       {0x25, 0xFF51, 105, 123, "Left"},
      {0x26, 0xFF52, 103, 126, "Up"},      {0x27, 0xFF53, 106, 124, "Right"},
      {0x28, 0xFF54, 108, 125, "Down"},    {0x2E, 0xFFFF, 111, 117, "Delete"},
      {0x24, 0xFF50, 102, 115, "Home"},    {0x23, 0xFF57, 107, 119, "End"},
      // function keys
      {0x70, 0xFFBE, 59, 122, "F1"},  {0x71, 0xFFBF, 60, 120, "F2"},  {0x72, 0xFFC0, 61, 99, "F3"},
      {0x73, 0xFFC1, 62, 118, "F4"},  {0x74, 0xFFC2, 63, 96, "F5"},   {0x75, 0xFFC3, 64, 97, "F6"},
      {0x76, 0xFFC4, 65, 98, "F7"},   {0x77, 0xFFC5, 66, 100, "F8"},  {0x78, 0xFFC6, 67, 101, "F9"},
      {0x79, 0xFFC7, 68, 109, "F10"}, {0x7A, 0xFFC8, 87, 103, "F11"}, {0x7B, 0xFFC9, 88, 111, "F12"},
  };
  if (count) *count = int(sizeof(t) / sizeof(t[0]));
  return t;
}

inline const KeyCodes *find(unsigned int vk) {
  int n = 0;
  const KeyCodes *t = table(&n);
  for (int i = 0; i < n; ++i) {
    if (t[i].vk == vk) return &t[i];
  }
  return nullptr;
}

/* Modifier codes used by the senders. */
constexpr unsigned long kXkShiftL = 0xFFE1, kXkControlL = 0xFFE3, kXkSuperL = 0xFFEB, kXkAltL = 0xFFE9,
                        kXkIsoLevel3 = 0xFE03;
constexpr int kEvShift = 42, kEvCtrl = 29, kEvAlt = 56, kEvMeta = 125, kEvAltGr = 100;
constexpr int kMacShift = 56, kMacControl = 59, kMacOption = 58, kMacCommand = 55;

}  // namespace PlatformKeys

#endif  // MATRAKI_PLATFORMKEYS_H
