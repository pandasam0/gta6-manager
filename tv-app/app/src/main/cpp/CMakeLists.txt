cmake_minimum_required(VERSION 3.22.1)
project(rpbridge C CXX)

set(CHIAKI_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/chiaki-ng")
if(NOT EXISTS "${CHIAKI_DIR}/CMakeLists.txt")
  message(FATAL_ERROR "chiaki-ng missing. Run tv-app/scripts/fetch-chiaki.sh")
endif()
add_subdirectory("${CHIAKI_DIR}" chiaki)

add_library(rpbridge SHARED rpbridge.c)
target_link_libraries(rpbridge chiaki-lib log mediandk android)
