# 3.0.46: the local models' runtime: llama.cpp (pinned, fetched by build_android.sh into native/llm/vendor) and this
# app's reading engine and JNI (libhsocr_llm.so). Shared libraries; the CPU backend in variants loaded at run time.
cmake_minimum_required(VERSION 3.22)
project(hsocr_llm LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT LLAMA_SRC)
    set(LLAMA_SRC ${CMAKE_CURRENT_LIST_DIR}/vendor/llama.cpp)
endif()
if(NOT EXISTS ${LLAMA_SRC}/CMakeLists.txt)
    message(FATAL_ERROR "llama.cpp not found at ${LLAMA_SRC}: run native/llm/build_android.sh")
endif()
add_subdirectory(${LLAMA_SRC} llama.cpp)

add_library(hsocr_llm SHARED llm_engine.cpp llm_jni.cpp)
target_include_directories(hsocr_llm PRIVATE ${CMAKE_CURRENT_LIST_DIR} ${LLAMA_SRC}/include ${LLAMA_SRC}/ggml/include ${LLAMA_SRC}/tools/mtmd)
target_link_libraries(hsocr_llm PRIVATE llama mtmd ggml ggml-base)
if(ANDROID)
    target_link_libraries(hsocr_llm PRIVATE android log)
endif()
target_link_options(hsocr_llm PRIVATE "-Wl,--no-undefined")
