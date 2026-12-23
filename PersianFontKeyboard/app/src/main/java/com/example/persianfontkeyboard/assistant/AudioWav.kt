package com.example.persianfontkeyboard.assistant

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** صدای فایل یا فیلم را به WAV تک‌کاناله ۱۶ کیلوهرتز (حداکثر ۳۰ ثانیه) برای مدل تبدیل می‌کند. */
object AudioWav {
    fun make(c: Context, uri: Uri): String {
        val source = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source.setDataSource(c, uri, null)
            val track = (0 until source.trackCount).first { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            source.selectTrack(track)
            val format = source.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val out = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var position = 0.0
            val deadline = System.currentTimeMillis() + 30_000
            while (out.size() < 16000 * 2 * 30 && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = source.readSampleData(decoder.getInputBuffer(i)!!, 0)
                        inputDone = n < 0
                        decoder.queueInputBuffer(i, 0, maxOf(n, 0), maxOf(source.sampleTime, 0), if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        source.advance()
                    }
                }
                val o = decoder.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    val buffer = decoder.getOutputBuffer(o)!!
                    buffer.position(info.offset); buffer.limit(info.offset + info.size)
                    val pcm = buffer.slice().order(ByteOrder.nativeOrder()).asShortBuffer()
                    val frames = pcm.limit() / channels
                    while (position < frames && out.size() < 16000 * 2 * 30) {
                        var sum = 0
                        for (ch in 0 until channels) sum += pcm.get(position.toInt() * channels + ch)
                        val v = sum / channels
                        out.write(v and 255); out.write((v shr 8) and 255)
                        position += rate / 16000.0
                    }
                    position -= frames
                    decoder.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            check(out.size() > 0)
            val data = out.toByteArray()
            val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVEfmt ".toByteArray())
                .putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
                .put("data".toByteArray()).putInt(data.size)
            val dir = File(c.noBackupFilesDir, "assistant_media").apply { mkdirs() }
            val file = File(dir, "${System.currentTimeMillis()}.wav")
            file.writeBytes(head.array() + data)
            return file.path
        } finally {
            runCatching { codec?.release() }
            source.release()
        }
    }
}
