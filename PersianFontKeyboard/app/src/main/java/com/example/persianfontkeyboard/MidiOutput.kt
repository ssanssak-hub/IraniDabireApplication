package com.example.persianfontkeyboard

import android.content.Context
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Handler
import android.os.Looper

/** نت‌های در حال پخش را به دستگاه MIDI بیرونی می‌فرستد. */
class MidiOutput(context: Context) {
    private val manager = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val handler = Handler(Looper.getMainLooper())
    private val ports = ArrayList<MidiInputPort>()
    private val devices = ArrayList<android.media.midi.MidiDevice>()
    private var generation = 0

    @Suppress("DEPRECATION")
    fun start() {
        val m = manager ?: return
        val id = ++generation
        for (info in m.devices) if (info.inputPortCount > 0)
            m.openDevice(info, { d ->
                if (d != null && id != generation) d.close()
                else if (d != null) { devices.add(d); d.openInputPort(0)?.let { ports.add(it) } }
            }, handler)
    }

    private fun send(vararg b: Int) {
        val data = ByteArray(b.size) { b[it].toByte() }
        ports.forEach { try { it.send(data, 0, data.size) } catch (_: Exception) {} }
    }

    fun play(n: Note) {
        handler.post {
            val key = n.pitch.toInt().coerceIn(0, 127)
            val quarter = n.inst != Inst.DRUMS && n.pitch - key > 0.25f
            val ch = if (n.inst == Inst.DRUMS) 9 else if (quarter) 1 else 0
            if (quarter) send(0xE1, 0, 0x50)
            if (n.inst != Inst.DRUMS) send(0xC0 + ch, n.inst.gm)
            send(0x90 + ch, key, (n.vel * 96).toInt().coerceIn(1, 127))
            handler.postDelayed({ send(0x80 + ch, key, 0) }, 300)
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        for (ch in intArrayOf(0, 1, 9)) send(0xB0 + ch, 123, 0)
        ports.forEach { try { it.close() } catch (_: Exception) {} }
        ports.clear()
        devices.forEach { try { it.close() } catch (_: Exception) {} }
        devices.clear()
        generation++
    }
}
