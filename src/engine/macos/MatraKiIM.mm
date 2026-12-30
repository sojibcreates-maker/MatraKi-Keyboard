/*
 *  MatraKi Keyboard — macOS InputMethodKit Input Engine
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#import <Cocoa/Cocoa.h>
#import <InputMethodKit/InputMethodKit.h>

#include "../common/MatraKiCoreEngine.h"
#include <memory>
#include <string>
#include <vector>

static IMKServer *gServer = nil;
static IMKCandidates *gCandidates = nil;

static std::string resolveMacDataDir() {
    NSString *resPath = [[NSBundle mainBundle] resourcePath];
    if (resPath) {
        NSString *cand = [resPath stringByAppendingPathComponent:@"data"];
        if ([[NSFileManager defaultManager] fileExistsAtPath:cand]) {
            return std::string([cand UTF8String]);
        }
    }
    NSString *sysData = @"/Library/Input Methods/MatraKiIM.app/Contents/Resources/data";
    if ([[NSFileManager defaultManager] fileExistsAtPath:sysData]) {
        return std::string([sysData UTF8String]);
    }
    return "/usr/local/share/matraki-keyboard/data";
}

/* 1.6.3: the layout picked in the MatraKi app (top bar / on-screen
   keyboard / Settings) — QSettings("MatraKi", "Keyboard") is the
   CFPreferences domain com.matraki.Keyboard, key "layout/path" is stored
   as "layout.path". Same file name in our own data folder when the app's
   absolute path is gone. */
static std::string readLayoutPref(const std::string &dataDir) {
    NSArray *domains = @[ @"com.matraki.Keyboard", @"com.MatraKi.Keyboard" ];
    NSString *path = nil;
    for (NSString *domain in domains) {
        CFPreferencesAppSynchronize((__bridge CFStringRef)domain);
        for (NSString *key in @[ @"layout.path", @"layout/path" ]) {
            CFPropertyListRef v = CFPreferencesCopyAppValue((__bridge CFStringRef)key, (__bridge CFStringRef)domain);
            if (v) {
                if (CFGetTypeID(v) == CFStringGetTypeID()) path = [NSString stringWithString:(__bridge NSString *)v];
                CFRelease(v);
            }
            if (path) break;
        }
        if (path) break;
    }
    NSFileManager *fm = [NSFileManager defaultManager];
    if (path && [path length] > 0) {
        if ([fm fileExistsAtPath:path]) return std::string([path UTF8String]);
        NSString *own = [[NSString stringWithUTF8String:dataDir.c_str()] stringByAppendingPathComponent:[path lastPathComponent]];
        if ([fm fileExistsAtPath:own]) return std::string([own UTF8String]);
    }
    return dataDir + "/avrophonetic.json";
}

@interface MatraKiInputController : IMKInputController {
@private
    std::unique_ptr<MatraKi::CoreEngine> _engine;
    std::vector<std::string> _candidates;
    std::string _preedit;
    NSInteger _selectedIndex;
}
@end

@implementation MatraKiInputController

- (instancetype)initWithServer:(IMKServer *)server delegate:(id)delegate client:(id)inputClient {
    self = [super initWithServer:server delegate:delegate client:inputClient];
    if (self) {
        _engine = std::make_unique<MatraKi::CoreEngine>();
        std::string dataDir = resolveMacDataDir();
        std::string layout = readLayoutPref(dataDir);
        _engine->init(dataDir, layout);
        _selectedIndex = 0;
    }
    return self;
}

- (void)activateServer:(id)sender {
    [super activateServer:sender];
    if (_engine) {
        _engine->updateLayout(readLayoutPref(resolveMacDataDir()));
    }
}

- (void)deactivateServer:(id)sender {
    if (_engine && _engine->hasActiveSession()) {
        [self commitIndex:(NSUInteger)_selectedIndex client:sender];
    }
    MatraKi::UserDictionary::instance().flush();
    [super deactivateServer:sender];
}

- (void)updateComposition:(id)client {
    NSString *marked = [NSString stringWithUTF8String:_preedit.c_str()];
    if (!marked) marked = @"";
    [client setMarkedText:marked
           selectionRange:NSMakeRange([marked length], 0)
         replacementRange:NSMakeRange(NSNotFound, NSNotFound)];

    if (gCandidates) {
        if (_candidates.size() > 1) {
            [gCandidates updateCandidates];
            [gCandidates show:kIMKLocateCandidatesBelowHint];
        } else {
            [gCandidates hide];
        }
    }
}

- (void)commitIndex:(NSUInteger)index client:(id)client {
    std::string chosen = _preedit;
    if (index < _candidates.size()) {
        chosen = _candidates[index];
    }
    std::string finalStr = _engine->commitCandidate(index, chosen);
    NSString *nsOut = [NSString stringWithUTF8String:finalStr.c_str()];
    if (nsOut && [nsOut length] > 0) {
        [client insertText:nsOut replacementRange:NSMakeRange(NSNotFound, NSNotFound)];
    }
    _preedit.clear();
    _candidates.clear();
    _selectedIndex = 0;
    if (gCandidates) [gCandidates hide];
}

