include_directories(../shared 3rdParty ${ZSTD_INCLUDE_DIRS})
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTOUIC ON)
set(CMAKE_AUTORCC ON)
set(CMAKE_INCLUDE_CURRENT_DIR ON)

add_subdirectory(3rdParty)

set(SRC_GUI TopBar.cpp
        CandidatePopup.cpp
        ThemeManager.cpp
        MatraKiIcons.cpp
        MatraKiLogo.cpp
        MatraKiSplash.cpp
        MatraKiMenu.cpp
        MatraKiToggle.cpp
        MatraKiUpdater.cpp
        AutoUpdater.cpp
        BanglaSpellHighlighter.cpp
        UpdateDialog.cpp
        AboutDialog.cpp
        AboutLayoutDialog.cpp
        BijoyConverter.cpp
        BijoyConverterDialog.cpp
        HarperDialog.cpp
        LayoutViewer.cpp
        SettingsDialog.cpp
        AutoCorrectDialog.cpp
        VoiceTypingDialog.cpp
        VoiceRecognizer.cpp
        OfflineAsr.cpp
        VoiceCommands.cpp
        VoicePill.cpp
        DirectVoiceTyping.cpp
        WinIntegration.cpp
        ScreenFit.cpp
        FeatureUi.cpp
        ClipboardHistory.cpp
        SymbolPicker.cpp
        TextTools.cpp
        PersonalDialogs.cpp
        HelpDialogs.cpp
        SpeechMap.cpp
        BackupManager.cpp
        LayoutJson.cpp
        OnlineSuggest.cpp
        AdvancedDialogs.cpp
        OnScreenKeyboard.cpp
        OskLayouts.cpp
        OskPaint.cpp
        TopBarView.cpp
        TopBarSettings.cpp
        LayoutEditorDialog.cpp
        images.qrc
        splash.qrc
        sounds.qrc)

set(SRC_MAIN main.cpp
        Layout.cpp
        LayoutConverter.cpp
        LayoutConverter.h
        SingleInstance.cpp
        AvroPhonetic.cpp)

# 1.4.0: the personal word list and snippets are shared with the engine.
include_directories(../engine/common ../engine/fcitx)

if(WIN32)
    list(APPEND SRC_MAIN ../engine/windows/WinInputEngine.cpp ../engine/windows/WinInputEngine.h)
    # Start with Windows for the MSIX (Store) build: C++/WinRT StartupTask.
    list(APPEND SRC_MAIN WinStartupTask.cpp)
    # C++/WinRT needs C++20 coroutines (its C++17 path uses the removed
    # <experimental/coroutine>); only this file is built as C++20.
    set_source_files_properties(WinStartupTask.cpp PROPERTIES
        COMPILE_OPTIONS "/std:c++20;/permissive-;/bigobj;/EHsc"
        COMPILE_DEFINITIONS "_SILENCE_EXPERIMENTAL_COROUTINE_DEPRECATION_WARNINGS")
    include_directories(../engine/riti/include ../engine/common ../engine/fcitx)
    # Application icon (Explorer, Start menu, shortcuts, taskbar) and
    # version information embedded in MatraKi.exe.
    set(MATRAKI_ICO_PATH "${CMAKE_CURRENT_SOURCE_DIR}/matraki.ico")
    configure_file(matraki.rc.in "${CMAKE_CURRENT_BINARY_DIR}/matraki.rc" @ONLY)
    list(APPEND SRC_MAIN "${CMAKE_CURRENT_BINARY_DIR}/matraki.rc")
    message(STATUS "Windows resources: ${CMAKE_CURRENT_BINARY_DIR}/matraki.rc (icon ${MATRAKI_ICO_PATH})")
endif()

# 1.6.3: Linux / macOS bridge to the system input method, key sending,
# global shortcuts, autostart and floating panels.
if(APPLE)
    list(APPEND SRC_GUI PlatformBridgeMac.mm)
else()
    list(APPEND SRC_GUI PlatformBridge.cpp)
endif()

add_executable(matraki-gui ${SRC_MAIN} ${SRC_GUI})
target_link_libraries(matraki-gui libShared 3rdParty Qt5::Widgets Qt5::Network ${ZSTD_LIBRARIES})
# 1.7.0: offline voice typing (tinyasr). On Windows this library carries
# riti as well, so riti is not linked separately there.
target_link_libraries(matraki-gui matraki_asr)

if(Qt5Multimedia_FOUND)
    target_link_libraries(matraki-gui Qt5::Multimedia)
    target_compile_definitions(matraki-gui PRIVATE MATRAKI_HAVE_QTMULTIMEDIA)
endif()

if(APPLE)
    find_library(MATRAKI_APPKIT AppKit REQUIRED)
    find_library(MATRAKI_CARBON Carbon REQUIRED)
    find_library(MATRAKI_APPSERVICES ApplicationServices REQUIRED)
    target_link_libraries(matraki-gui ${MATRAKI_APPKIT} ${MATRAKI_CARBON} ${MATRAKI_APPSERVICES})
