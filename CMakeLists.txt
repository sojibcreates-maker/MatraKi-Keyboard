cmake_minimum_required(VERSION 3.10...3.31)
set(CMAKE_MODULE_PATH "${CMAKE_SOURCE_DIR}/cmake")

file(STRINGS "${CMAKE_SOURCE_DIR}/version.txt" VERSION_STRING LIMIT_COUNT 1 REGEX "^.+")
project("MatraKi-Keyboard" VERSION ${VERSION_STRING})
set(APP_NAME "MatraKi-Keyboard")

## Set versions
add_definitions(-DPROJECT_VERSION="${PROJECT_VERSION}")

## Set Compiler Standard
set(CMAKE_CXX_STANDARD 17)

find_package(Rust REQUIRED)
include(CMakeCargo)

find_package(Qt5 COMPONENTS Widgets Network REQUIRED)

# Native microphone capture for voice typing. Required on Windows and macOS;
# optional on Linux, where voice typing falls back to ALSA's `arecord`.
if (WIN32 OR APPLE)
    find_package(Qt5Multimedia REQUIRED)
else ()
    find_package(Qt5Multimedia QUIET)
endif ()
if (Qt5Multimedia_FOUND)
    message(STATUS "Voice typing: Qt Multimedia capture enabled")
else ()
    message(STATUS "Voice typing: Qt Multimedia not found, using arecord fallback")
endif ()

# Get system information. WIN32 and APPLE are defined by CMake
if (CMAKE_SYSTEM_NAME STREQUAL "Linux")
    set(OS_LINUX 1)
endif (CMAKE_SYSTEM_NAME STREQUAL "Linux")

# Set build type to "Release" if user did not specify any build type yet
# Other possible values: Debug, Release, RelWithDebInfo and MinSizeRel
if (NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif (NOT CMAKE_BUILD_TYPE)

# Compiler Optimization Flags
if (CMAKE_CXX_COMPILER_ID MATCHES "GNU|Clang")
    set(CMAKE_CXX_FLAGS_RELEASE "-O3 -DNDEBUG -pipe -fomit-frame-pointer")
elseif (MSVC)
    add_compile_options(/utf-8)
    # Release: full speed optimisation, function-level linking and dead code
    # removal; whole program optimisation (LTCG) can be turned off with
    # -DMATRAKI_MSVC_LTCG=OFF.
    option(MATRAKI_MSVC_LTCG "Use /GL + /LTCG for MSVC release builds" ON)
    set(CMAKE_CXX_FLAGS_RELEASE "/O2 /Ob2 /Oi /Gy /Gw /DNDEBUG")
    set(CMAKE_C_FLAGS_RELEASE "/O2 /Ob2 /Oi /Gy /Gw /DNDEBUG")
    set(MATRAKI_MSVC_LINK_RELEASE "/OPT:REF /OPT:ICF")
    if (MATRAKI_MSVC_LTCG)
        string(APPEND CMAKE_CXX_FLAGS_RELEASE " /GL")
        string(APPEND CMAKE_C_FLAGS_RELEASE " /GL")
        string(APPEND MATRAKI_MSVC_LINK_RELEASE " /LTCG")
    endif ()
    string(APPEND CMAKE_EXE_LINKER_FLAGS_RELEASE " ${MATRAKI_MSVC_LINK_RELEASE}")
endif ()

if (CMAKE_BUILD_TYPE STREQUAL "Debug")
    add_definitions(-DDEBUG)
endif (CMAKE_BUILD_TYPE STREQUAL "Debug")

# Sanity check our source directory to make sure that we are not trying to
# generate an in-tree build (it pollutes the source tree with a lot of CMake
# related files).
if (CMAKE_SOURCE_DIR STREQUAL CMAKE_BINARY_DIR)
    message(FATAL_ERROR "In-source builds are not allowed.\nPlease create a build directory and initiate cmake from there.")
endif ()

# For Linux.
if (OS_LINUX)
    ## Additions for Linux ##

    # Generate compile_commands.json to satisfy vscode linux configuration
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)

    ## Set Directories for installing and storing files
    set(CMAKE_INSTALL_PREFIX "/usr")
    set(DATADIR "${CMAKE_INSTALL_PREFIX}/share")
    set(PROJECT_DATADIR "${DATADIR}/matraki-keyboard")
    add_definitions(-DPROJECT_DATADIR="${PROJECT_DATADIR}")

    include(FindPkgConfig)
    find_package(PkgConfig)
    ## Find iBus ##
    option(ENABLE_IBUS "Build ibus engine" OFF)
    if (ENABLE_IBUS)
        pkg_check_modules(IBUS REQUIRED ibus-1.0)
    endif()
    ## Find zstd ##
    pkg_check_modules(ZSTD REQUIRED libzstd)
