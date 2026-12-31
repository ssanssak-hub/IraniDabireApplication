package com.example.persianfontkeyboard.physical

import android.text.InputType
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * منطق خالصِ «پشتیبانی از کیبورد و ماوس فیزیکی» (بدون هیچ وابستگی به رابط کاربری)
 * تا با آزمون واحد بررسی شود: چیدمان فارسی، میان‌بر تعویض زبان، ریاضی ماوس، و نگاشت کلیدها در تالار VR.
 */

/** میان‌بر تعویض زبان نوشتن (فارسی ⇄ انگلیسی) با کیبورد فیزیکی. */
enum class SwitchShortcut(val key: String) {
    ALT_SHIFT("alt_shift"),
    CTRL_SHIFT("ctrl_shift"),
    CTRL_SPACE("ctrl_space"),
    CAPS_LOCK("caps_lock"),
    NONE("none");

    companion object {
        fun fromKey(k: String?): SwitchShortcut = values().firstOrNull { it.key == k } ?: ALT_SHIFT
    }
}

/**
 * چیدمان استاندارد فارسی (ISIRI 9147 / چیدمان فارسیِ ویندوز) روی کلیدهای فیزیکیِ QWERTY.
 * کلید فیزیکی همان کلید می‌ماند؛ فقط نویسه‌ای که درج می‌شود فارسی است.
 */
object PersianKeyLayout {

    private class Pair2(val normal: String, val shifted: String)

    private const val ZWNJ = "\u200C"
    private const val ZWJ = "\u200D"

    private val table: Map<Int, Pair2> = HashMap<Int, Pair2>().apply {
        // ردیف اعداد
        put(KeyEvent.KEYCODE_GRAVE, Pair2(ZWJ, "÷"))
        put(KeyEvent.KEYCODE_1, Pair2("۱", "!"))
        put(KeyEvent.KEYCODE_2, Pair2("۲", "٬"))
        put(KeyEvent.KEYCODE_3, Pair2("۳", "٫"))
        put(KeyEvent.KEYCODE_4, Pair2("۴", "﷼"))
        put(KeyEvent.KEYCODE_5, Pair2("۵", "٪"))
        put(KeyEvent.KEYCODE_6, Pair2("۶", "×"))
        put(KeyEvent.KEYCODE_7, Pair2("۷", "،"))
        put(KeyEvent.KEYCODE_8, Pair2("۸", "*"))
        put(KeyEvent.KEYCODE_9, Pair2("۹", ")"))
        put(KeyEvent.KEYCODE_0, Pair2("۰", "("))
        put(KeyEvent.KEYCODE_MINUS, Pair2("-", "\u0640"))
        put(KeyEvent.KEYCODE_EQUALS, Pair2("=", "+"))
        // ردیف بالا
        put(KeyEvent.KEYCODE_Q, Pair2("ض", "\u0652"))
        put(KeyEvent.KEYCODE_W, Pair2("ص", "\u064C"))
        put(KeyEvent.KEYCODE_E, Pair2("ث", "\u064D"))
        put(KeyEvent.KEYCODE_R, Pair2("ق", "\u064B"))
        put(KeyEvent.KEYCODE_T, Pair2("ف", "\u064F"))
        put(KeyEvent.KEYCODE_Y, Pair2("غ", "\u0650"))
        put(KeyEvent.KEYCODE_U, Pair2("ع", "\u064E"))
        put(KeyEvent.KEYCODE_I, Pair2("ه", "\u0651"))
        put(KeyEvent.KEYCODE_O, Pair2("خ", "]"))
        put(KeyEvent.KEYCODE_P, Pair2("ح", "["))
        put(KeyEvent.KEYCODE_LEFT_BRACKET, Pair2("ج", "}"))
        put(KeyEvent.KEYCODE_RIGHT_BRACKET, Pair2("چ", "{"))
        put(KeyEvent.KEYCODE_BACKSLASH, Pair2("\\", "|"))
        // ردیف میانی
        put(KeyEvent.KEYCODE_A, Pair2("ش", "ؤ"))
        put(KeyEvent.KEYCODE_S, Pair2("س", "ئ"))
        put(KeyEvent.KEYCODE_D, Pair2("ی", "ي"))
        put(KeyEvent.KEYCODE_F, Pair2("ب", "إ"))
        put(KeyEvent.KEYCODE_G, Pair2("ل", "أ"))
        put(KeyEvent.KEYCODE_H, Pair2("ا", "آ"))
        put(KeyEvent.KEYCODE_J, Pair2("ت", "\u0640"))
        put(KeyEvent.KEYCODE_K, Pair2("ن", "«"))
        put(KeyEvent.KEYCODE_L, Pair2("م", "»"))
        put(KeyEvent.KEYCODE_SEMICOLON, Pair2("ک", ":"))
        put(KeyEvent.KEYCODE_APOSTROPHE, Pair2("گ", "؛"))
        // ردیف پایین
        put(KeyEvent.KEYCODE_Z, Pair2("ظ", "ك"))
        put(KeyEvent.KEYCODE_X, Pair2("ط", "\u0653"))
        put(KeyEvent.KEYCODE_C, Pair2("ز", "ژ"))
        put(KeyEvent.KEYCODE_V, Pair2("ر", "\u0670"))
        put(KeyEvent.KEYCODE_B, Pair2("ذ", ZWNJ))
        put(KeyEvent.KEYCODE_N, Pair2("د", "\u0654"))
        put(KeyEvent.KEYCODE_M, Pair2("پ", "ء"))
        put(KeyEvent.KEYCODE_COMMA, Pair2("و", "<"))
        put(KeyEvent.KEYCODE_PERIOD, Pair2(".", ">"))
        put(KeyEvent.KEYCODE_SLASH, Pair2("/", "؟"))
    }

