cmake_minimum_required(VERSION 3.22.1)
project(red_anvil LANGUAGES CXX)

add_library(red_anvil SHARED anvil_jni.cpp)
target_compile_features(red_anvil PRIVATE cxx_std_17)
set_target_properties(red_anvil PROPERTIES CXX_VISIBILITY_PRESET hidden)
target_compile_options(red_anvil PRIVATE $<$<CONFIG:Debug>:-O2>)