- (BOOL)handleEvent:(NSEvent *)event client:(id)sender {
    if ([event type] != NSEventTypeKeyDown || !_engine) {
        return NO;
    }

    NSEventModifierFlags mods = [event modifierFlags];
    if (mods & (NSEventModifierFlagCommand | NSEventModifierFlagControl | NSEventModifierFlagOption)) {
        if (_engine->hasActiveSession()) {
            [self commitIndex:(NSUInteger)_selectedIndex client:sender];
        }
        return NO;
    }

    unsigned short keyCode = [event keyCode];
    bool shiftDown = (mods & NSEventModifierFlagShift) != 0;

    if (_engine->hasActiveSession()) {
        // Backspace (51)
        if (keyCode == 51) {
            auto res = _engine->handleBackspace();
            if (res.handled) {
                _preedit = res.preedit;
                _candidates = res.candidates;
                _selectedIndex = res.selectedIndex;
                [self updateComposition:sender];
                return YES;
            }
        }
        // Space (49), Return (36), Tab (48)
        if (keyCode == 49 || keyCode == 36 || keyCode == 48) {
            [self commitIndex:(NSUInteger)_selectedIndex client:sender];
            if (keyCode == 49) {
                [sender insertText:@" " replacementRange:NSMakeRange(NSNotFound, NSNotFound)];
                return YES;
            }
            if (keyCode == 48) {
                return YES;
            }
            return NO;
        }
        // Escape (53)
        if (keyCode == 53) {
            _engine->reset();
            _preedit.clear();
            _candidates.clear();
            _selectedIndex = 0;
            [self updateComposition:sender];
            return YES;
        }
        // Arrow Down (125) / Up (126)
        if (keyCode == 125 && !_candidates.empty()) {
            _selectedIndex = (_selectedIndex + 1) % (NSInteger)_candidates.size();
            _preedit = _candidates[(size_t)_selectedIndex];
            [self updateComposition:sender];
            return YES;
        }
        if (keyCode == 126 && !_candidates.empty()) {
            _selectedIndex = (_selectedIndex - 1 + (NSInteger)_candidates.size()) % (NSInteger)_candidates.size();
            _preedit = _candidates[(size_t)_selectedIndex];
            [self updateComposition:sender];
            return YES;
        }
    }

    NSString *chars = [event characters];
    if ([chars length] == 1) {
        unichar uch = [chars characterAtIndex:0];
        if (_engine->hasActiveSession() && uch >= '1' && uch <= '9' && !shiftDown && !_candidates.empty()) {
            NSUInteger idx = (NSUInteger)(uch - '1');
            if (idx < _candidates.size()) {
                [self commitIndex:idx client:sender];
                return YES;
            }
        }
        if (uch >= 0x21 && uch <= 0x7E) {
            auto res = _engine->handleAsciiKey(static_cast<char>(uch), shiftDown);
            if (res.handled) {
                _preedit = res.preedit;
                _candidates = res.candidates;
                _selectedIndex = res.selectedIndex;
                [self updateComposition:sender];
                return YES;
            }
        }
    }

    /* 1.6.3: any other key ends the word first, then reaches the app. */
    if (_engine->hasActiveSession()) {
        [self commitIndex:(NSUInteger)_selectedIndex client:sender];
    }
    return NO;
}

- (NSArray *)candidates:(id)sender {
    NSMutableArray *arr = [NSMutableArray arrayWithCapacity:_candidates.size()];
    for (const auto &c : _candidates) {
        NSString *s = [NSString stringWithUTF8String:c.c_str()];
        if (s) [arr addObject:s];
    }
    return arr;
}

- (void)candidateSelected:(NSAttributedString *)candidateString {
    if (!candidateString) return;
    std::string chosen = [[candidateString string] UTF8String];
    for (size_t i = 0; i < _candidates.size(); ++i) {
        if (_candidates[i] == chosen) {
            [self commitIndex:i client:[self client]];
            return;
        }
    }
    [self commitIndex:0 client:[self client]];
}

- (void)commitComposition:(id)sender {
    if (_engine && _engine->hasActiveSession()) {
        [self commitIndex:(NSUInteger)_selectedIndex client:sender];
    }
}

@end

int main(int argc, const char *argv[]) {
    @autoreleasepool {
        [NSApplication sharedApplication];
        NSString *identifier = [[NSBundle mainBundle] bundleIdentifier];
        gServer = [[IMKServer alloc] initWithName:@"MatraKi_Connection" bundleIdentifier:identifier];
        gCandidates = [[IMKCandidates alloc] initWithServer:gServer panelType:kIMKSingleColumnScrollingCandidatePanel];
        [NSApp run];
    }
    return 0;
}