    private val persianDigitKeys = intArrayOf(
        KeyEvent.KEYCODE_NUMPAD_0, KeyEvent.KEYCODE_NUMPAD_1, KeyEvent.KEYCODE_NUMPAD_2,
        KeyEvent.KEYCODE_NUMPAD_3, KeyEvent.KEYCODE_NUMPAD_4, KeyEvent.KEYCODE_NUMPAD_5,
        KeyEvent.KEYCODE_NUMPAD_6, KeyEvent.KEYCODE_NUMPAD_7, KeyEvent.KEYCODE_NUMPAD_8,
        KeyEvent.KEYCODE_NUMPAD_9
    )

    private val digitKeys = intArrayOf(
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4,
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_9
    )

    private val PERSIAN_DIGITS = "۰۱۲۳۴۵۶۷۸۹"

    /**
     * نویسهٔ فارسیِ این کلید، یا null اگر کلید باید همان رفتار عادی را داشته باشد.
     * @param persianDigits true = ارقام ردیف بالا و صفحه‌شمار فارسی (۱۲۳)؛ false = ارقام لاتین (123)
     * @param zwnjOnShiftSpace true = Shift+Space نیم‌فاصله (ZWNJ) می‌نویسد
     */
    fun map(
        keyCode: Int,
        shift: Boolean,
        persianDigits: Boolean = true,
        zwnjOnShiftSpace: Boolean = true
    ): String? {
        if (keyCode == KeyEvent.KEYCODE_SPACE) return if (shift && zwnjOnShiftSpace) ZWNJ else null
        val np = persianDigitKeys.indexOf(keyCode)
        if (np >= 0) return if (persianDigits) PERSIAN_DIGITS[np].toString() else null
        val e = table[keyCode] ?: return null
        // ارقام ردیف بالا بدون شیفت: اگر کاربر ارقام لاتین خواسته باشد همان عدد لاتین
        val d = digitKeys.indexOf(keyCode)
        if (d >= 0 && !shift && !persianDigits) return d.toString()
        return if (shift) e.shifted else e.normal
    }

    /** آیا این کلید در چیدمان فارسی چیزی می‌نویسد؟ */
    fun handles(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_SPACE || table.containsKey(keyCode) || persianDigitKeys.contains(keyCode)
}

/** کدام کادرهای متنی چیدمان فارسی می‌گیرند. رمز، ایمیل و نشانی وب باید لاتین بمانند. */
object PersianTargetRule {
    private val latinOnly = intArrayOf(
        InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_URI
    )

