cmake_minimum_required(VERSION 3.22.1)
project("dsp_rnnoise")

# Android 15+ devices can run with 16 KB memory pages; every shared object needs 16 KB-aligned LOAD
# segments or the system flags the consuming app as incompatible.
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

set(RNNOISE_DIR ${CMAKE_SOURCE_DIR}/rnnoise)

add_library(dsp_rnnoise SHARED
    dsp_rnnoise_jni.cpp
    ${RNNOISE_DIR}/celt_lpc.c
    ${RNNOISE_DIR}/denoise.c
    ${RNNOISE_DIR}/kiss_fft.c
    ${RNNOISE_DIR}/pitch.c
    ${RNNOISE_DIR}/rnn.c
    ${RNNOISE_DIR}/rnn_data.c
    ${RNNOISE_DIR}/rnn_reader.c
)

# `include` holds rnnoise.h (public), the source tree holds the internals.
target_include_directories(dsp_rnnoise PRIVATE ${CMAKE_SOURCE_DIR}/include ${RNNOISE_DIR})
target_compile_options(dsp_rnnoise PRIVATE -O3 -ffast-math -DFLOAT_APPROX=1 -DFLOAT_API=1)
target_link_libraries(dsp_rnnoise log m)
