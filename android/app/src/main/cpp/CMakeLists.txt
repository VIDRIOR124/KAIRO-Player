# ═══════════════════════════════════════════════════════════════════════
# CMakeLists.txt — HiFi DAC Player Native Audio Engine
# ═══════════════════════════════════════════════════════════════════════
#
# Construye la librería nativa que realiza:
#  - Comunicación USB directa vía ioctl sobre el fd del dispositivo
#  - Parsing de descriptores UAC2 (sample rates, formatos, clocks)
#  - Transferencias isócronas USB (Fase 3)
#  - Decodificación DSD y empaquetado DoP (Fase 4)
#
# NO utiliza ninguna API de audio de Android (AAudio, OpenSLES, AudioTrack).
# El audio se envía directamente al DAC vía USB isochronous transfers.
# ═══════════════════════════════════════════════════════════════════════

cmake_minimum_required(VERSION 3.22.1)
project("hifi_native" LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# ─────────────────────────────────────────────────────────────────
# Sources
# ─────────────────────────────────────────────────────────────────
set(USB_SOURCES
    usb/usb_device.cpp
    usb/uac2_parser.cpp
)

set(JNI_SOURCES
    jni_bridge.cpp
    logging.cpp
)

# Fase 3 + Fase 6 + Fase 7: Motor USB ISO + RingBuffer + WAV + FLAC Bit-Perfect
set(AUDIO_ENGINE_SOURCES
    audio/ring_buffer.cpp
    audio/iso_transfer.cpp
    audio/parametric_eq.cpp
    audio/audio_engine.cpp
    audio/wav_player.cpp
    audio/flac_player.cpp
)

# Fase 4 + Fase 7: Decodificador DSD (.dsf / .dff / SACD .iso) + DoP v1.1 / Raw
set(DSD_SOURCES
    dsd/dsf_reader.cpp
    dsd/dff_reader.cpp
    dsd/sacd_iso_reader.cpp
    dsd/dop_packer.cpp
    dsd/dsd_player.cpp
)

# ISO/IEC 14496-3 DST Lossless Reference Decoder (para SACD ISO comprimidos)
set(DSTDEC_SOURCES
    third_party/dstdec/ccp_calc.c
    third_party/dstdec/dst_ac.c
    third_party/dstdec/dst_data.c
    third_party/dstdec/dst_fram.c
    third_party/dstdec/dst_init.c
    third_party/dstdec/unpack_dst.c
)

set_source_files_properties(${DSTDEC_SOURCES} PROPERTIES
    COMPILE_OPTIONS "-Wno-pedantic;-Wno-sign-compare;-Wno-unused-parameter;-Wno-unused-but-set-variable;-Wno-missing-field-initializers"
)

# ─────────────────────────────────────────────────────────────────
# Shared library — cargada por System.loadLibrary("hifi_native")
# ─────────────────────────────────────────────────────────────────
add_library(hifi_native SHARED
    ${JNI_SOURCES}
    ${USB_SOURCES}
    ${AUDIO_ENGINE_SOURCES}
    ${DSD_SOURCES}
    ${DSTDEC_SOURCES}
)

# ─────────────────────────────────────────────────────────────────
# Include directories
# ─────────────────────────────────────────────────────────────────
target_include_directories(hifi_native PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/usb
    ${CMAKE_CURRENT_SOURCE_DIR}/audio
    ${CMAKE_CURRENT_SOURCE_DIR}/dsd
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/dstdec
)

# ─────────────────────────────────────────────────────────────────
# Compile definitions
# ─────────────────────────────────────────────────────────────────
if(NOT ANDROID_ABI MATCHES "x86")
    target_compile_definitions(hifi_native PRIVATE NO_SSE2=1)
endif()

target_compile_definitions(hifi_native PRIVATE
    # Habilitar logs detallados solo en debug
    $<$<CONFIG:Debug>:HIFI_DEBUG=1>
    $<$<CONFIG:Release>:HIFI_DEBUG=0>
)

# ─────────────────────────────────────────────────────────────────
# Compile options — Optimización agresiva para el motor de audio
# ─────────────────────────────────────────────────────────────────
target_compile_options(hifi_native PRIVATE
    -Wall
    -Wextra
    -Wpedantic
    -Wno-unused-parameter
    -Wno-invalid-utf8
    -fvisibility=hidden
    -fvisibility-inlines-hidden
    -ffunction-sections
    -fdata-sections
    $<$<CONFIG:Release>:-O3>
    $<$<CONFIG:Release>:-flto=thin>
    $<$<CONFIG:Release>:-DNDEBUG>
    $<$<CONFIG:Release>:-fno-math-errno>
    $<$<CONFIG:Release>:-fno-trapping-math>
    $<$<CONFIG:RelWithDebInfo>:-O3>
    $<$<CONFIG:RelWithDebInfo>:-flto=thin>
    $<$<CONFIG:RelWithDebInfo>:-DNDEBUG>
    $<$<CONFIG:RelWithDebInfo>:-fno-math-errno>
    $<$<CONFIG:RelWithDebInfo>:-fno-trapping-math>
    $<$<CONFIG:Debug>:-O0>
    $<$<CONFIG:Debug>:-g>
)

target_link_options(hifi_native PRIVATE
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
    -Wl,-z,common-page-size=16384
    $<$<CONFIG:Release>:-flto=thin>
    $<$<CONFIG:RelWithDebInfo>:-flto=thin>
)

# ─────────────────────────────────────────────────────────────────
# Link dependencies
# ─────────────────────────────────────────────────────────────────
target_link_libraries(hifi_native PRIVATE
    # Android NDK logging
    log
    # Android native utilities (no estamos usando AAudio a propósito)
    android
)
