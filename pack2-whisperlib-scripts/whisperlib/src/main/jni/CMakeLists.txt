cmake_minimum_required(VERSION 3.22)
project(hero_whisper)

set(CMAKE_CXX_STANDARD 17)
# vendored whisper.cpp v1.9.6 (MIT), see third_party/whisper.cpp/LICENSE
set(WHISPER_LIB_DIR ${CMAKE_SOURCE_DIR}/../../../../third_party/whisper.cpp)

find_library(LOG_LIB log)
include(FetchContent)
FetchContent_Declare(ggml SOURCE_DIR ${WHISPER_LIB_DIR}/ggml)
FetchContent_MakeAvailable(ggml)

function(build_whisper target_name)
    add_library(${target_name} SHARED
        ${WHISPER_LIB_DIR}/src/whisper.cpp
        ${WHISPER_LIB_DIR}/src/aneforge/whisper-aneforge.cpp
        ${CMAKE_SOURCE_DIR}/jni.cpp
    )
    target_include_directories(${target_name} PRIVATE
        ${WHISPER_LIB_DIR}/include
        ${WHISPER_LIB_DIR}/ggml/include
    )
    target_compile_definitions(${target_name} PRIVATE GGML_USE_CPU WHISPER_VERSION="1.9.6")
    if (${target_name} STREQUAL "whisper_v8fp16_va")
        target_compile_options(${target_name} PRIVATE -march=armv8.2-a+fp16)
        target_compile_options(ggml PRIVATE -march=armv8.2-a+fp16)
    endif()
    if (NOT ${CMAKE_BUILD_TYPE} STREQUAL "Debug")
        target_compile_options(${target_name} PRIVATE -O3 -fvisibility=hidden -fvisibility-inlines-hidden
            -ffunction-sections -fdata-sections)
        target_link_options(${target_name} PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-s)
    endif()
    target_link_libraries(${target_name} ${LOG_LIB} android ggml)
endfunction()

if (${ANDROID_ABI} STREQUAL "arm64-v8a")
    build_whisper("whisper_v8fp16_va")
else()
    build_whisper("whisper")
endif()
