cmake_minimum_required(VERSION 3.21.0 FATAL_ERROR)
set(CMAKE_CXX_STANDARD 11)
project(libffmpegJNI C CXX)

set(ffmpeg_root "${CMAKE_CURRENT_SOURCE_DIR}/ffmpeg-prebuilt/${ANDROID_ABI}")
set(ffmpeg_lib_dir "${ffmpeg_root}/lib")
if(NOT EXISTS "${ffmpeg_lib_dir}/libavcodec.a")
    message(FATAL_ERROR
        "FFmpeg dca static libraries are missing at ${ffmpeg_lib_dir}. "
        "Run scripts/build-decoder.sh for both ARM targets.")
endif()

foreach(ffmpeg_lib avutil swresample avcodec)
    add_library(${ffmpeg_lib} STATIC IMPORTED)
    set_target_properties(
        ${ffmpeg_lib} PROPERTIES
        IMPORTED_LOCATION "${ffmpeg_lib_dir}/lib${ffmpeg_lib}.a")
endforeach()

include_directories("${ffmpeg_root}/include")
find_library(android_log_lib log)

add_library(ffmpegJNI SHARED ffmpeg_jni.cc)
target_link_libraries(ffmpegJNI
    PRIVATE android
    PRIVATE swresample
    PRIVATE avcodec
    PRIVATE avutil
    PRIVATE ${android_log_lib}
    PRIVATE m)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_link_options(ffmpegJNI PRIVATE "-Wl,-Bsymbolic")
endif()

target_link_options(ffmpegJNI PRIVATE "-Wl,-z,max-page-size=16384")
