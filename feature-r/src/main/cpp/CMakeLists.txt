cmake_minimum_required(VERSION 3.22.1)
project(rife_android LANGUAGES C CXX)

set(ncnn_DIR "${RIFE_NCNN_DIR}/${ANDROID_ABI}/lib/cmake/ncnn")
find_package(ncnn CONFIG REQUIRED)

set(rife_source "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rife")
file(GLOB shaders CONFIGURE_DEPENDS "${rife_source}/*.comp")
foreach(shader IN LISTS shaders)
    get_filename_component(shader_name "${shader}" NAME)
    set(header "${CMAKE_CURRENT_BINARY_DIR}/${shader_name}.hex.h")
    add_custom_command(
        OUTPUT "${header}"
        COMMAND "${CMAKE_COMMAND}" "-DSHADER_SRC=${shader}" "-DSHADER_COMP_HEADER=${header}"
            -P "${rife_source}/generate_shader_comp_header.cmake"
        DEPENDS "${shader}" "${rife_source}/generate_shader_comp_header.cmake"
        VERBATIM
    )
    list(APPEND shader_headers "${header}")
endforeach()

add_library(rife_android SHARED
    rife_jni.cpp
    anvil_jni.cpp
    "${rife_source}/rife.cpp"
    "${rife_source}/warp.cpp"
    ${shader_headers}
)
target_compile_features(rife_android PRIVATE cxx_std_17)
set_target_properties(rife_android PROPERTIES CXX_VISIBILITY_PRESET hidden)
target_compile_options(rife_android PRIVATE $<$<CONFIG:Debug>:-O2>)
target_link_options(rife_android PRIVATE "-Wl,--exclude-libs,ALL")
target_include_directories(rife_android PRIVATE "${rife_source}" "${CMAKE_CURRENT_BINARY_DIR}")
target_link_libraries(rife_android PRIVATE ncnn)
