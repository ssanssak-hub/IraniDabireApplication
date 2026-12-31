package com.example.persianfontkeyboard.physical

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.input.InputManager
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import com.example.persianfontkeyboard.AppLang
import java.util.concurrent.CopyOnWriteArrayList

/** راه اتصال کیبورد یا ماوس. */
enum class InputLink { USB, BLUETOOTH, REMOTE, OTHER }

/** یک کیبورد یا ماوسِ فیزیکیِ وصل‌شده. */
data class PhysicalDevice(
    val id: Int,
    val name: String,
    val isKeyboard: Boolean,
    val isMouse: Boolean,
    val link: InputLink
)

/**
 * شناسایی کیبورد و ماوس فیزیکی (بلوتوثی، USB/OTG، گیرندهٔ بی‌سیم ۲٫۴ گیگاهرتز، و دستگاه‌های ورودیِ مجازی
 * که برنامه‌های «کیبورد و ماوس از راه وای‌فای» می‌سازند) و آگاه کردن شنونده‌ها هنگام وصل و قطع شدن.
 */
object PhysicalInputManager {

    interface Listener {
        fun onDevicesChanged()
    }

    private val listeners = CopyOnWriteArrayList<Listener>()
    private val main = Handler(Looper.getMainLooper())
    private var registered = false

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) { notifyChanged() }
        override fun onInputDeviceRemoved(deviceId: Int) { notifyChanged() }
        override fun onInputDeviceChanged(deviceId: Int) { notifyChanged() }
    }

    private val REMOTE_NAME = Regex(
        "virtual|uinput|remote|wifi|wi-fi|vnc|scrcpy|rdp|sunshine|moonlight|steam|vysor|teamviewer|anydesk|rustdesk",
        RegexOption.IGNORE_CASE
    )

    /** یک‌بار صدا بزنید (از StudioApp)؛ دوباره صدا زدن اثری ندارد. */
    fun start(c: Context) {
        if (registered) return
        val im = c.applicationContext.getSystemService(Context.INPUT_SERVICE) as? InputManager ?: return
        try {
            im.registerInputDeviceListener(deviceListener, main)
            registered = true
        } catch (_: Throwable) {
        }
    }

    fun addListener(l: Listener) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    private fun notifyChanged() {
        for (l in listeners) {
            try { l.onDevicesChanged() } catch (_: Throwable) {}
        }
    }

    fun isPhysicalKeyboard(d: InputDevice?): Boolean =
        d != null && !d.isVirtual &&
            (d.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
            d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC

    fun isMouse(d: InputDevice?): Boolean =
        d != null && !d.isVirtual && (d.sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE

    /** فهرست کیبوردها و ماوس‌های وصل‌شده. */
    fun devices(c: Context): List<PhysicalDevice> {
        val usb = usbKeys(c)
        val bt = bluetoothNames(c)
        val out = ArrayList<PhysicalDevice>()
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            val kb = isPhysicalKeyboard(d)
            val ms = isMouse(d)
            if (!kb && !ms) continue
            out += PhysicalDevice(id, d.name ?: "?", kb, ms, classify(d, usb, bt))
        }
        return out
    }

    // فقط خودِ دستگاه‌های ورودی؛ بدون پرس‌وجوی USB و بلوتوث (این‌ها مدام صدا زده می‌شوند)
    fun hasKeyboard(c: Context): Boolean =
        InputDevice.getDeviceIds().any { isPhysicalKeyboard(InputDevice.getDevice(it)) }
    fun hasMouse(c: Context): Boolean =
        InputDevice.getDeviceIds().any { isMouse(InputDevice.getDevice(it)) }

    private fun classify(d: InputDevice, usb: Set<Long>, bt: Set<String>): InputLink {
        val key = (d.vendorId.toLong() shl 16) or d.productId.toLong()
        if (d.vendorId != 0 && usb.contains(key)) return InputLink.USB
        val n = d.name ?: ""
        if (bt.contains(n.lowercase())) return InputLink.BLUETOOTH
        if (REMOTE_NAME.containsMatchIn(n)) return InputLink.REMOTE
        return InputLink.OTHER
    }

    private fun usbKeys(c: Context): Set<Long> = try {
        val um = c.getSystemService(Context.USB_SERVICE) as? UsbManager
        val set = HashSet<Long>()
        um?.deviceList?.values?.forEach { set.add((it.vendorId.toLong() shl 16) or it.productId.toLong()) }
        set
    } catch (_: Throwable) {
        emptySet()
    }

    @SuppressLint("MissingPermission")
    private fun bluetoothNames(c: Context): Set<String> = try {
        val bm = c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val set = HashSet<String>()
        bm?.adapter?.bondedDevices?.forEach { dev -> dev.name?.let { set.add(it.lowercase()) } }
        set
    } catch (_: Throwable) {
        // بدون مجوز «دستگاه‌های نزدیک» نام‌ها خوانده نمی‌شود؛ مهم نیست، دستگاه همچنان کار می‌کند
        emptySet()
    }

    fun linkTitle(l: InputLink): String = when (l) {
        InputLink.USB -> AppLang.t("USB / OTG (کابل یا گیرندهٔ بی‌سیم)", "USB / OTG (cable or wireless dongle)")
        InputLink.BLUETOOTH -> AppLang.t("بلوتوث", "Bluetooth")
        InputLink.REMOTE -> AppLang.t("وای‌فای / از راه دور (دستگاه ورودی مجازی)", "Wi-Fi / remote (virtual input device)")
        InputLink.OTHER -> AppLang.t("بی‌سیم یا نامشخص", "Wireless or unknown")
    }
}
