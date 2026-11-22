cmake_minimum_required(VERSION 3.18.1)
project(whisper_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

include(FetchContent)

# فقط کتابخانهٔ whisper ساخته شود؛ نمونه‌ها و آزمون‌ها لازم نیستند.
set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS      OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE            OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE            OFF CACHE BOOL "" FORCE)

# سورس whisper.cpp هنگام بیلد از گیت‌هاب دریافت می‌شود (روی گیت‌هاب اکشن‌ها اینترنت هست).
FetchContent_Declare(
    whisper_cpp
    GIT_REPOSITORY https://github.com/ggml-org/whisper.cpp.git
    GIT_TAG        v1.7.4
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(whisper_cpp)

add_library(whisper_jni SHARED whisper_jni.cpp)
target_link_libraries(whisper_jni PRIVATE whisper log)
# سازگاری با دستگاه‌های دارای صفحهٔ ۱۶ کیلوبایتی (اندروید ۱۵+)
target_link_options(whisper_jni PRIVATE -Wl,-z,max-page-size=16384)

# ───────── تالار VR: لایهٔ بومی OpenXR (Meta Quest و هدست‌های OpenXR) ─────────
# بارگذار OpenXR از بستهٔ Maven «org.khronos.openxr:openxr_loader_for_android» (Prefab) می‌آید.
find_package(OpenXR REQUIRED CONFIG)
add_library(vrxr SHARED vr_xr.cpp)
target_link_libraries(vrxr PRIVATE OpenXR::openxr_loader log android EGL GLESv3)
target_link_options(vrxr PRIVATE -Wl,-z,max-page-size=16384)