    fun accepts(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == 0) return true
        if (cls != InputType.TYPE_CLASS_TEXT) return false
        return (inputType and InputType.TYPE_MASK_VARIATION) !in latinOnly
    }
}

/** کارهایی که میان‌برهای کیبورد در «استودیو ویرایش نگاره» و «سامانه قلم نوری» انجام می‌دهند. */
enum class EditorAction {
    UNDO, REDO, SAVE, DUPLICATE, DELETE, PASTE, COPY, ADD_TEXT, OPEN, EDIT, DESELECT, NEXT, HELP,
    MOVE_LEFT, MOVE_RIGHT, MOVE_UP, MOVE_DOWN, BIGGER, SMALLER, ROTATE_LEFT, ROTATE_RIGHT,
    LAYER_UP, LAYER_DOWN, ERASER, FIT, NEW_PAGE, MIRROR, SAVE_PROJECT
}

object EditorShortcuts {
    /** null = این کلید میان‌بر نیست و رفتار عادی خودش را دارد. بر پایهٔ کلید فیزیکی است، پس با چیدمان فارسی هم کار می‌کند. */
    fun actionFor(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): EditorAction? {
        if (alt) return null
        if (ctrl) return when (keyCode) {
            KeyEvent.KEYCODE_Z -> if (shift) EditorAction.REDO else EditorAction.UNDO
            KeyEvent.KEYCODE_Y -> EditorAction.REDO
            KeyEvent.KEYCODE_S -> if (shift) EditorAction.SAVE_PROJECT else EditorAction.SAVE
            KeyEvent.KEYCODE_D -> EditorAction.DUPLICATE
            KeyEvent.KEYCODE_V -> EditorAction.PASTE
            KeyEvent.KEYCODE_C -> EditorAction.COPY
            KeyEvent.KEYCODE_T -> EditorAction.ADD_TEXT
            KeyEvent.KEYCODE_O -> EditorAction.OPEN
            KeyEvent.KEYCODE_N -> EditorAction.NEW_PAGE
            else -> null
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DEL -> EditorAction.DELETE
            KeyEvent.KEYCODE_F2 -> EditorAction.EDIT
            KeyEvent.KEYCODE_ESCAPE -> EditorAction.DESELECT
            KeyEvent.KEYCODE_TAB -> EditorAction.NEXT
            KeyEvent.KEYCODE_F1 -> EditorAction.HELP
            KeyEvent.KEYCODE_DPAD_LEFT -> EditorAction.MOVE_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> EditorAction.MOVE_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> EditorAction.MOVE_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> EditorAction.MOVE_DOWN
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> EditorAction.BIGGER
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> EditorAction.SMALLER
            KeyEvent.KEYCODE_LEFT_BRACKET -> EditorAction.ROTATE_LEFT
            KeyEvent.KEYCODE_RIGHT_BRACKET -> EditorAction.ROTATE_RIGHT
            KeyEvent.KEYCODE_PAGE_UP -> EditorAction.LAYER_UP
            KeyEvent.KEYCODE_PAGE_DOWN -> EditorAction.LAYER_DOWN
            KeyEvent.KEYCODE_E -> EditorAction.ERASER
            KeyEvent.KEYCODE_M -> EditorAction.MIRROR
            KeyEvent.KEYCODE_0 -> EditorAction.FIT
            else -> null
        }
    }
}

/** نتیجهٔ بررسی یک رویداد برای میان‌بر تعویض زبان. */
enum class SwitchResult { NONE, TOGGLE, TOGGLE_AND_CONSUME }

/**
 * تشخیص میان‌بر تعویض زبان. Alt+Shift و Ctrl+Shift مثل ویندوز «هنگام رها کردن» کار می‌کنند
 * (اگر میانشان کلید دیگری زده شود، تعویض نمی‌شود).
 *
 * توجه: روی اندروید، Ctrl+Space را خودِ سیستم برای عوض کردن کیبورد می‌گیرد و ممکن است به برنامه نرسد؛
 * به همین دلیل پیش‌فرض Alt+Shift است.
 */
class LayoutSwitchDetector(var shortcut: SwitchShortcut = SwitchShortcut.ALT_SHIFT) {

    private var armed = false

    fun reset() { armed = false }

