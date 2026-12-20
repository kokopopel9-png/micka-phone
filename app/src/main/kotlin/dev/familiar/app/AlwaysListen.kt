package dev.familiar.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Always-on voice: continuous mic listening with energy VAD in the
 * accessibility service process. Each utterance is transcribed by the
 * Whisper middleman; only utterances containing a wake word
 * ("Muse" / "Micka" / မြူး / မစ်ကာ) are acted on, the rest are discarded.
 * Honest limits: this uses the microphone constantly (battery + privacy),
 * and every utterance is sent to the STT provider, so it is off by default
 * behind an explicit toggle.
 */
object AlwaysListen {
    @Volatile private var running = false
    private val main = Handler(Looper.getMainLooper())
    private val wakeWords = listOf("muse", "micka", "မြူး", "မစ်ကာ", "မူး")

    fun isOn(context: Context): Boolean =
        context.getSharedPreferences("voice", Context.MODE_PRIVATE).getBoolean("always_on", false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences("voice", Context.MODE_PRIVATE).edit().putBoolean("always_on", on).apply()
        if (on) start(context.applicationContext) else stop()
    }

    fun start(context: Context) {
        if (running) return
        if (VoiceStt.apiKey(context).isBlank()) { toast(context, "STT API key အရင် ထည့်ပါ"); return }
        running = true
        thread(name = "always-listen") { loop(context) }
        toast(context, "Always-on voice ဖွင့်ပြီ — \"Muse\" လို့ စပြောပါ")
    }

    fun stop() { running = false }

    private fun toast(context: Context, msg: String) =
        main.post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }

    private fun loop(context: Context) {
        val rate = 16000
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) { running = false; return }
        val recorder = try {
            @Suppress("MissingPermission")
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
        } catch (_: Exception) { running = false; return }
        try {
            recorder.startRecording()
            val frame = ShortArray(rate / 10) // 100ms
            var utterance = mutableListOf<Short>()
            var silentFrames = 0
            var speaking = false
            var noiseFloor = 300.0
            while (running) {
                val read = recorder.read(frame, 0, frame.size)
                if (read <= 0) continue
                var sum = 0.0
                for (i in 0 until read) sum += frame[i].toDouble() * frame[i]
                val rms = sqrt(sum / read)
                if (!speaking) noiseFloor = noiseFloor * 0.95 + rms * 0.05
                val threshold = maxOf(600.0, noiseFloor * 3)
                if (rms > threshold) {
                    speaking = true; silentFrames = 0
                    for (i in 0 until read) utterance.add(frame[i])
                } else if (speaking) {
                    for (i in 0 until read) utterance.add(frame[i])
                    silentFrames++
                    val seconds = utterance.size.toDouble() / rate
                    if (silentFrames >= 12 || seconds > 12) { // 1.2s silence or too long
                        val audio = utterance; utterance = mutableListOf(); speaking = false; silentFrames = 0
                        if (seconds >= 0.4) handleUtterance(context, audio, rate)
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try { recorder.stop() } catch (_: Exception) {}
            try { recorder.release() } catch (_: Exception) {}
            running = false
        }
    }

    private fun handleUtterance(context: Context, samples: List<Short>, rate: Int) {
        val file = File(context.cacheDir, "always-voice.wav")
        writeWav(file, samples, rate)
        val text = runCatching { VoiceStt.transcribe(context, file) }.getOrNull() ?: return
        val lower = text.lowercase()
        if (wakeWords.none { lower.contains(it) }) return // not addressed to us: discard
        main.post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("voice command", text))
            val action = VoiceStt.openAppFromCommand(context, text)
            Toast.makeText(context, "ကြားတာ: $text\n$action (Copy လုပ်ထားတယ်)", Toast.LENGTH_LONG).show()
        }
    }

    private fun writeWav(file: File, samples: List<Short>, rate: Int) {
        val dataSize = samples.size * 2
        FileOutputStream(file).use { out ->
            fun str(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
            fun int32(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun int16(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            str("RIFF"); int32(36 + dataSize); str("WAVEfmt "); int32(16); int16(1); int16(1)
            int32(rate); int32(rate * 2); int16(2); int16(16); str("data"); int32(dataSize)
            val buf = ByteArray(8192); var n = 0
            for (s in samples) {
                buf[n++] = s.toByte(); buf[n++] = (s.toInt() shr 8).toByte()
                if (n == buf.size) { out.write(buf); n = 0 }
            }
            if (n > 0) out.write(buf, 0, n)
        }
    }
}
