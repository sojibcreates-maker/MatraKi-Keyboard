# 1.7.0: offline voice typing. One Rust static library with tinyasr's C API
# (vendored in ../tinyasr, see PINNED.txt) and a gzip unpacker for the
# downloaded model. On Windows riti is linked into it too (feature "riti"):
# the GUI there runs the typing engine in-process, and two Rust static
# libraries in one MSVC link clash on their copies of std.
#
# Always built in release mode: an unoptimised tinyasr is far too slow to
# recognise speech in real time.

execute_process(COMMAND ${RUSTC_EXECUTABLE} --version --verbose OUTPUT_VARIABLE MK_ASR_RUSTC OUTPUT_STRIP_TRAILING_WHITESPACE)
string(REGEX MATCH "host: [^\n]+" MK_ASR_HOST "${MK_ASR_RUSTC}")
string(REPLACE "host: " "" MK_ASR_TRIPLE "${MK_ASR_HOST}")
if(DEFINED ENV{RUST_TARGET})
    set(MK_ASR_TRIPLE $ENV{RUST_TARGET})
endif()
message(STATUS "matraki-asr (tinyasr) Rust target: ${MK_ASR_TRIPLE}")

set(MK_ASR_CARGO_ARGS build --release --target ${MK_ASR_TRIPLE})
if(WIN32)
    list(APPEND MK_ASR_CARGO_ARGS --features riti)
endif()
set(MK_ASR_TARGET_DIR ${CMAKE_CURRENT_BINARY_DIR})
set(MK_ASR_LIB "${MK_ASR_TARGET_DIR}/${MK_ASR_TRIPLE}/release/${CMAKE_STATIC_LIBRARY_PREFIX}matraki_asr${CMAKE_STATIC_LIBRARY_SUFFIX}")

file(GLOB_RECURSE MK_ASR_SOURCES
    ${CMAKE_CURRENT_SOURCE_DIR}/src/*.rs
    ${CMAKE_CURRENT_SOURCE_DIR}/Cargo.toml
    ${CMAKE_CURRENT_SOURCE_DIR}/../tinyasr/src/*.rs)
if(WIN32)
    file(GLOB_RECURSE MK_ASR_RITI_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/../riti/src/*.rs)
    list(APPEND MK_ASR_SOURCES ${MK_ASR_RITI_SOURCES})
endif()

add_custom_command(
    OUTPUT ${MK_ASR_LIB}
    COMMAND ${CMAKE_COMMAND} -E env "CARGO_TARGET_DIR=${MK_ASR_TARGET_DIR}" ${CARGO_EXECUTABLE} ${MK_ASR_CARGO_ARGS}
    WORKING_DIRECTORY ${CMAKE_CURRENT_SOURCE_DIR}
    DEPENDS ${MK_ASR_SOURCES}
    COMMENT "cargo: matraki-asr (tinyasr offline speech recognition)"
    VERBATIM)
add_custom_target(matraki_asr_target ALL DEPENDS ${MK_ASR_LIB})

add_library(matraki_asr STATIC IMPORTED GLOBAL)
add_dependencies(matraki_asr matraki_asr_target)
set_target_properties(matraki_asr PROPERTIES
    IMPORTED_LOCATION ${MK_ASR_LIB}
    INTERFACE_INCLUDE_DIRECTORIES "${CMAKE_CURRENT_SOURCE_DIR}/../tinyasr/include")
if(WIN32)
    set_property(TARGET matraki_asr PROPERTY INTERFACE_LINK_LIBRARIES
        kernel32 advapi32 ntdll userenv ws2_32 bcrypt dbghelp synchronization)
elseif(APPLE)
    set_property(TARGET matraki_asr PROPERTY INTERFACE_LINK_LIBRARIES "-lc;-lm")
else()
    set_property(TARGET matraki_asr PROPERTY INTERFACE_LINK_LIBRARIES "pthread;dl;m")
endif()
