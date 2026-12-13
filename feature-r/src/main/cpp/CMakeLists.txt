cmake_minimum_required(VERSION 3.22.1)
project(red_interpolation LANGUAGES CXX)

if(ENABLE_OPEN_SVPFLOW AND ANDROID_ABI STREQUAL "arm64-v8a")
    set(svpflow_lib_dir "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")
    add_library(red_open_svpflow SHARED open_svpflow_jni.cpp)
    target_compile_features(red_open_svpflow PRIVATE cxx_std_17)
    set_target_properties(red_open_svpflow PROPERTIES
        CXX_VISIBILITY_PRESET hidden
        LINK_DEPENDS "${svpflow_lib_dir}/libopen_svpflow.so")
    target_compile_options(red_open_svpflow PRIVATE $<$<CONFIG:Debug>:-O2>)
    target_link_directories(red_open_svpflow PRIVATE "${svpflow_lib_dir}")
    target_link_libraries(red_open_svpflow PRIVATE open_svpflow log dl)
endif()
