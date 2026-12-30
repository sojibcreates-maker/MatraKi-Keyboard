# 1.6.3: everything the Linux packages (.deb / .rpm) and the AppImage
# install besides the binaries (frontend: matraki-gui, engine/fcitx:
# matraki.so, engine/ibus: ibus-matraki).
#
#   /usr/share/matraki-keyboard/data      dictionaries + language models
#   /usr/share/matraki-keyboard/layouts   keyboard layouts (phonetic + fixed)
#   /usr/bin/matraki-gui                  launcher (matraki-gui --voice …)
#   desktop file, icons, metainfo, Tiro Bangla for the fcitx5/IBus panel

set(MATRAKI_LAYOUT_FILES avrophonetic.json Probhat.json National_Jatiya.json Munir_Optima.json
    Borno.json Avro_Easy.json Bijoy.json Unijoy.json InScript.json)
foreach(f ${MATRAKI_LAYOUT_FILES})
    install(FILES ${CMAKE_SOURCE_DIR}/data/${f} DESTINATION ${PROJECT_DATADIR}/layouts)
endforeach()

file(GLOB MATRAKI_DATA_JSON RELATIVE ${CMAKE_SOURCE_DIR}/data ${CMAKE_SOURCE_DIR}/data/*.json)
foreach(f ${MATRAKI_DATA_JSON})
    list(FIND MATRAKI_LAYOUT_FILES ${f} _is_layout)
    if (_is_layout EQUAL -1)
        install(FILES ${CMAKE_SOURCE_DIR}/data/${f} DESTINATION ${PROJECT_DATADIR}/data)
    endif()
endforeach()

install(FILES ${CMAKE_SOURCE_DIR}/data/32.png DESTINATION ${PROJECT_DATADIR}/icons RENAME MatraKi.png)
install(FILES ${CMAKE_SOURCE_DIR}/data/1024.png DESTINATION ${DATADIR}/pixmaps RENAME matraki-keyboard.png)
foreach(sz 16 32 48 128 512 1024)
    install(FILES ${CMAKE_SOURCE_DIR}/data/${sz}.png
            DESTINATION ${DATADIR}/icons/hicolor/${sz}x${sz}/apps RENAME matraki-keyboard.png)
    # the fcitx5 input method entry uses Icon=matraki
    install(FILES ${CMAKE_SOURCE_DIR}/data/${sz}.png
            DESTINATION ${DATADIR}/icons/hicolor/${sz}x${sz}/apps RENAME matraki.png)
endforeach()
install(FILES ${CMAKE_SOURCE_DIR}/data/matraki.svg DESTINATION ${DATADIR}/icons/hicolor/scalable/apps RENAME matraki-keyboard.svg)

configure_file(${CMAKE_SOURCE_DIR}/data/matraki-keyboard.desktop.in ${CMAKE_BINARY_DIR}/data/matraki-keyboard.desktop @ONLY)
install(FILES ${CMAKE_BINARY_DIR}/data/matraki-keyboard.desktop DESTINATION ${DATADIR}/applications)
install(FILES ${CMAKE_SOURCE_DIR}/data/io.github.matraki.keyboard.metainfo.xml DESTINATION ${DATADIR}/metainfo)

install(FILES ${CMAKE_SOURCE_DIR}/src/frontend/fonts/TiroBangla-Regular.ttf
              ${CMAKE_SOURCE_DIR}/src/frontend/fonts/TiroBangla-Italic.ttf
        DESTINATION ${DATADIR}/fonts/truetype/tirobangla)

file(WRITE ${CMAKE_BINARY_DIR}/matraki-gui.sh "#!/bin/sh\nexec ${PROJECT_DATADIR}/matraki-gui \"$@\"\n")
install(PROGRAMS ${CMAKE_BINARY_DIR}/matraki-gui.sh DESTINATION bin RENAME matraki-gui)
