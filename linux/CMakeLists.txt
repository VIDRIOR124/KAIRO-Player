cmake_minimum_required(VERSION 3.16)
project(KAIROPlayer LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(Threads REQUIRED)
find_package(PkgConfig REQUIRED)

pkg_check_modules(GTK3 REQUIRED IMPORTED_TARGET gtk+-3.0)
pkg_check_modules(WEBKIT2GTK REQUIRED IMPORTED_TARGET webkit2gtk-4.1)
pkg_check_modules(ALSA REQUIRED IMPORTED_TARGET alsa)
pkg_check_modules(CURL REQUIRED IMPORTED_TARGET libcurl)
pkg_check_modules(FFMPEG REQUIRED IMPORTED_TARGET libavformat libavcodec libswresample libavutil)

set(REPO_ROOT "${CMAKE_CURRENT_LIST_DIR}/..")
set(WIN_ROOT  "${REPO_ROOT}/windows")
set(AND_CPP   "${REPO_ROOT}/android/app/src/main/cpp")

set(DSTDEC_SOURCES
    "${AND_CPP}/third_party/dstdec/ccp_calc.c"
    "${AND_CPP}/third_party/dstdec/dst_ac.c"
    "${AND_CPP}/third_party/dstdec/dst_data.c"
    "${AND_CPP}/third_party/dstdec/dst_fram.c"
    "${AND_CPP}/third_party/dstdec/dst_init.c"
    "${AND_CPP}/third_party/dstdec/unpack_dst.c"
)

if(CMAKE_SYSTEM_PROCESSOR MATCHES "^(x86_64|AMD64|i[3-6]86)$")
    set(KAIRO_OPT_FLAGS -O3 -flto -fno-math-errno -fno-trapping-math)
else()
    set(KAIRO_OPT_FLAGS -O3 -flto -fno-math-errno -fno-trapping-math -DNO_SSE2=1)
endif()

set_source_files_properties(${DSTDEC_SOURCES} PROPERTIES
    COMPILE_OPTIONS "${KAIRO_OPT_FLAGS}"
)

set_source_files_properties("${WIN_ROOT}/third_party/sqlite3/sqlite3.c" PROPERTIES
    COMPILE_OPTIONS "-O3;-fno-math-errno;-fno-trapping-math;-DSQLITE_ENABLE_FTS5;-DSQLITE_THREADSAFE=1;-DSQLITE_OMIT_LOAD_EXTENSION;-DSQLITE_DEFAULT_MEMSTATUS=0;-DSQLITE_DEFAULT_WAL_SYNCHRONOUS=1;-Wno-unused-parameter;-Wno-unused-variable;-Wno-implicit-fallthrough"
)

add_executable(KAIROPlayer
    ${DSTDEC_SOURCES}
    "${WIN_ROOT}/third_party/sqlite3/sqlite3.c"
    "${AND_CPP}/audio/parametric_eq.cpp"
    "${AND_CPP}/dsd/dsf_reader.cpp"
    "${AND_CPP}/dsd/dff_reader.cpp"
    "${AND_CPP}/dsd/sacd_iso_reader.cpp"
    "${AND_CPP}/dsd/dop_packer.cpp"
    "${WIN_ROOT}/src/desktop_logging.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/alsa_output.cpp"
    "${WIN_ROOT}/src/desktop_audio_engine.cpp"
    "${WIN_ROOT}/src/library_manager.cpp"
    "${WIN_ROOT}/src/autoeq_db.cpp"
    "${WIN_ROOT}/src/discord_rpc.cpp"
    "${WIN_ROOT}/src/lastfm_scrobbler.cpp"
    "${WIN_ROOT}/src/app_backend.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/src/main_linux.cpp"
)

target_include_directories(KAIROPlayer PRIVATE
    "${WIN_ROOT}/src"
    "${WIN_ROOT}/third_party"
    "${WIN_ROOT}/third_party/sqlite3"
    "${WIN_ROOT}/include_compat"
    "${AND_CPP}"
    "${AND_CPP}/audio"
    "${AND_CPP}/dsd"
    "${AND_CPP}/third_party"
    "${AND_CPP}/third_party/dstdec"
)

target_compile_options(KAIROPlayer PRIVATE
    $<$<COMPILE_LANGUAGE:CXX>:-O3>
    $<$<COMPILE_LANGUAGE:CXX>:-flto>
    $<$<COMPILE_LANGUAGE:CXX>:-fno-math-errno>
    $<$<COMPILE_LANGUAGE:CXX>:-fno-trapping-math>
    $<$<COMPILE_LANGUAGE:CXX>:-D_FILE_OFFSET_BITS=64>
    $<$<COMPILE_LANGUAGE:CXX>:-Wno-unused-parameter>
    $<$<COMPILE_LANGUAGE:CXX>:-Wno-missing-field-initializers>
    $<$<COMPILE_LANGUAGE:CXX>:SHELL:-include ${WIN_ROOT}/include_compat/win_posix_compat.h>
)
if(NOT CMAKE_SYSTEM_PROCESSOR MATCHES "^(x86_64|AMD64|i[3-6]86)$")
    target_compile_options(KAIROPlayer PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-DNO_SSE2=1>)
endif()

target_link_options(KAIROPlayer PRIVATE -O3 -flto)

target_link_libraries(KAIROPlayer PRIVATE
    PkgConfig::GTK3
    PkgConfig::WEBKIT2GTK
    PkgConfig::ALSA
    PkgConfig::CURL
    PkgConfig::FFMPEG
    Threads::Threads
    dl
    m
)

add_custom_command(TARGET KAIROPlayer POST_BUILD
    COMMAND ${CMAKE_COMMAND} -E copy_directory
        "${WIN_ROOT}/ui"
        "$<TARGET_FILE_DIR:KAIROPlayer>/ui"
)
