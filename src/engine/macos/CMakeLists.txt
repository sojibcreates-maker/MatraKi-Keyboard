if(APPLE)
    add_executable(MatraKiIM MACOSX_BUNDLE
        MatraKiIM.mm
    )
    configure_file(${CMAKE_CURRENT_SOURCE_DIR}/Info.plist.in ${CMAKE_CURRENT_BINARY_DIR}/Info.plist @ONLY)
    set_target_properties(MatraKiIM PROPERTIES
        MACOSX_BUNDLE_INFO_PLIST "${CMAKE_CURRENT_BINARY_DIR}/Info.plist"
        OUTPUT_NAME "MatraKiIM"
    )
    target_include_directories(MatraKiIM PRIVATE
        "${CMAKE_SOURCE_DIR}/src/engine/riti/include"
        "${CMAKE_SOURCE_DIR}/src/engine/common"
        "${CMAKE_SOURCE_DIR}/src/engine/fcitx"
    )
    find_library(COCOA_LIB Cocoa REQUIRED)
    find_library(IMK_LIB InputMethodKit REQUIRED)
    find_library(SECURITY_LIB Security REQUIRED)
    find_library(COREFOUNDATION_LIB CoreFoundation REQUIRED)
    target_link_libraries(MatraKiIM PRIVATE
        riti
        ${COCOA_LIB}
        ${IMK_LIB}
        ${SECURITY_LIB}
        ${COREFOUNDATION_LIB}
    )
endif()
