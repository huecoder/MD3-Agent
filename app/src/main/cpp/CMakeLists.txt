cmake_minimum_required(VERSION 3.22.1)
project(md3asr_jni C)

add_library(md3asr STATIC IMPORTED)
set_target_properties(md3asr PROPERTIES IMPORTED_LOCATION ${ASR_STATIC_LIB})

add_library(md3asr_jni SHARED asr_jni.c)
target_include_directories(md3asr_jni PRIVATE include)
target_link_libraries(md3asr_jni md3asr log dl m)
target_link_options(md3asr_jni PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections)
