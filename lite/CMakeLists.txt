# MatraKi Keyboard Lite — small build for Windows 7 SP1 / 8 / 8.1 (x86, x64).
# Separate project: the main build (top-level CMakeLists.txt) is not touched.
#
#   cargo +1.77.2 build --release --target <triple>   (in src/engine/riti,
#       with lite/riti/Cargo.lock copied next to Cargo.toml)
#   cmake -S lite -B build-lite -DLITE_RITI_LIB=<path to riti.lib / libriti.a>
#
# -DMATRAKI_LITE_ENGINE=OFF builds the interface only (no riti, no typing):
# used on Linux for the screenshots.
cmake_minimum_required(VERSION 3.16)

file(STRINGS "${CMAKE_CURRENT_SOURCE_DIR}/version.txt" LITE_VERSION LIMIT_COUNT 1 REGEX "^.+")
project(MatraKiLite VERSION ${LITE_VERSION} LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)
if (NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif ()

option(MATRAKI_LITE_ENGINE "Link the riti typing engine" ON)
option(MATRAKI_LITE_TESTS "Build lite-test" ON)
set(LITE_RITI_LIB "" CACHE FILEPATH "riti static library built by cargo")

set(REPO_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/..")

find_package(Qt5 5.9 COMPONENTS Widgets REQUIRED)

if (MSVC)
    add_compile_options(/utf-8 /W3)
    # Windows 7 is the oldest target: the SDK headers then hide newer API
    # (anything newer is loaded at run time with GetProcAddress).
    add_compile_definitions(_WIN32_WINNT=0x0601 WINVER=0x0601 NTDDI_VERSION=0x06010000
                            WIN32_LEAN_AND_MEAN NOMINMAX UNICODE _UNICODE)
    set(CMAKE_CXX_FLAGS_RELEASE "/O1 /Gy /Gw /DNDEBUG")
    set(CMAKE_C_FLAGS_RELEASE "/O1 /Gy /Gw /DNDEBUG")
    string(APPEND CMAKE_EXE_LINKER_FLAGS_RELEASE " /OPT:REF /OPT:ICF")
elseif (CMAKE_CXX_COMPILER_ID MATCHES "GNU|Clang")
    set(CMAKE_CXX_FLAGS_RELEASE "-O2 -DNDEBUG")
endif ()

add_compile_definitions(LITE_VERSION="${PROJECT_VERSION}")

if (MATRAKI_LITE_ENGINE)
    if (NOT LITE_RITI_LIB)
        message(FATAL_ERROR "MATRAKI_LITE_ENGINE=ON needs -DLITE_RITI_LIB=<riti static library>")
    endif ()
    add_library(riti STATIC IMPORTED)
    set_target_properties(riti PROPERTIES IMPORTED_LOCATION "${LITE_RITI_LIB}")
    if (WIN32)
        # Native libraries of a Rust 1.77 staticlib (cargo --print
        # native-static-libs). No synchronization.lib: Rust <= 1.77 loads
        # WaitOnAddress at run time, so Windows 7 keeps working.
        set(RITI_NATIVE advapi32 bcrypt kernel32 ntdll userenv ws2_32)
    else ()
        set(RITI_NATIVE pthread dl m)
    endif ()
    add_library(lite_engine STATIC src/LiteTyper.cpp)
    target_include_directories(lite_engine PUBLIC src
            ${REPO_ROOT}/src/engine/riti/include ${REPO_ROOT}/src/engine/common ${REPO_ROOT}/src/engine/windows)
    target_link_libraries(lite_engine PUBLIC Qt5::Core riti ${RITI_NATIVE})
    target_compile_definitions(lite_engine PUBLIC LITE_WITH_ENGINE)
endif ()

set(LITE_SRC
        src/main.cpp
        src/LiteApp.cpp
        src/LiteBar.cpp
        src/LitePopup.cpp
        src/LiteSettings.cpp
        src/LiteStyle.cpp
        src/LiteConfig.cpp
        src/LiteEngine.cpp
        src/lite.qrc
        # 1.1: the shapla launch splash, shared with the desktop app
        ${REPO_ROOT}/src/frontend/MatraKiSplash.cpp
        ${REPO_ROOT}/src/frontend/splash.qrc)

if (WIN32)
    configure_file(src/lite.rc.in "${CMAKE_CURRENT_BINARY_DIR}/lite.rc" @ONLY)
    list(APPEND LITE_SRC "${CMAKE_CURRENT_BINARY_DIR}/lite.rc")
endif ()

add_executable(matraki-lite ${LITE_SRC})
target_include_directories(matraki-lite PRIVATE src)
target_link_libraries(matraki-lite PRIVATE Qt5::Widgets)
if (MATRAKI_LITE_ENGINE)
    target_link_libraries(matraki-lite PRIVATE lite_engine)
endif ()
if (WIN32)
    target_link_libraries(matraki-lite PRIVATE user32 oleacc ole32 oleaut32 uuid advapi32)
    set_target_properties(matraki-lite PROPERTIES WIN32_EXECUTABLE TRUE OUTPUT_NAME "MatraKiLite")
endif ()

if (MATRAKI_LITE_TESTS)
    enable_testing()
    add_executable(lite-test tests/LiteTest.cpp)
    target_include_directories(lite-test PRIVATE src)
    target_link_libraries(lite-test PRIVATE Qt5::Core)
    if (MATRAKI_LITE_ENGINE)
        target_link_libraries(lite-test PRIVATE lite_engine)
    endif ()
    set(LITE_TEST_DATA "" CACHE PATH "prepared data folder for lite-test")
    add_test(NAME lite COMMAND lite-test ${LITE_TEST_DATA})
endif ()