else ()
    set(PROJECT_DATADIR "data")
    add_definitions(-DPROJECT_DATADIR="${PROJECT_DATADIR}")
    find_package(zstd CONFIG QUIET)
    if (TARGET zstd::libzstd_shared)
        set(ZSTD_LIBRARIES zstd::libzstd_shared)
    elseif (TARGET zstd::libzstd_static)
        set(ZSTD_LIBRARIES zstd::libzstd_static)
    else ()
        find_package(PkgConfig QUIET)
        if (PkgConfig_FOUND)
            pkg_check_modules(ZSTD libzstd)
        endif()
        if (NOT ZSTD_FOUND)
            find_path(ZSTD_INCLUDE_DIRS zstd.h)
            find_library(ZSTD_LIBRARIES NAMES zstd zstd_static libzstd)
        endif()
    endif()
endif (OS_LINUX)

if(MATRAKI_BUILD_TESTS)
    enable_testing()
endif()
add_subdirectory(src/engine)
add_subdirectory(src/frontend)
add_subdirectory(src/shared)

# uninstall target
if (NOT TARGET uninstall)
    configure_file(
            "${CMAKE_MODULE_PATH}/cmake_uninstall.cmake.in"
            "${CMAKE_CURRENT_BINARY_DIR}/cmake_uninstall.cmake"
            IMMEDIATE @ONLY)

    add_custom_target(uninstall
            COMMAND ${CMAKE_COMMAND} -P ${CMAKE_CURRENT_BINARY_DIR}/cmake_uninstall.cmake)
endif ()


if (OS_LINUX)
    include(cmake/LinuxInstall.cmake)
endif ()

# 1.6.3: Linux packages (cpack -G DEB / RPM). Built on Ubuntu 22.04
# (glibc 2.35, Qt 5.15): Deepin 23, Debian 12+, Ubuntu 22.04+, Linux Mint
# 21+, Fedora 39+. Typing engine: the fcitx5 add-on (Deepin's default) and
# the IBus engine; the app talks to whichever is running.
set(CPACK_PACKAGE_NAME "matraki-keyboard")
set(CPACK_PACKAGE_DESCRIPTION_SUMMARY "MatraKi Bangla keyboard: fcitx5/IBus engine, top bar, on-screen keyboard, voice typing")
set(CPACK_PACKAGE_VENDOR "Md Sojib Hossain")
set(CPACK_PACKAGE_CONTACT "Md Sojib Hossain <matraki@users.noreply.github.com>")
set(CPACK_DEBIAN_PACKAGE_MAINTAINER "Md Sojib Hossain <matraki@users.noreply.github.com>")
set(CPACK_PACKAGE_DESCRIPTION_FILE "${CMAKE_SOURCE_DIR}/packaging/linux/description.txt")
set(CPACK_RESOURCE_FILE_LICENSE "${CMAKE_SOURCE_DIR}/LICENSE")
set(CPACK_PACKAGE_VERSION_MAJOR "${PROJECT_VERSION_MAJOR}")
set(CPACK_PACKAGE_VERSION_MINOR "${PROJECT_VERSION_MINOR}")
set(CPACK_PACKAGE_VERSION_PATCH "${PROJECT_VERSION_PATCH}")
set(CPACK_PACKAGE_VERSION "${PROJECT_VERSION}")
set(CPACK_STRIP_FILES TRUE)
set(CPACK_PACKAGING_INSTALL_PREFIX "/usr")

