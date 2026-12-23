package com.example.persianfontkeyboard

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper

/** ورودی کیبورد/پد MIDI متصل به گوشی (USB یا دستگاهی که سیستم وصل کرده است). */
class MidiInput(context: Context, private val onNote: (Int, Int, Int) -> Unit, private val onBend: (Int, Float) -> Unit, private val onControl: (Boolean?, Float?) -> Unit, private val onConnect: (String) -> Unit) {
    private val manager = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val devices = ArrayList<MidiDevice>()
    private val handler = Handler(Looper.getMainLooper())
    private var active = false

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) = open(info)
    }

    @Suppress("DEPRECATION")
    fun start() {
        val m = manager ?: return
        active = true
        m.registerDeviceCallback(callback, handler)
        m.devices.forEach { open(it) }
    }

    private fun open(info: MidiDeviceInfo) {
        if (info.outputPortCount == 0) return
        manager?.openDevice(info, { device ->
            if (device == null) return@openDevice
            if (!active) { device.close(); return@openDevice }
            devices.add(device)
            device.openOutputPort(0)?.connect(receiver())
            onConnect(info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI")
        }, handler)
    }

    private fun receiver() = object : MidiReceiver() {
        private var status = 0
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            var i = offset
            val end = offset + count
            while (i < end) {
                val b = msg[i].toInt() and 255
                if (b >= 0x80) { if (b < 0xF8) status = b; i++; continue }
                val kind = status and 0xF0
                val ch = status and 15
                val next = if (i + 1 < end) msg[i + 1].toInt() else 0
                if (kind == 0x90 && next > 0) onNote(b, next, ch)
                if (kind == 0xB0 && b == 64) onControl(next >= 64, null)
                if (kind == 0xD0) onControl(null, 0.6f + b / 127f * 0.8f)
                // کانال اول معمولی (±۲)، کانال‌های دیگر MPE (±۴۸ نیم‌پرده)
                if (kind == 0xE0) onBend(ch, ((next shl 7 or b) - 8192) / 8192f * if (ch == 0) 2 else 48)
                i += if (kind == 0xC0 || kind == 0xD0 || status >= 0xF0) 1 else 2
            }
        }
    }

    fun stop() {
        if (!active) return
        active = false
        manager?.unregisterDeviceCallback(callback)
        devices.forEach { try { it.close() } catch (_: Exception) {} }
        devices.clear()
    }
}
