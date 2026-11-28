/*
 *  MatraKi Keyboard — Cross-Platform Riti Keycode Mapper
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef RITI_KEY_MAP_H
#define RITI_KEY_MAP_H

#include "riti.h"
#include <cstdint>

namespace MatraKi {

constexpr uint16_t RITI_VC_UNKNOWN = 0x0046;

inline uint16_t asciiToRitiKey(char ch) {
    switch (ch) {
    case '`': return VC_GRAVE;
    case '~': return VC_TILDE;
    case '0': return VC_0;
    case '1': return VC_1;
    case '2': return VC_2;
    case '3': return VC_3;
    case '4': return VC_4;
    case '5': return VC_5;
    case '6': return VC_6;
    case '7': return VC_7;
    case '8': return VC_8;
    case '9': return VC_9;
    case ')': return VC_PAREN_RIGHT;
    case '!': return VC_EXCLAIM;
    case '@': return VC_AT;
    case '#': return VC_HASH;
    case '$': return VC_DOLLAR;
    case '%': return VC_PERCENT;
    case '^': return VC_CIRCUM;
    case '&': return VC_AMPERSAND;
    case '*': return VC_ASTERISK;
    case '(': return VC_PAREN_LEFT;
    case '-': return VC_MINUS;
    case '_': return VC_UNDERSCORE;
    case '=': return VC_EQUALS;
    case '+': return VC_PLUS;

    case 'A': return VC_A_SHIFT;
    case 'B': return VC_B_SHIFT;
    case 'C': return VC_C_SHIFT;
    case 'D': return VC_D_SHIFT;
    case 'E': return VC_E_SHIFT;
    case 'F': return VC_F_SHIFT;
    case 'G': return VC_G_SHIFT;
    case 'H': return VC_H_SHIFT;
    case 'I': return VC_I_SHIFT;
    case 'J': return VC_J_SHIFT;
    case 'K': return VC_K_SHIFT;
    case 'L': return VC_L_SHIFT;
    case 'M': return VC_M_SHIFT;
    case 'N': return VC_N_SHIFT;
    case 'O': return VC_O_SHIFT;
    case 'P': return VC_P_SHIFT;
    case 'Q': return VC_Q_SHIFT;
    case 'R': return VC_R_SHIFT;
    case 'S': return VC_S_SHIFT;
    case 'T': return VC_T_SHIFT;
    case 'U': return VC_U_SHIFT;
    case 'V': return VC_V_SHIFT;
    case 'W': return VC_W_SHIFT;
    case 'X': return VC_X_SHIFT;
    case 'Y': return VC_Y_SHIFT;
    case 'Z': return VC_Z_SHIFT;

    case 'a': return VC_A;
    case 'b': return VC_B;
    case 'c': return VC_C;
    case 'd': return VC_D;
    case 'e': return VC_E;
    case 'f': return VC_F;
    case 'g': return VC_G;
    case 'h': return VC_H;
    case 'i': return VC_I;
    case 'j': return VC_J;
    case 'k': return VC_K;
    case 'l': return VC_L;
    case 'm': return VC_M;
    case 'n': return VC_N;
    case 'o': return VC_O;
    case 'p': return VC_P;
    case 'q': return VC_Q;
    case 'r': return VC_R;
    case 's': return VC_S;
    case 't': return VC_T;
    case 'u': return VC_U;
    case 'v': return VC_V;
    case 'w': return VC_W;
    case 'x': return VC_X;
    case 'y': return VC_Y;
    case 'z': return VC_Z;

    case '[': return VC_BRACKET_LEFT;
    case ']': return VC_BRACKET_RIGHT;
    case '{': return VC_BRACE_LEFT;
    case '}': return VC_BRACE_RIGHT;
    case '\\': return VC_BACK_SLASH;
    case '|': return VC_BAR;
    case ';': return VC_SEMICOLON;
    case ':': return VC_COLON;
    case '\'': return VC_APOSTROPHE;
    case '"': return VC_QUOTE;
    case ',': return VC_COMMA;
    case '<': return VC_LESS;
    case '.': return VC_PERIOD;
    case '>': return VC_GREATER;
    case '/': return VC_SLASH;
    case '?': return VC_QUESTION;
    default: return RITI_VC_UNKNOWN;
    }
}

} // namespace MatraKi

#endif // RITI_KEY_MAP_H