elseif(NOT WIN32)
    find_package(Qt5 COMPONENTS DBus REQUIRED)
    target_link_libraries(matraki-gui Qt5::DBus)
    find_package(X11)
    if(X11_FOUND AND X11_XTest_FOUND)
        target_include_directories(matraki-gui PRIVATE ${X11_INCLUDE_DIR})
        target_link_libraries(matraki-gui ${X11_LIBRARIES} ${X11_XTest_LIB})
        target_compile_definitions(matraki-gui PRIVATE MATRAKI_HAVE_X11)
        message(STATUS "Linux bridge: X11 + XTest (on-screen keyboard keys, global shortcuts)")
    else()
        message(STATUS "Linux bridge: no X11/XTest headers; key sending falls back to xdotool / wtype / ydotool")
    endif()
endif()

if(WIN32)
    target_link_libraries(matraki-gui user32 crypt32 oleacc ole32 oleaut32 uuid ws2_32 userenv bcrypt ntdll advapi32 synchronization windowsapp)
    set_target_properties(matraki-gui PROPERTIES
        WIN32_EXECUTABLE TRUE
        OUTPUT_NAME "MatraKi"
    )
elseif(APPLE)
    set_target_properties(matraki-gui PROPERTIES
        MACOSX_BUNDLE TRUE
        OUTPUT_NAME "MatraKi"
        MACOSX_BUNDLE_BUNDLE_NAME "MatraKi"
        MACOSX_BUNDLE_GUI_IDENTIFIER "com.matraki.keyboard"
        MACOSX_BUNDLE_INFO_PLIST "${CMAKE_SOURCE_DIR}/cmake/MatraKiInfo.plist.in"
    )
endif()

install(TARGETS matraki-gui
        RUNTIME DESTINATION ${PROJECT_DATADIR}
        BUNDLE DESTINATION .)

# Unit test for the spoken-command parser: cmake -DMATRAKI_BUILD_TESTS=ON
option(MATRAKI_BUILD_TESTS "Build MatraKi unit tests" OFF)
if(MATRAKI_BUILD_TESTS)
    add_executable(voice-commands-test tests/VoiceCommandsTest.cpp VoiceCommands.cpp)
    target_link_libraries(voice-commands-test Qt5::Core)
    add_test(NAME voice-commands COMMAND voice-commands-test)
    # 1.5.1: candidate selection rules + suggestion text shortening.
    add_executable(candidate-logic-test tests/CandidateLogicTest.cpp)
    target_link_libraries(candidate-logic-test Qt5::Core)
    add_test(NAME candidate-logic COMMAND candidate-logic-test)
    # 1.5.1: shared input core (riti index guard, snippet state).
    if(NOT WIN32 AND NOT APPLE)
        add_executable(core-engine-test tests/CoreEngineTest.cpp)
        target_include_directories(core-engine-test PRIVATE ../engine/riti/include ../engine/common ../engine/fcitx)
        target_link_libraries(core-engine-test riti pthread dl m)
        add_test(NAME core-engine COMMAND core-engine-test ${CMAKE_SOURCE_DIR}/data)
    endif()
    # 1.6.0: recency, recent sentences, speech map, backup, layout JSON,
    # Google / Gemini parsing (fixtures, no network), spelling corrections.
    add_executable(smart-features-test tests/SmartFeaturesTest.cpp SpeechMap.cpp BackupManager.cpp
            LayoutJson.cpp OnlineSuggest.cpp)
    target_include_directories(smart-features-test PRIVATE ../shared)
    target_link_libraries(smart-features-test libShared Qt5::Core Qt5::Network)
    if(WIN32)
        target_link_libraries(smart-features-test crypt32)
    endif()
    add_test(NAME smart-features COMMAND smart-features-test ${CMAKE_SOURCE_DIR}/data ${CMAKE_CURRENT_SOURCE_DIR}/tests/fixtures)
    # 1.6.1: on-screen keyboard layout maps (all 47 keys, Shift too) and the
    # theme registry (ids, groups, legend contrast).
    add_executable(osk-test tests/OskTest.cpp OskLayouts.cpp LayoutJson.cpp)
    target_link_libraries(osk-test Qt5::Core Qt5::Gui)
    add_test(NAME osk COMMAND osk-test ${CMAKE_SOURCE_DIR}/data)
    # 1.6.2: floating top bar settings (save / load, per display scale,
    # repairs, migration) and its themes from the OSK registry.
    add_executable(topbar-test tests/TopBarTest.cpp)
    target_link_libraries(topbar-test Qt5::Core Qt5::Gui)
    add_test(NAME topbar COMMAND topbar-test)
    # 1.7.0: offline voice typing — downloads the pinned Bangla model with
    # the app's own downloader (size + SHA-256 check, gunzip), loads it and
    # transcribes FLEURS clips; prints the text and WER. Needs the internet,
    # so it is not part of ctest: run it by hand / in CI:
    #   offline-asr-test <model dir> <fixtures dir>
    add_executable(offline-asr-test tests/OfflineAsrTest.cpp OfflineAsr.cpp)
    target_link_libraries(offline-asr-test Qt5::Core Qt5::Network matraki_asr)
endif()
