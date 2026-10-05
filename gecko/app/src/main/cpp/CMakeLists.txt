# ANKA Browser (GeckoView) — yerel katman (C/C++)
cmake_minimum_required(VERSION 3.22.1)
project(ankanative C CXX)

add_library(ankanative SHARED
        anka_url.c
        anka_jni.cpp)

find_library(log-lib log)
target_link_libraries(ankanative ${log-lib})
