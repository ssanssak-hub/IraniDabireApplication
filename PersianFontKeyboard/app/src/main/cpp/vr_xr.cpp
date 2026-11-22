// لایهٔ بومی OpenXR برای «تالار کتیبه‌ها» (Meta Quest و هر هدست OpenXR اندرویدی).
//
// تقسیم کار:
//   • این فایل: نمونه (Instance)، نشست (Session)، فضاها، زنجیرهٔ تصویر (Swapchain)، دسته‌ها (Action)،
//     رویدادها و حلقهٔ فریم (wait/begin/end).
//   • کاتلین (VrXrRunner / VrHallRenderer): ساخت زمینهٔ EGL، و رسم صحنهٔ تالار داخل FBOهایی که این فایل می‌دهد.
//
// همهٔ توابع باید روی همان نخی صدا زده شوند که زمینهٔ EGL به آن وصل است.

#include <jni.h>
#include <android/log.h>
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <GLES2/gl2ext.h>

#include <cmath>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#define XR_USE_PLATFORM_ANDROID
#define XR_USE_GRAPHICS_API_OPENGL_ES
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>

#define LOG_TAG "VrXr"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#ifndef GL_SRGB8_ALPHA8
#define GL_SRGB8_ALPHA8 0x8C43
#endif

namespace {

// ───────── چیدمان آرایهٔ فریم (باید با VrXrFrame در کاتلین یکی باشد) ─────────
constexpr int F_SIZE = 64;
constexpr int F_EYE = 0;          // ۲ چشم × ۱۱: px py pz qx qy qz qw aL aR aU aD
constexpr int F_EYE_STRIDE = 11;
constexpr int F_HEAD = 22;        // px py pz qx qy qz qw
constexpr int F_HEAD_VALID = 29;
constexpr int F_HAND = 30;        // ۲ دست × ۱۴
constexpr int F_HAND_STRIDE = 14; // valid px py pz qx qy qz qw trigger squeeze stickX stickY primary secondary

struct Eye {
    XrSwapchain sc = XR_NULL_HANDLE;
    int w = 0, h = 0;
    std::vector<GLuint> tex;
    std::vector<GLuint> fbo;
    GLuint depth = 0;
    int cur = -1;
    bool msaa = false;
};

struct State {
    JavaVM* vm = nullptr;
    jobject activity = nullptr;

    XrInstance instance = XR_NULL_HANDLE;
    XrSystemId system = XR_NULL_SYSTEM_ID;
    XrSession session = XR_NULL_HANDLE;
    XrSpace appSpace = XR_NULL_HANDLE;
    XrSpace viewSpace = XR_NULL_HANDLE;
    bool floorLevel = false;

    bool sessionRunning = false;
    bool exitRequested = false;
    XrSessionState sessionState = XR_SESSION_STATE_UNKNOWN;

    Eye eyes[2];
    bool srgb = false;
    int samples = 0;
    PFNGLFRAMEBUFFERTEXTURE2DMULTISAMPLEEXTPROC fbTexMs = nullptr;
    PFNGLRENDERBUFFERSTORAGEMULTISAMPLEEXTPROC rbMs = nullptr;

    XrFrameState frameState{XR_TYPE_FRAME_STATE};
    XrView views[2];
    bool frameBegun = false;

