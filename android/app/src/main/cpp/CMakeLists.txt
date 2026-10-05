# ANKA Browser — yerel kütüphane (C + C++)
# NDK ile derlenir: libanka.so  (Kotlin tarafı: NativeBridge.kt)
cmake_minimum_required(VERSION 3.18)
project(anka LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_compile_options(-O2 -fvisibility=hidden -ffunction-sections -fdata-sections)
add_link_options(-Wl,--gc-sections)

add_library(anka SHARED
        anka_url.c              # C  : URL ayrıştırma / alan adı çıkarımı
        anka_filter_engine.cpp  # C++: ANKA Shield filtre motoru
        anka_jni.cpp            # C++: JNI köprüsü
)

target_compile_definitions(anka PRIVATE ANKA_ANDROID=1)
target_link_libraries(anka PRIVATE log)
