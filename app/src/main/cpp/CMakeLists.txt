cmake_minimum_required(VERSION 3.22.1)
project("soundmaster_dsp" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    soundmaster_dsp
    SHARED
    biquad.cpp
    native_audio_engine.cpp
)

find_library(log-lib log)

target_link_libraries(
    soundmaster_dsp
    ${log-lib}
)
