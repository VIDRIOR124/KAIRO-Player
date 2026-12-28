cmake_minimum_required(VERSION 3.22)
project(KAIROPlayerQt LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)

find_package(Qt6 REQUIRED COMPONENTS Core Gui Qml Quick QuickControls2)

set(REPO_ROOT "${CMAKE_CURRENT_LIST_DIR}/..")
set(WIN_ROOT  "${REPO_ROOT}/windows")
set(AND_CPP   "${REPO_ROOT}/android/app/src/main/cpp")

set(SQLITE3_SOURCES
    "${WIN_ROOT}/third_party/sqlite3/sqlite3.c"
)

set_source_files_properties(${SQLITE3_SOURCES} PROPERTIES
    COMPILE_OPTIONS "-O2;-DSQLITE_ENABLE_FTS5=1;-DSQLITE_THREADSAFE=1;-DSQLITE_OMIT_LOAD_EXTENSION=1;-Wno-unused-parameter;-Wno-sign-compare"
)

set(DSTDEC_SOURCES
    "${AND_CPP}/third_party/dstdec/ccp_calc.c"
    "${AND_CPP}/third_party/dstdec/dst_ac.c"
    "${AND_CPP}/third_party/dstdec/dst_data.c"
    "${AND_CPP}/third_party/dstdec/dst_fram.c"
    "${AND_CPP}/third_party/dstdec/dst_init.c"
    "${AND_CPP}/third_party/dstdec/unpack_dst.c"
)

set_source_files_properties(${DSTDEC_SOURCES} PROPERTIES
    COMPILE_OPTIONS "-O3"
)

set(KAIRO_CORE_CXX
    "${AND_CPP}/audio/parametric_eq.cpp"
    "${AND_CPP}/dsd/dsf_reader.cpp"
    "${AND_CPP}/dsd/dff_reader.cpp"
    "${AND_CPP}/dsd/sacd_iso_reader.cpp"
    "${AND_CPP}/dsd/dop_packer.cpp"
    "${WIN_ROOT}/src/desktop_logging.cpp"
    "${WIN_ROOT}/src/wasapi_output.cpp"
    "${WIN_ROOT}/src/asio_output.cpp"
    "${WIN_ROOT}/src/desktop_audio_engine.cpp"
    "${WIN_ROOT}/src/library_manager.cpp"
    "${WIN_ROOT}/src/autoeq_db.cpp"
    "${WIN_ROOT}/src/discord_rpc.cpp"
    "${WIN_ROOT}/src/lastfm_scrobbler.cpp"
    "${WIN_ROOT}/src/win_smtc.cpp"
    "${WIN_ROOT}/src/app_backend.cpp"
)

# Apply Win32/POSIX compat header and KAIRO defines strictly to KAIRO core sources
# so Qt headers and AUTOMOC outputs stay completely clean.
set_source_files_properties(${KAIRO_CORE_CXX} PROPERTIES
    COMPILE_OPTIONS "-O3;-D_FILE_OFFSET_BITS=64;-DUNICODE;-D_UNICODE;-Wno-unused-parameter;-Wno-missing-field-initializers;-include;${WIN_ROOT}/include_compat/win_posix_compat.h"
)

set(QT_SOURCES
    "${CMAKE_CURRENT_LIST_DIR}/src/main.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_art_provider.h"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_art_provider.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_tonal_palette.h"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_tonal_palette.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_waveform_item.h"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_waveform_item.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_blurred_text_item.h"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_blurred_text_item.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_qt_bridge.h"
    "${CMAKE_CURRENT_LIST_DIR}/src/kairo_qt_bridge.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/qml.qrc"
    "${CMAKE_CURRENT_LIST_DIR}/fonts.qrc"
)

set(ICON_RC "")
if(WIN32 AND EXISTS "${WIN_ROOT}/res/app_icon.rc")
    enable_language(RC)
    set(ICON_RC "${WIN_ROOT}/res/app_icon.rc")
endif()

add_executable(KAIROPlayerQt WIN32
    ${SQLITE3_SOURCES}
    ${DSTDEC_SOURCES}
    ${KAIRO_CORE_CXX}
    ${QT_SOURCES}
    ${ICON_RC}
)

target_include_directories(KAIROPlayerQt PRIVATE
    "${CMAKE_CURRENT_LIST_DIR}/src"
    "${WIN_ROOT}/src"
    "${WIN_ROOT}/third_party"
    "${WIN_ROOT}/third_party/sqlite3"
    "${WIN_ROOT}/include_compat"
    "${WIN_ROOT}/res"
    "${AND_CPP}"
    "${AND_CPP}/audio"
    "${AND_CPP}/dsd"
    "${AND_CPP}/third_party"
    "${AND_CPP}/third_party/dstdec"
)

target_compile_options(KAIROPlayerQt PRIVATE
    $<$<COMPILE_LANGUAGE:CXX>:-O3>
    $<$<COMPILE_LANGUAGE:CXX>:-Wno-unused-parameter>
)

target_compile_definitions(KAIROPlayerQt PRIVATE
    UNICODE
    _UNICODE
    NOMINMAX
    WIN32_LEAN_AND_MEAN
)

target_link_libraries(KAIROPlayerQt PRIVATE
    Qt6::Core
    Qt6::Gui
    Qt6::Qml
    Qt6::Quick
    Qt6::QuickControls2
)

if(WIN32)
    target_link_libraries(KAIROPlayerQt PRIVATE
        ole32
        oleaut32
        uuid
        mfplat
        mfreadwrite
        mfuuid
        propsys
        advapi32
        user32
        gdi32
        dwmapi
        shell32
        ws2_32
        iphlpapi
        winhttp
        winmm
        windowscodecs
        bcrypt
    )
endif()

set_target_properties(KAIROPlayerQt PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_LIST_DIR}/dist"
)
