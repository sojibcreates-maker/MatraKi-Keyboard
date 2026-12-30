include_directories(../riti/include ../../shared ${IBUS_INCLUDE_DIRS})
add_executable(ibus-matraki main.cpp)
target_link_libraries(ibus-matraki riti libShared Qt5::Core ${IBUS_LIBRARIES} dl pthread)

## Configure the files
configure_file(${CMAKE_SOURCE_DIR}/data/matraki.xml.in ${CMAKE_BINARY_DIR}/data/matraki.xml)

## Install things (icons, layouts, data, desktop file: cmake/LinuxInstall.cmake)
install(FILES ${CMAKE_BINARY_DIR}/data/matraki.xml
        DESTINATION "${DATADIR}/ibus/component")

install(TARGETS ibus-matraki
        RUNTIME DESTINATION ${PROJECT_DATADIR})
