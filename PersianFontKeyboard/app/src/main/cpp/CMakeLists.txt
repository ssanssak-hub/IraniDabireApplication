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

# ───────── tinyasr: موتور رونویسی مدل‌های .tzf (github.com/dkaraush/tinyasr، GPL-3.0-or-later) — اختیاری ─────────
# libtinyasr.a را tools/build_tinyasr.sh (در گیت‌هاب اکشن) با cargo می‌سازد و در tinyasr/lib/<abi>/ می‌گذارد.
# اگر کتابخانه یا هدر نبود، فقط این بخش ساخته نمی‌شود و بقیهٔ برنامه عادی بیلد می‌شود.
set(TINYASR_LIB ${CMAKE_CURRENT_SOURCE_DIR}/tinyasr/lib/${ANDROID_ABI}/libtinyasr.a)
set(TINYASR_HDR ${CMAKE_CURRENT_SOURCE_DIR}/tinyasr/include/tinyasr.h)
if(EXISTS ${TINYASR_LIB} AND EXISTS ${TINYASR_HDR})
    add_library(tinyasr_static STATIC IMPORTED)
    set_target_properties(tinyasr_static PROPERTIES IMPORTED_LOCATION ${TINYASR_LIB})
    add_library(tinyasr_jni SHARED tinyasr_jni.cpp)
    target_include_directories(tinyasr_jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/tinyasr/include)
    target_link_libraries(tinyasr_jni PRIVATE tinyasr_static log dl m)
    target_link_options(tinyasr_jni PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections)
else()
    message(STATUS "tinyasr: libtinyasr.a not found for ${ANDROID_ABI}; tinyasr (.tzf) models stay disabled")
endif()

# ───────── tinytranslate: ترجمهٔ آفلاین با بسته‌های .ttpack (github.com/dkaraush/tinytranslate، Apache-2.0) — اختیاری ─────────
# libtinytranslate.a را tools/build_tinytranslate.sh می‌سازد. اگر نبود، بقیهٔ برنامه عادی بیلد می‌شود.
set(TT_LIB ${CMAKE_CURRENT_SOURCE_DIR}/tinytranslate/lib/${ANDROID_ABI}/libtinytranslate.a)
set(TT_HDR ${CMAKE_CURRENT_SOURCE_DIR}/tinytranslate/include/tinytranslate.h)
if(EXISTS ${TT_LIB} AND EXISTS ${TT_HDR})
    add_library(tinytranslate_static STATIC IMPORTED)
    set_target_properties(tinytranslate_static PROPERTIES IMPORTED_LOCATION ${TT_LIB})
    add_library(tinytranslate_jni SHARED tinytranslate_jni.cpp)
    target_include_directories(tinytranslate_jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/tinytranslate/include)
    target_link_libraries(tinytranslate_jni PRIVATE tinytranslate_static log dl m)
    target_link_options(tinytranslate_jni PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections)
else()
    message(STATUS "tinytranslate: libtinytranslate.a not found for ${ANDROID_ABI}; .ttpack models stay disabled")
endif()
