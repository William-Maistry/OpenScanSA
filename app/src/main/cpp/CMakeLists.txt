cmake_minimum_required(VERSION 3.22)

project(OpenScanSA)

add_subdirectory(core)

add_library(
        native-scanner
        SHARED
        NativeScanner.cpp
)

target_link_libraries(
        native-scanner
        ZXing
        log
)