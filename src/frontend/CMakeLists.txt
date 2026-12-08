include_directories(../shared 3rdParty ${ZSTD_INCLUDE_DIRS})
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTOUIC ON)
set(CMAKE_AUTORCC ON)
set(CMAKE_INCLUDE_CURRENT_DIR ON)

add_subdirectory(3rdParty)

set(SRC_GUI TopBar.cpp
        ThemeManager.cpp
        MatraKiIcons.cpp
        MatraKiLogo.cpp
        MatraKiMenu.cpp
        MatraKiToggle.cpp
        MatraKiUpdater.cpp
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
        images.qrc)

set(SRC_MAIN main.cpp
        Layout.cpp
        LayoutConverter.cpp
        LayoutConverter.h
        SingleInstance.cpp
        AvroPhonetic.cpp)

if(WIN32)
    list(APPEND SRC_MAIN ../engine/windows/WinInputEngine.cpp ../engine/windows/WinInputEngine.h)
    include_directories(../engine/riti/include ../engine/common ../engine/fcitx)
endif()

add_executable(matraki-gui ${SRC_MAIN} ${SRC_GUI})
target_link_libraries(matraki-gui libShared 3rdParty Qt5::Widgets Qt5::Network ${ZSTD_LIBRARIES})

if(WIN32)
    target_link_libraries(matraki-gui riti user32 ws2_32 userenv bcrypt ntdll advapi32 synchronization)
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
    )
endif()

install(TARGETS matraki-gui
        RUNTIME DESTINATION ${PROJECT_DATADIR}
        BUNDLE DESTINATION .)