    fun onKey(keyCode: Int, down: Boolean, ctrl: Boolean, alt: Boolean, shift: Boolean, repeat: Int): SwitchResult {
        when (shortcut) {
            SwitchShortcut.NONE -> return SwitchResult.NONE
            SwitchShortcut.CAPS_LOCK ->
                return if (keyCode == KeyEvent.KEYCODE_CAPS_LOCK && down && repeat == 0) SwitchResult.TOGGLE_AND_CONSUME
                else SwitchResult.NONE
            SwitchShortcut.CTRL_SPACE ->
                return if (keyCode == KeyEvent.KEYCODE_SPACE && down && repeat == 0 && ctrl && !alt) SwitchResult.TOGGLE_AND_CONSUME
                else SwitchResult.NONE
            else -> {}
        }
        val isMod = isModifier(keyCode)
        if (down) {
            if (!isMod) {
                armed = false
            } else if (repeat == 0) {
                val comboHeld = when (shortcut) {
                    SwitchShortcut.ALT_SHIFT -> alt && shift && !ctrl
                    SwitchShortcut.CTRL_SHIFT -> ctrl && shift && !alt
                    else -> false
                }
                if (comboHeld) armed = true
            }
            return SwitchResult.NONE
        }
        if (isMod && armed) {
            armed = false
            return SwitchResult.TOGGLE
        }
        return SwitchResult.NONE
    }

    companion object {
        fun isModifier(keyCode: Int): Boolean =
            keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT ||
                keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT ||
                keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
    }
}

/** ریاضی ماوس: نگاه، چرخ، هدف‌گیری در هدست. */
object MouseMath {

    /** رادیان بر پیکسل در حساسیت ۵ (میانهٔ ۱ تا ۱۰). */
    const val BASE_RAD_PER_PX = 0.0035f

    fun sensitivityScale(sens: Int): Float = sens.coerceIn(1, 10) / 5f

    /** جابه‌جایی نشانگر (پیکسل) ← [چرخش افقی، چرخش عمودی] به رادیان. */
    fun lookDelta(dx: Float, dy: Float, sens: Int, invertY: Boolean): FloatArray {
        val k = BASE_RAD_PER_PX * sensitivityScale(sens)
        val yaw = dx * k
        val pitch = (if (invertY) dy else -dy) * k
        return floatArrayOf(yaw, pitch)
    }

    /** چرخ ماوس ← متر راه رفتن (مثبت = جلو). هر «تق» چرخ = [stepMeters]. */
    fun wheelToMeters(scroll: Float, stepMeters: Float, invert: Boolean): Float {
        val s = if (invert) -scroll else scroll
        return (s * stepMeters).coerceIn(-3f, 3f)
    }

    const val AIM_MAX_YAW = 0.75f
    const val AIM_MAX_PITCH = 0.55f

    /** افزودن حرکت ماوس به نشانهٔ هدست (نسبت به جهت سر)؛ نتیجه در بازهٔ مجاز می‌ماند. */
    fun addAim(cur: FloatArray, dYaw: Float, dPitch: Float) {
        cur[0] = (cur[0] + dYaw).coerceIn(-AIM_MAX_YAW, AIM_MAX_YAW)
        cur[1] = (cur[1] + dPitch).coerceIn(-AIM_MAX_PITCH, AIM_MAX_PITCH)
    }

    /**
     * جهت پرتوی ماوس در هدست: جهت نگاه سر (f) به‌اندازهٔ yaw به راست و pitch به بالا چرخانده می‌شود.
     * بردار f یکه فرض می‌شود. خروجی یکه است.
     */
    fun aimDirection(fx: Float, fy: Float, fz: Float, yaw: Float, pitch: Float): FloatArray {
        // راست = f × (0,1,0)
        var rx = fy * 0f - fz * 1f
        var ry = fz * 0f - fx * 0f
        var rz = fx * 1f - fy * 0f
        var rl = sqrt(rx * rx + ry * ry + rz * rz)
        if (rl < 1e-4f) { rx = 1f; ry = 0f; rz = 0f; rl = 1f }
        rx /= rl; ry /= rl; rz /= rl
        // بالا = r × f
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx
        val cy = cos(yaw); val sy = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
        var dx = fx * cy * cp + rx * sy * cp + ux * sp
        var dy = fy * cy * cp + ry * sy * cp + uy * sp
        var dz = fz * cy * cp + rz * sy * cp + uz * sp
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l > 1e-6f) { dx /= l; dy /= l; dz /= l }
        return floatArrayOf(dx, dy, dz)
    }

    fun deadzone(v: Float, dz: Float = 0.001f): Float = if (abs(v) < dz) 0f else v
}

