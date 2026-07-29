@echo off
"C:\\Users\\William Maistry\\AppData\\Local\\Android\\Sdk\\cmake\\3.22.1\\bin\\cmake.exe" ^
  "-HC:\\Scanner\\app\\src\\main\\cpp" ^
  "-DCMAKE_SYSTEM_NAME=Android" ^
  "-DCMAKE_EXPORT_COMPILE_COMMANDS=ON" ^
  "-DCMAKE_SYSTEM_VERSION=26" ^
  "-DANDROID_PLATFORM=android-26" ^
  "-DANDROID_ABI=arm64-v8a" ^
  "-DCMAKE_ANDROID_ARCH_ABI=arm64-v8a" ^
  "-DANDROID_NDK=C:\\Users\\William Maistry\\AppData\\Local\\Android\\Sdk\\ndk\\29.0.13846066" ^
  "-DCMAKE_ANDROID_NDK=C:\\Users\\William Maistry\\AppData\\Local\\Android\\Sdk\\ndk\\29.0.13846066" ^
  "-DCMAKE_TOOLCHAIN_FILE=C:\\Users\\William Maistry\\AppData\\Local\\Android\\Sdk\\ndk\\29.0.13846066\\build\\cmake\\android.toolchain.cmake" ^
  "-DCMAKE_MAKE_PROGRAM=C:\\Users\\William Maistry\\AppData\\Local\\Android\\Sdk\\cmake\\3.22.1\\bin\\ninja.exe" ^
  "-DCMAKE_LIBRARY_OUTPUT_DIRECTORY=C:\\Scanner\\app\\build\\intermediates\\cxx\\Debug\\3ja2e1p3\\obj\\arm64-v8a" ^
  "-DCMAKE_RUNTIME_OUTPUT_DIRECTORY=C:\\Scanner\\app\\build\\intermediates\\cxx\\Debug\\3ja2e1p3\\obj\\arm64-v8a" ^
  "-DCMAKE_BUILD_TYPE=Debug" ^
  "-BC:\\Scanner\\app\\.cxx\\Debug\\3ja2e1p3\\arm64-v8a" ^
  -GNinja
