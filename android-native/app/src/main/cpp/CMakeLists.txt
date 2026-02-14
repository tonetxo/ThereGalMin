cmake_minimum_required(VERSION 3.22.1)

project("theregalmin")

# Oboe audio library (1.9.3: soporte 16KB page alignment)
include(FetchContent)
FetchContent_Declare(
    oboe
    GIT_REPOSITORY https://github.com/google/oboe.git
    GIT_TAG 1.9.3
)
FetchContent_MakeAvailable(oboe)

# Main native library
add_library(
    theregalmin_audio
    SHARED
    ThereminAudioEngine.cpp
)

target_link_libraries(
    theregalmin_audio
    oboe
    log
)

target_compile_options(
    theregalmin_audio
    PRIVATE
    -Wall
    -Werror
    -O3
)

# Reforzar aliñamento de 16 KB no enlace
target_link_options(
    theregalmin_audio
    PRIVATE
    "-Wl,-z,max-page-size=16384"
)
