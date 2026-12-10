cmake_minimum_required(VERSION 3.22.1)
project(silvertape_llm LANGUAGES C CXX)

set(LLAMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/llama.cpp")

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

add_subdirectory("${LLAMA_DIR}" llama_build EXCLUDE_FROM_ALL)

add_library(silvertape_llm SHARED silvertape_llm_jni.cpp)

target_link_libraries(silvertape_llm PRIVATE llama log)

# Google Play 16 KB page-size alignment requirement (§4)
target_link_options(silvertape_llm PRIVATE "-Wl,-z,max-page-size=16384")
