## Include subdirectories (riti first: the fcitx5 add-on links it)
add_subdirectory(riti)
# 1.7.0: tinyasr offline voice typing (+ riti on Windows), one static library
add_subdirectory(matraki-asr)

## Platform depended things
if (OS_LINUX)
    ## Platform is Linux
    if (ENABLE_IBUS)
        add_subdirectory(ibus)
    endif()
    # 1.6.3: the fcitx5 add-on (default Linux engine: Deepin 23, Ubuntu,
    # Debian, Fedora with fcitx5).
    option(ENABLE_FCITX "Build the fcitx5 add-on" OFF)
    if (ENABLE_FCITX)
        add_subdirectory(fcitx)
    endif()
endif (OS_LINUX)


if (APPLE)
    add_subdirectory(macos)
endif (APPLE)
