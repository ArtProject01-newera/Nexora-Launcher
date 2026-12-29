cmake_minimum_required(VERSION 3.22.1)
project(nexora_bridge C)

add_library(nexora_bridge SHARED nexora_bridge.c)

find_library(log-lib log)
target_link_libraries(nexora_bridge ${log-lib})
