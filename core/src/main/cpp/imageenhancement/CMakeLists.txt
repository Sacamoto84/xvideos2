cmake_minimum_required(VERSION 3.22.1)
project(lwaifu2x LANGUAGES CXX)

set(ncnn_package ncnn-20250916-android-vulkan)
set(ncnn_root "${WAIFU2X_DEPS_DIR}/${ncnn_package}")
set(ncnn_DIR "${ncnn_root}/${ANDROID_ABI}/lib/cmake/ncnn")

function(prepare_ncnn)
    file(MAKE_DIRECTORY "${WAIFU2X_DEPS_DIR}")
    file(LOCK "${WAIFU2X_DEPS_DIR}/download.lock" GUARD FUNCTION TIMEOUT 300)
    if(NOT EXISTS "${ncnn_root}/ready")
        set(archive "${WAIFU2X_DEPS_DIR}/${ncnn_package}.zip")
        file(DOWNLOAD
            "https://github.com/Tencent/ncnn/releases/download/20250916/${ncnn_package}.zip"
            "${archive}"
            EXPECTED_HASH SHA256=27e94224e63a74359e4cbf37b9ad86bdeff9d751f737ab7a32971c01ff048ee8
            TLS_VERIFY ON TIMEOUT 240)
        file(ARCHIVE_EXTRACT INPUT "${archive}" DESTINATION "${WAIFU2X_DEPS_DIR}")
        file(TOUCH "${ncnn_root}/ready")
    endif()
endfunction()

prepare_ncnn()
find_package(ncnn CONFIG REQUIRED)
add_library(lwaifu2x SHARED waifu2x_jni.cpp image_enhancement_jni.cpp)
set_source_files_properties(image_enhancement_jni.cpp PROPERTIES COMPILE_OPTIONS "-fexceptions")
target_compile_features(lwaifu2x PRIVATE cxx_std_17)
target_link_options(lwaifu2x PRIVATE "LINKER:--exclude-libs,ALL" "$<$<NOT:$<CONFIG:Debug>>:LINKER:--strip-debug>")
target_link_libraries(lwaifu2x PRIVATE ncnn android)
