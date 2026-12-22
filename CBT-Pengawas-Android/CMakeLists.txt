cmake_minimum_required(VERSION 3.22.1)
project(CBTPengawasCore VERSION 1.0.0 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(exambrow_core_static STATIC
    core-cpp/src/bell_synth.cpp
    core-cpp/src/state_engine.cpp
)

target_include_directories(exambrow_core_static PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/core-cpp/include
)

if(ANDROID)
    add_library(exambrow_core SHARED
        core-cpp/src/jni_bridge.cpp
    )
    target_link_libraries(exambrow_core PRIVATE
        exambrow_core_static
        log
    )
else()
    add_executable(cbt_core_test
        core-cpp/tests/test_main.cpp
    )
    target_link_libraries(cbt_core_test PRIVATE
        exambrow_core_static
    )
endif()