    XrActionSet set = XR_NULL_HANDLE;
    XrAction aTrig = XR_NULL_HANDLE;
    XrAction aSqueeze = XR_NULL_HANDLE;
    XrAction aStick = XR_NULL_HANDLE;
    XrAction aPrimary = XR_NULL_HANDLE;
    XrAction aSecondary = XR_NULL_HANDLE;
    XrAction aAim = XR_NULL_HANDLE;
    XrAction aHaptic = XR_NULL_HANDLE;
    XrPath handPath[2] = {XR_NULL_PATH, XR_NULL_PATH};
    XrSpace aimSpace[2] = {XR_NULL_HANDLE, XR_NULL_HANDLE};
};

State g;

std::string fail(const char* what, XrResult r) {
    char buf[XR_MAX_RESULT_STRING_SIZE] = {0};
    if (g.instance != XR_NULL_HANDLE) xrResultToString(g.instance, r, buf);
    if (!buf[0]) snprintf(buf, sizeof(buf), "%d", static_cast<int>(r));
    std::string s = std::string(what) + " -> " + buf;
    LOGE("%s", s.c_str());
    return s;
}

#define XR_TRY(expr)                                   \
    do {                                               \
        XrResult r__ = (expr);                         \
        if (XR_FAILED(r__)) return fail(#expr, r__);   \
    } while (0)

XrPath path(const char* s) {
    XrPath p = XR_NULL_PATH;
    xrStringToPath(g.instance, s, &p);
    return p;
}

// ───────── FBO ها ─────────

bool buildFbos(Eye& e, bool ms) {
    if (!e.fbo.empty()) {
        glDeleteFramebuffers(static_cast<GLsizei>(e.fbo.size()), e.fbo.data());
        e.fbo.clear();
    }
    if (e.depth) {
        glDeleteRenderbuffers(1, &e.depth);
        e.depth = 0;
    }
    glGenRenderbuffers(1, &e.depth);
    glBindRenderbuffer(GL_RENDERBUFFER, e.depth);
    if (ms) g.rbMs(GL_RENDERBUFFER, g.samples, GL_DEPTH_COMPONENT24, e.w, e.h);
    else glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, e.w, e.h);

    e.fbo.assign(e.tex.size(), 0);
    glGenFramebuffers(static_cast<GLsizei>(e.fbo.size()), e.fbo.data());
    bool ok = true;
    for (size_t i = 0; i < e.fbo.size(); i++) {
        glBindFramebuffer(GL_FRAMEBUFFER, e.fbo[i]);
        if (ms) g.fbTexMs(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, e.tex[i], 0, g.samples);
        else glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, e.tex[i], 0);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, e.depth);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) ok = false;
    }
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glBindRenderbuffer(GL_RENDERBUFFER, 0);
    e.msaa = ms && ok;
    return ok;
}

// ───────── ساخت همه‌چیز ─────────

