cmake_minimum_required(VERSION 3.22.1)
project(nexora_bridge C)

add_library(nexora_bridge SHARED nexora_bridge.c)

target_compile_options(nexora_bridge PRIVATE -O2 -Wall -Wextra)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_link_options(nexora_bridge PRIVATE "-Wl,-z,max-page-size=16384")
endif()

find_library(log-lib log)
target_link_libraries(nexora_bridge ${log-lib})