set(CPACK_DEBIAN_PACKAGE_NAME "matraki-keyboard")
set(CPACK_DEBIAN_FILE_NAME DEB-DEFAULT)
set(CPACK_DEBIAN_PACKAGE_HOMEPAGE "https://sojibcreates-maker.github.io/MatraKi-Keyboard/")
set(CPACK_DEBIAN_PACKAGE_SECTION "utils")
set(CPACK_DEBIAN_PACKAGE_SHLIBDEPS ON)
set(CPACK_DEBIAN_PACKAGE_DEPENDS "fcitx5 | ibus, libqt5multimedia5-plugins")
set(CPACK_DEBIAN_PACKAGE_RECOMMENDS "xdotool")
set(CPACK_DEBIAN_PACKAGE_SUGGESTS "wtype, ydotool")
set(CPACK_DEBIAN_PACKAGE_REPLACES "matraki-keyboard (<< 1.6.3)")
set(CPACK_DEBIAN_PACKAGE_CONTROL_EXTRA "${CMAKE_SOURCE_DIR}/packaging/linux/postinst;${CMAKE_SOURCE_DIR}/packaging/linux/postrm")
set(CPACK_DEBIAN_PACKAGE_CONTROL_STRICT_PERMISSION TRUE)

set(CPACK_RPM_PACKAGE_NAME "matraki-keyboard")
set(CPACK_RPM_FILE_NAME RPM-DEFAULT)
set(CPACK_RPM_PACKAGE_RELEASE "1")
set(CPACK_RPM_PACKAGE_RELEASE_DIST OFF)
set(CPACK_RPM_PACKAGE_LICENSE "GPL-3.0-or-later")
set(CPACK_RPM_PACKAGE_GROUP "Applications/System")
set(CPACK_RPM_PACKAGE_URL "https://sojibcreates-maker.github.io/MatraKi-Keyboard/")
set(CPACK_RPM_PACKAGE_REQUIRES "(fcitx5 or ibus), qt5-qtmultimedia")
set(CPACK_RPM_PACKAGE_SUGGESTS "xdotool, wtype, ydotool")
set(CPACK_RPM_POST_INSTALL_SCRIPT_FILE "${CMAKE_SOURCE_DIR}/packaging/linux/postinst")
set(CPACK_RPM_POST_UNINSTALL_SCRIPT_FILE "${CMAKE_SOURCE_DIR}/packaging/linux/postrm")
# Directories owned by the distribution, not by this package
set(CPACK_RPM_EXCLUDE_FROM_AUTO_FILELIST_ADDITION
    /usr/bin /usr/share/applications /usr/share/metainfo /usr/share/pixmaps /usr/share/fonts
    /usr/share/fonts/truetype /usr/share/ibus /usr/share/ibus/component /usr/share/fcitx5
    /usr/share/fcitx5/addon /usr/share/fcitx5/inputmethod /usr/lib64 /usr/lib64/fcitx5
    /usr/lib /usr/lib/x86_64-linux-gnu /usr/lib/x86_64-linux-gnu/fcitx5
    /usr/share/icons /usr/share/icons/hicolor /usr/share/icons/hicolor/scalable /usr/share/icons/hicolor/scalable/apps)
foreach(sz 16 32 48 128 512 1024)
    list(APPEND CPACK_RPM_EXCLUDE_FROM_AUTO_FILELIST_ADDITION /usr/share/icons/hicolor/${sz}x${sz} /usr/share/icons/hicolor/${sz}x${sz}/apps)
endforeach()
include(CPack)