std::string createAll(JNIEnv* env, jobject activity, EGLDisplay dpy, EGLConfig cfg, EGLContext ctx) {
    env->GetJavaVM(&g.vm);
    g.activity = env->NewGlobalRef(activity);

    // ۱) بارگذار OpenXR روی اندروید
    PFN_xrInitializeLoaderKHR initLoader = nullptr;
    XrResult r = xrGetInstanceProcAddr(XR_NULL_HANDLE, "xrInitializeLoaderKHR",
                                       reinterpret_cast<PFN_xrVoidFunction*>(&initLoader));
    if (XR_FAILED(r) || !initLoader) return "xrInitializeLoaderKHR unavailable (no OpenXR runtime?)";
    XrLoaderInitInfoAndroidKHR li{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};
    li.applicationVM = g.vm;
    li.applicationContext = g.activity;
    XR_TRY(initLoader(reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&li)));

    // ۲) افزونه‌ها
    uint32_t n = 0;
    XR_TRY(xrEnumerateInstanceExtensionProperties(nullptr, 0, &n, nullptr));
    std::vector<XrExtensionProperties> ext(n, XrExtensionProperties{XR_TYPE_EXTENSION_PROPERTIES});
    XR_TRY(xrEnumerateInstanceExtensionProperties(nullptr, n, &n, ext.data()));
    auto has = [&](const char* name) {
        for (const auto& e : ext) if (!strcmp(e.extensionName, name)) return true;
        return false;
    };
    if (!has(XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME)) return "runtime has no OpenGL ES binding";
    std::vector<const char*> enabled;
    enabled.push_back(XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME);
    const bool androidCreate = has(XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);
    if (androidCreate) enabled.push_back(XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);

    // ۳) نمونه
    XrInstanceCreateInfoAndroidKHR ai{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};
    ai.applicationVM = g.vm;
    ai.applicationActivity = g.activity;
    XrInstanceCreateInfo ci{XR_TYPE_INSTANCE_CREATE_INFO};
    ci.next = androidCreate ? &ai : nullptr;
    strncpy(ci.applicationInfo.applicationName, "Irani Script Hall", XR_MAX_APPLICATION_NAME_SIZE - 1);
    ci.applicationInfo.applicationVersion = 1;
    strncpy(ci.applicationInfo.engineName, "IraniScript", XR_MAX_ENGINE_NAME_SIZE - 1);
    ci.applicationInfo.engineVersion = 1;
    ci.applicationInfo.apiVersion = XR_CURRENT_API_VERSION;
    ci.enabledExtensionCount = static_cast<uint32_t>(enabled.size());
    ci.enabledExtensionNames = enabled.data();
    XR_TRY(xrCreateInstance(&ci, &g.instance));

    // ۴) سامانه (هدست)
    XrSystemGetInfo si{XR_TYPE_SYSTEM_GET_INFO};
    si.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
    XR_TRY(xrGetSystem(g.instance, &si, &g.system));

    // ۵) نیازمندی‌های OpenGL ES (فراخوانی آن پیش از ساخت نشست اجباری است)
    PFN_xrGetOpenGLESGraphicsRequirementsKHR getReq = nullptr;
    XR_TRY(xrGetInstanceProcAddr(g.instance, "xrGetOpenGLESGraphicsRequirementsKHR",
                                 reinterpret_cast<PFN_xrVoidFunction*>(&getReq)));
    XrGraphicsRequirementsOpenGLESKHR req{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};
    XR_TRY(getReq(g.instance, g.system, &req));
    LOGI("GLES requirement: min=%d.%d max=%d.%d",
         XR_VERSION_MAJOR(req.minApiVersionSupported), XR_VERSION_MINOR(req.minApiVersionSupported),
         XR_VERSION_MAJOR(req.maxApiVersionSupported), XR_VERSION_MINOR(req.maxApiVersionSupported));

    // ۶) نشست
    XrGraphicsBindingOpenGLESAndroidKHR gb{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};
    gb.display = dpy;
    gb.config = cfg;
    gb.context = ctx;
    XrSessionCreateInfo sci{XR_TYPE_SESSION_CREATE_INFO};
    sci.next = &gb;
    sci.systemId = g.system;
    XR_TRY(xrCreateSession(g.instance, &sci, &g.session));

    // ۷) فضاها: ترجیحاً سطح کف (STAGE) تا قد واقعی کاربر حفظ شود؛ وگرنه LOCAL
    XrPosef ident{{0, 0, 0, 1}, {0, 0, 0}};
    XrReferenceSpaceCreateInfo rs{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
    rs.poseInReferenceSpace = ident;
    rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_STAGE;
    if (XR_SUCCEEDED(xrCreateReferenceSpace(g.session, &rs, &g.appSpace))) {
        g.floorLevel = true;
    } else {
        rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_LOCAL;
        XR_TRY(xrCreateReferenceSpace(g.session, &rs, &g.appSpace));
        g.floorLevel = false;
    }
    rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_VIEW;
    XR_TRY(xrCreateReferenceSpace(g.session, &rs, &g.viewSpace));

    // ۸) اندازهٔ پیشنهادی هر چشم
    uint32_t vc = 0;
    XR_TRY(xrEnumerateViewConfigurationViews(g.instance, g.system, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, 0, &vc, nullptr));
    if (vc != 2) return "unexpected view count";
    XrViewConfigurationView vv[2] = {{XR_TYPE_VIEW_CONFIGURATION_VIEW}, {XR_TYPE_VIEW_CONFIGURATION_VIEW}};
    XR_TRY(xrEnumerateViewConfigurationViews(g.instance, g.system, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, 2, &vc, vv));

    // ۹) قالب تصویر: ترجیحاً sRGB (قالب پیشنهادی Quest)
    uint32_t fc = 0;
    XR_TRY(xrEnumerateSwapchainFormats(g.session, 0, &fc, nullptr));
    std::vector<int64_t> fm(fc);
    XR_TRY(xrEnumerateSwapchainFormats(g.session, fc, &fc, fm.data()));
    int64_t chosen = 0;
    const int64_t prefer[2] = {GL_SRGB8_ALPHA8, GL_RGBA8};
    for (int64_t p : prefer) {
        for (int64_t f : fm) if (f == p) { chosen = p; break; }
        if (chosen) break;
    }
    if (!chosen) return "no supported swapchain format";
    g.srgb = (chosen == GL_SRGB8_ALPHA8);

    // ۱۰) MSAA داخل‌حافظه‌ای (اگر پشتیبانی شود)
    const char* glExt = reinterpret_cast<const char*>(glGetString(GL_EXTENSIONS));
    const bool msaaExt = glExt && strstr(glExt, "GL_EXT_multisampled_render_to_texture");
    if (msaaExt) {
        g.fbTexMs = reinterpret_cast<PFNGLFRAMEBUFFERTEXTURE2DMULTISAMPLEEXTPROC>(eglGetProcAddress("glFramebufferTexture2DMultisampleEXT"));
        g.rbMs = reinterpret_cast<PFNGLRENDERBUFFERSTORAGEMULTISAMPLEEXTPROC>(eglGetProcAddress("glRenderbufferStorageMultisampleEXT"));
    }
    const bool canMsaa = msaaExt && g.fbTexMs && g.rbMs;
    g.samples = canMsaa ? 4 : 0;

    for (int i = 0; i < 2; i++) {
        Eye& e = g.eyes[i];
        e.w = static_cast<int>(vv[i].recommendedImageRectWidth);
        e.h = static_cast<int>(vv[i].recommendedImageRectHeight);
        XrSwapchainCreateInfo sc{XR_TYPE_SWAPCHAIN_CREATE_INFO};
        sc.usageFlags = XR_SWAPCHAIN_USAGE_SAMPLED_BIT | XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;
        sc.format = chosen;
        sc.sampleCount = 1;
        sc.width = static_cast<uint32_t>(e.w);
        sc.height = static_cast<uint32_t>(e.h);
        sc.faceCount = 1;
        sc.arraySize = 1;
        sc.mipCount = 1;
        XR_TRY(xrCreateSwapchain(g.session, &sc, &e.sc));

        uint32_t ic = 0;
        XR_TRY(xrEnumerateSwapchainImages(e.sc, 0, &ic, nullptr));
        std::vector<XrSwapchainImageOpenGLESKHR> imgs(ic, XrSwapchainImageOpenGLESKHR{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR});
        XR_TRY(xrEnumerateSwapchainImages(e.sc, ic, &ic, reinterpret_cast<XrSwapchainImageBaseHeader*>(imgs.data())));
        for (const auto& im : imgs) e.tex.push_back(im.image);

        bool ok = false;
        if (canMsaa) ok = buildFbos(e, true);
        if (!ok) {
            ok = buildFbos(e, false);
            if (canMsaa && ok) g.samples = 0;
        }
        if (!ok) return "framebuffer incomplete";
    }
    if (g.eyes[0].msaa != g.eyes[1].msaa) g.samples = 0;  // فقط برای گزارش
    LOGI("eye %dx%d floor=%d srgb=%d msaa=%d", g.eyes[0].w, g.eyes[0].h, g.floorLevel, g.srgb, g.eyes[0].msaa);

    // ۱۱) دسته‌ها
    XrActionSetCreateInfo asi{XR_TYPE_ACTION_SET_CREATE_INFO};
    strncpy(asi.actionSetName, "hall", XR_MAX_ACTION_SET_NAME_SIZE - 1);
    strncpy(asi.localizedActionSetName, "Inscription hall", XR_MAX_LOCALIZED_ACTION_SET_NAME_SIZE - 1);
    XR_TRY(xrCreateActionSet(g.instance, &asi, &g.set));
    g.handPath[0] = path("/user/hand/left");
    g.handPath[1] = path("/user/hand/right");

    auto mk = [&](XrAction& a, const char* name, XrActionType type) -> XrResult {
        XrActionCreateInfo ac{XR_TYPE_ACTION_CREATE_INFO};
        ac.actionType = type;
        strncpy(ac.actionName, name, XR_MAX_ACTION_NAME_SIZE - 1);
        strncpy(ac.localizedActionName, name, XR_MAX_LOCALIZED_ACTION_NAME_SIZE - 1);
        ac.countSubactionPaths = 2;
        ac.subactionPaths = g.handPath;
        return xrCreateAction(g.set, &ac, &a);
    };
    XR_TRY(mk(g.aTrig, "trigger", XR_ACTION_TYPE_FLOAT_INPUT));
    XR_TRY(mk(g.aSqueeze, "squeeze", XR_ACTION_TYPE_FLOAT_INPUT));
    XR_TRY(mk(g.aStick, "stick", XR_ACTION_TYPE_VECTOR2F_INPUT));
    XR_TRY(mk(g.aPrimary, "primary", XR_ACTION_TYPE_BOOLEAN_INPUT));
    XR_TRY(mk(g.aSecondary, "secondary", XR_ACTION_TYPE_BOOLEAN_INPUT));
    XR_TRY(mk(g.aAim, "aim", XR_ACTION_TYPE_POSE_INPUT));
    XR_TRY(mk(g.aHaptic, "haptic", XR_ACTION_TYPE_VIBRATION_OUTPUT));

    // پیوندها: دستهٔ Touch (Quest) و پروفایل ساده (هر دستهٔ دیگری)
    std::vector<XrActionSuggestedBinding> touch = {
        {g.aTrig, path("/user/hand/left/input/trigger/value")},
        {g.aTrig, path("/user/hand/right/input/trigger/value")},
        {g.aSqueeze, path("/user/hand/left/input/squeeze/value")},
        {g.aSqueeze, path("/user/hand/right/input/squeeze/value")},
        {g.aStick, path("/user/hand/left/input/thumbstick")},
        {g.aStick, path("/user/hand/right/input/thumbstick")},
        {g.aPrimary, path("/user/hand/left/input/x/click")},
        {g.aPrimary, path("/user/hand/right/input/a/click")},
        {g.aSecondary, path("/user/hand/left/input/y/click")},
        {g.aSecondary, path("/user/hand/right/input/b/click")},
        {g.aAim, path("/user/hand/left/input/aim/pose")},
        {g.aAim, path("/user/hand/right/input/aim/pose")},
        {g.aHaptic, path("/user/hand/left/output/haptic")},
        {g.aHaptic, path("/user/hand/right/output/haptic")},
    };
    XrInteractionProfileSuggestedBinding sb{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
    sb.interactionProfile = path("/interaction_profiles/oculus/touch_controller");
    sb.countSuggestedBindings = static_cast<uint32_t>(touch.size());
    sb.suggestedBindings = touch.data();
    XR_TRY(xrSuggestInteractionProfileBindings(g.instance, &sb));

    std::vector<XrActionSuggestedBinding> simple = {
        {g.aTrig, path("/user/hand/left/input/select/click")},
        {g.aTrig, path("/user/hand/right/input/select/click")},
        {g.aPrimary, path("/user/hand/left/input/menu/click")},
        {g.aPrimary, path("/user/hand/right/input/menu/click")},
        {g.aAim, path("/user/hand/left/input/aim/pose")},
        {g.aAim, path("/user/hand/right/input/aim/pose")},
        {g.aHaptic, path("/user/hand/left/output/haptic")},
        {g.aHaptic, path("/user/hand/right/output/haptic")},
    };
    sb.interactionProfile = path("/interaction_profiles/khr/simple_controller");
    sb.countSuggestedBindings = static_cast<uint32_t>(simple.size());
    sb.suggestedBindings = simple.data();
    XrResult sr = xrSuggestInteractionProfileBindings(g.instance, &sb);
    if (XR_FAILED(sr)) LOGW("simple_controller bindings rejected (%d)", static_cast<int>(sr));

    for (int h = 0; h < 2; h++) {
        XrActionSpaceCreateInfo as{XR_TYPE_ACTION_SPACE_CREATE_INFO};
        as.action = g.aAim;
        as.subactionPath = g.handPath[h];
        as.poseInActionSpace = ident;
        XR_TRY(xrCreateActionSpace(g.session, &as, &g.aimSpace[h]));
    }
    XrSessionActionSetsAttachInfo at{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};
    at.countActionSets = 1;
    at.actionSets = &g.set;
    XR_TRY(xrAttachSessionActionSets(g.session, &at));

    for (int i = 0; i < 2; i++) g.views[i] = XrView{XR_TYPE_VIEW};
    return "";
}

void putPose(float* o, const XrPosef& p) {
    o[0] = p.position.x; o[1] = p.position.y; o[2] = p.position.z;
    o[3] = p.orientation.x; o[4] = p.orientation.y; o[5] = p.orientation.z; o[6] = p.orientation.w;
}

int pollEvents() {
    if (g.instance == XR_NULL_HANDLE) return -1;
    for (;;) {
        XrEventDataBuffer ev{XR_TYPE_EVENT_DATA_BUFFER};
        if (xrPollEvent(g.instance, &ev) != XR_SUCCESS) break;
        switch (ev.type) {
            case XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED: {
                auto* s = reinterpret_cast<XrEventDataSessionStateChanged*>(&ev);
                g.sessionState = s->state;
                LOGI("session state -> %d", static_cast<int>(s->state));
                switch (s->state) {
                    case XR_SESSION_STATE_READY: {
                        XrSessionBeginInfo bi{XR_TYPE_SESSION_BEGIN_INFO};
                        bi.primaryViewConfigurationType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
                        if (XR_SUCCEEDED(xrBeginSession(g.session, &bi))) g.sessionRunning = true;
                        else LOGE("xrBeginSession failed");
                        break;
                    }
                    case XR_SESSION_STATE_STOPPING:
                        xrEndSession(g.session);
                        g.sessionRunning = false;
                        break;
                    case XR_SESSION_STATE_EXITING:
                    case XR_SESSION_STATE_LOSS_PENDING:
                        g.exitRequested = true;
                        break;
                    default:
                        break;
                }
                break;
            }
            case XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING:
                g.exitRequested = true;
                break;
            default:
                break;
        }
    }
    if (g.exitRequested) return -1;
    if (!g.sessionRunning) return 0;
    return g.sessionState == XR_SESSION_STATE_FOCUSED ? 2 : 1;
}

// −۱ = خطا (فریمی شروع نشد)، ۰ = فریم شروع شد ولی رسم لازم نیست، ۱ = رسم کن
int beginFrame(float* out) {
    memset(out, 0, sizeof(float) * F_SIZE);
    g.frameBegun = false;
    g.frameState = XrFrameState{XR_TYPE_FRAME_STATE};
    XrFrameWaitInfo wi{XR_TYPE_FRAME_WAIT_INFO};
    if (XR_FAILED(xrWaitFrame(g.session, &wi, &g.frameState))) return -1;
    XrFrameBeginInfo bi{XR_TYPE_FRAME_BEGIN_INFO};
    if (XR_FAILED(xrBeginFrame(g.session, &bi))) return -1;
    g.frameBegun = true;
    if (!g.frameState.shouldRender) return 0;

    const XrTime t = g.frameState.predictedDisplayTime;

    XrViewState vs{XR_TYPE_VIEW_STATE};
    XrViewLocateInfo li{XR_TYPE_VIEW_LOCATE_INFO};
    li.viewConfigurationType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
    li.displayTime = t;
    li.space = g.appSpace;
    uint32_t cnt = 0;
    g.views[0] = XrView{XR_TYPE_VIEW};
    g.views[1] = XrView{XR_TYPE_VIEW};
    if (XR_FAILED(xrLocateViews(g.session, &li, &vs, 2, &cnt, g.views)) || cnt != 2) return 0;
    const XrViewStateFlags need = XR_VIEW_STATE_POSITION_VALID_BIT | XR_VIEW_STATE_ORIENTATION_VALID_BIT;
    if ((vs.viewStateFlags & need) != need) return 0;

    for (int i = 0; i < 2; i++) {
        float* o = out + F_EYE + i * F_EYE_STRIDE;
        putPose(o, g.views[i].pose);
        o[7] = g.views[i].fov.angleLeft;
        o[8] = g.views[i].fov.angleRight;
        o[9] = g.views[i].fov.angleUp;
        o[10] = g.views[i].fov.angleDown;
    }

    XrSpaceLocation hl{XR_TYPE_SPACE_LOCATION};
    if (XR_SUCCEEDED(xrLocateSpace(g.viewSpace, g.appSpace, t, &hl))) {
        if ((hl.locationFlags & need) == need) {
            putPose(out + F_HEAD, hl.pose);
            out[F_HEAD_VALID] = 1.f;
        }
    }
    if (out[F_HEAD_VALID] < 0.5f) {  // جایگزین: میانگین دو چشم
        float* a = out + F_EYE;
        float* b = out + F_EYE + F_EYE_STRIDE;
        for (int k = 0; k < 3; k++) out[F_HEAD + k] = 0.5f * (a[k] + b[k]);
        for (int k = 3; k < 7; k++) out[F_HEAD + k] = a[k];
        out[F_HEAD_VALID] = 1.f;
    }

    // دسته‌ها
    XrActiveActionSet act{g.set, XR_NULL_PATH};
    XrActionsSyncInfo sy{XR_TYPE_ACTIONS_SYNC_INFO};
    sy.countActiveActionSets = 1;
    sy.activeActionSets = &act;
    if (XR_SUCCEEDED(xrSyncActions(g.session, &sy))) {
        for (int h = 0; h < 2; h++) {
            float* o = out + F_HAND + h * F_HAND_STRIDE;
            XrActionStateGetInfo gi{XR_TYPE_ACTION_STATE_GET_INFO};
            gi.subactionPath = g.handPath[h];

            gi.action = g.aAim;
            XrActionStatePose ps{XR_TYPE_ACTION_STATE_POSE};
            if (XR_SUCCEEDED(xrGetActionStatePose(g.session, &gi, &ps)) && ps.isActive) {
                XrSpaceLocation l{XR_TYPE_SPACE_LOCATION};
                if (XR_SUCCEEDED(xrLocateSpace(g.aimSpace[h], g.appSpace, t, &l)) && (l.locationFlags & need) == need) {
                    o[0] = 1.f;
                    putPose(o + 1, l.pose);
                }
            }
            XrActionStateFloat fs{XR_TYPE_ACTION_STATE_FLOAT};
            gi.action = g.aTrig;
            if (XR_SUCCEEDED(xrGetActionStateFloat(g.session, &gi, &fs)) && fs.isActive) o[8] = fs.currentState;
            gi.action = g.aSqueeze;
            fs = XrActionStateFloat{XR_TYPE_ACTION_STATE_FLOAT};
            if (XR_SUCCEEDED(xrGetActionStateFloat(g.session, &gi, &fs)) && fs.isActive) o[9] = fs.currentState;

            XrActionStateVector2f v2{XR_TYPE_ACTION_STATE_VECTOR2F};
            gi.action = g.aStick;
            if (XR_SUCCEEDED(xrGetActionStateVector2f(g.session, &gi, &v2)) && v2.isActive) {
                o[10] = v2.currentState.x;
                o[11] = v2.currentState.y;
            }
            XrActionStateBoolean bs{XR_TYPE_ACTION_STATE_BOOLEAN};
            gi.action = g.aPrimary;
            if (XR_SUCCEEDED(xrGetActionStateBoolean(g.session, &gi, &bs)) && bs.isActive && bs.currentState) o[12] = 1.f;
            bs = XrActionStateBoolean{XR_TYPE_ACTION_STATE_BOOLEAN};
            gi.action = g.aSecondary;
            if (XR_SUCCEEDED(xrGetActionStateBoolean(g.session, &gi, &bs)) && bs.isActive && bs.currentState) o[13] = 1.f;
        }
    }
    return 1;
}

bool acquireEye(int i) {
    if (i < 0 || i > 1 || !g.frameBegun) return false;
    Eye& e = g.eyes[i];
    if (e.sc == XR_NULL_HANDLE) return false;
    XrSwapchainImageAcquireInfo ai{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};
    uint32_t idx = 0;
    if (XR_FAILED(xrAcquireSwapchainImage(e.sc, &ai, &idx))) return false;
    XrSwapchainImageWaitInfo wi{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};
    wi.timeout = XR_INFINITE_DURATION;
    if (XR_FAILED(xrWaitSwapchainImage(e.sc, &wi)) || idx >= e.fbo.size()) {
        XrSwapchainImageReleaseInfo ri{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
        xrReleaseSwapchainImage(e.sc, &ri);
        return false;
    }
    e.cur = static_cast<int>(idx);
    glBindFramebuffer(GL_FRAMEBUFFER, e.fbo[idx]);
    glViewport(0, 0, e.w, e.h);
    return true;
}

void releaseEye(int i) {
    if (i < 0 || i > 1) return;
    Eye& e = g.eyes[i];
    if (e.cur < 0) return;
    const GLenum att[1] = {GL_DEPTH_ATTACHMENT};
    glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, att);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    XrSwapchainImageReleaseInfo ri{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
    xrReleaseSwapchainImage(e.sc, &ri);
    e.cur = -1;
}

void endFrame(bool rendered) {
    if (!g.frameBegun) return;
    g.frameBegun = false;
    XrCompositionLayerProjectionView pv[2];
    XrCompositionLayerProjection layer{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
    const XrCompositionLayerBaseHeader* layers[1] = {nullptr};
    XrFrameEndInfo ei{XR_TYPE_FRAME_END_INFO};
    ei.displayTime = g.frameState.predictedDisplayTime;
    ei.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
    if (rendered) {
        for (int i = 0; i < 2; i++) {
            pv[i] = XrCompositionLayerProjectionView{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW};
            pv[i].pose = g.views[i].pose;
            pv[i].fov = g.views[i].fov;
            pv[i].subImage.swapchain = g.eyes[i].sc;
            pv[i].subImage.imageRect.offset = {0, 0};
            pv[i].subImage.imageRect.extent = {g.eyes[i].w, g.eyes[i].h};
            pv[i].subImage.imageArrayIndex = 0;
        }
        layer.space = g.appSpace;
        layer.viewCount = 2;
        layer.views = pv;
        layers[0] = reinterpret_cast<const XrCompositionLayerBaseHeader*>(&layer);
        ei.layerCount = 1;
        ei.layers = layers;
    }
    XrResult r = xrEndFrame(g.session, &ei);
    if (XR_FAILED(r)) LOGW("xrEndFrame failed (%d)", static_cast<int>(r));
}

void haptic(int hand, float amplitude, int durationMs) {
    if (hand < 0 || hand > 1 || g.session == XR_NULL_HANDLE || g.aHaptic == XR_NULL_HANDLE) return;
    XrHapticVibration vib{XR_TYPE_HAPTIC_VIBRATION};
    vib.amplitude = amplitude < 0.f ? 0.f : (amplitude > 1.f ? 1.f : amplitude);
    vib.duration = static_cast<XrDuration>(durationMs) * 1000000LL;
    vib.frequency = XR_FREQUENCY_UNSPECIFIED;
    XrHapticActionInfo hi{XR_TYPE_HAPTIC_ACTION_INFO};
    hi.action = g.aHaptic;
    hi.subactionPath = g.handPath[hand];
    xrApplyHapticFeedback(g.session, &hi, reinterpret_cast<const XrHapticBaseHeader*>(&vib));
}

void destroyAll(JNIEnv* env) {
    for (int i = 0; i < 2; i++) {
        Eye& e = g.eyes[i];
        if (e.cur >= 0) releaseEye(i);
        if (!e.fbo.empty()) glDeleteFramebuffers(static_cast<GLsizei>(e.fbo.size()), e.fbo.data());
        if (e.depth) glDeleteRenderbuffers(1, &e.depth);
        if (e.sc != XR_NULL_HANDLE) xrDestroySwapchain(e.sc);
        e = Eye();
    }
    for (int h = 0; h < 2; h++) {
        if (g.aimSpace[h] != XR_NULL_HANDLE) xrDestroySpace(g.aimSpace[h]);
        g.aimSpace[h] = XR_NULL_HANDLE;
    }
    if (g.set != XR_NULL_HANDLE) xrDestroyActionSet(g.set);
    if (g.viewSpace != XR_NULL_HANDLE) xrDestroySpace(g.viewSpace);
    if (g.appSpace != XR_NULL_HANDLE) xrDestroySpace(g.appSpace);
    if (g.session != XR_NULL_HANDLE) xrDestroySession(g.session);
    if (g.instance != XR_NULL_HANDLE) xrDestroyInstance(g.instance);
    if (g.activity && env) env->DeleteGlobalRef(g.activity);
    g = State();
}

}  // namespace

// ─────────────────────────── JNI ───────────────────────────
#define JNI_FN(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_example_persianfontkeyboard_dictionary_vr_VrXrNative_##name

JNI_FN(jstring, nativeCreate)(JNIEnv* env, jclass, jobject activity, jlong dpy, jlong cfg, jlong ctx) {
    std::string err = createAll(env, activity, reinterpret_cast<EGLDisplay>(dpy),
                                reinterpret_cast<EGLConfig>(cfg), reinterpret_cast<EGLContext>(ctx));
    if (err.empty()) return nullptr;
    return env->NewStringUTF(err.c_str());
}

JNI_FN(void, nativeInfo)(JNIEnv* env, jclass, jintArray out) {
    jint v[5] = {g.eyes[0].w, g.eyes[0].h, g.floorLevel ? 1 : 0, g.srgb ? 1 : 0, g.eyes[0].msaa ? g.samples : 0};
    env->SetIntArrayRegion(out, 0, 5, v);
}

JNI_FN(jint, nativePollEvents)(JNIEnv*, jclass) { return pollEvents(); }

JNI_FN(jint, nativeBeginFrame)(JNIEnv* env, jclass, jfloatArray out) {
    float tmp[F_SIZE];
    int r = beginFrame(tmp);
    env->SetFloatArrayRegion(out, 0, F_SIZE, tmp);
    return r;
}

JNI_FN(jboolean, nativeAcquireEye)(JNIEnv*, jclass, jint eye) { return acquireEye(eye) ? JNI_TRUE : JNI_FALSE; }

JNI_FN(void, nativeReleaseEye)(JNIEnv*, jclass, jint eye) { releaseEye(eye); }

JNI_FN(void, nativeEndFrame)(JNIEnv*, jclass, jboolean rendered) { endFrame(rendered == JNI_TRUE); }

JNI_FN(void, nativeHaptic)(JNIEnv*, jclass, jint hand, jfloat amplitude, jint ms) { haptic(hand, amplitude, ms); }

JNI_FN(void, nativeRequestExit)(JNIEnv*, jclass) {
    if (g.session != XR_NULL_HANDLE && g.sessionRunning) xrRequestExitSession(g.session);
}

JNI_FN(void, nativeDestroy)(JNIEnv* env, jclass) { destroyAll(env); }
