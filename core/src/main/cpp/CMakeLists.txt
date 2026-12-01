cmake_minimum_required(VERSION 3.22.1)
project(xvideos_enhancer LANGUAGES CXX)

set(ncnn_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../third_party/ncnn-android-vulkan/${ANDROID_ABI}/lib/cmake/ncnn")
find_package(ncnn REQUIRED)

add_library(xvideos_enhancer SHARED ncnn_enhancer_jni.cpp)
target_compile_features(xvideos_enhancer PRIVATE cxx_std_17)
set_target_properties(xvideos_enhancer PROPERTIES CXX_VISIBILITY_PRESET hidden)
target_compile_options(xvideos_enhancer PRIVATE -O2)

target_link_libraries(xvideos_enhancer PRIVATE
    ncnn
    android
    log
)