/** کارهایی که کلیدهای کیبورد فیزیکی در تالار VR انجام می‌دهند. */
enum class VrKeyAction {
    NONE, FORWARD, BACK, LEFT, RIGHT, TURN_LEFT, TURN_RIGHT, SELECT, RECENTER,
    ESCAPE, TOGGLE_MOUSE_LOOK, TOGGLE_MAP, CYCLE_THEME, CYCLE_WEATHER, TOGGLE_PANEL,
    HELP, RUN, FAVORITE, SLOT
}

object VrKeyMap {

    fun actionFor(keyCode: Int): VrKeyAction = when (keyCode) {
        KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> VrKeyAction.FORWARD
        KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> VrKeyAction.BACK
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> VrKeyAction.LEFT
        KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> VrKeyAction.RIGHT
        KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_PAGE_UP -> VrKeyAction.TURN_LEFT
        KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_PAGE_DOWN -> VrKeyAction.TURN_RIGHT
        KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_DPAD_CENTER -> VrKeyAction.SELECT
        KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MOVE_HOME -> VrKeyAction.RECENTER
        KeyEvent.KEYCODE_ESCAPE -> VrKeyAction.ESCAPE
        KeyEvent.KEYCODE_TAB -> VrKeyAction.TOGGLE_MOUSE_LOOK
        KeyEvent.KEYCODE_M -> VrKeyAction.TOGGLE_MAP
        KeyEvent.KEYCODE_T -> VrKeyAction.CYCLE_THEME
        KeyEvent.KEYCODE_G -> VrKeyAction.CYCLE_WEATHER
        KeyEvent.KEYCODE_P -> VrKeyAction.TOGGLE_PANEL
        KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_SLASH -> VrKeyAction.HELP
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> VrKeyAction.RUN
        KeyEvent.KEYCODE_F -> VrKeyAction.FAVORITE
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_0 -> VrKeyAction.SLOT
        else -> VrKeyAction.NONE
    }

    /** شمارهٔ لوح برای کلیدهای ۱ تا ۹ و ۰ (۱ → لوح ۰ … ۰ → لوح ۹)، وگرنه −۱. */
    fun slotFor(keyCode: Int): Int = when (keyCode) {
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_1
        KeyEvent.KEYCODE_0 -> 9
        else -> -1
    }

    /** سرعت دویدن با Shift نسبت به راه رفتن عادی. */
    const val RUN_FACTOR = 1.7f
}

/** رنگ‌های نشانگر ماوس در تالار VR. */
object VrCursorPalette {
    val colors: IntArray = intArrayOf(
        0xFFFFCC40.toInt(), // زرین
        0xFFFFFFFF.toInt(), // سفید
        0xFF4DD0E1.toInt(), // فیروزه‌ای
        0xFF81C784.toInt(), // سبز
        0xFFFF8A80.toInt(), // سرخ
        0xFFB388FF.toInt()  // بنفش
    )
    val namesFa = listOf("زرین", "سفید", "فیروزه‌ای", "سبز", "سرخ", "بنفش")
    val namesEn = listOf("Gold", "White", "Turquoise", "Green", "Red", "Violet")

    fun color(i: Int): Int = colors[i.coerceIn(0, colors.size - 1)]
    fun rgb(i: Int): FloatArray {
        val c = color(i)
        return floatArrayOf(
            ((c shr 16) and 0xFF) / 255f,
            ((c shr 8) and 0xFF) / 255f,
            (c and 0xFF) / 255f
        )
    }
}

/** شکل نشانگر ماوس در تالار VR. */
enum class VrCursorStyle(val key: Int) {
    DOT(0), RING(1), CROSS(2), ARROW(3);

    companion object {
        fun fromKey(k: Int): VrCursorStyle = values().firstOrNull { it.key == k } ?: RING
    }
}
