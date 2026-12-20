package com.mickplus.phone

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Voice commands: always-listening wake word "Muse" (on-device recognizer),
 * then the Burmese command is recorded and transcribed by Whisper (middleman STT,
 * Micka's own API key from settings). The transcript is stored for Muse and
 * simple "open <app>" commands run immediately.
 */
object VoiceEngine {
    @Volatile private var listening = false
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    fun start(ctx: Context) {
        if (listening) return
        listening = true
        main.post { listenForWake(ctx.applicationContext) }
    }

    fun stop() {
        listening = false
        main.post { try { recognizer?.destroy() } catch (_: Exception) {}; recognizer = null }
    }

    private fun listenForWake(ctx: Context) {
        if (!listening || !Prefs.voiceEnabled(ctx)) { listening = false; return }
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return
        try { recognizer?.destroy() } catch (_: Exception) {}
        val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
                if (texts.any { isWake(it) }) {
                    toast(ctx, "Muse နားထောင်နေတယ်… ပြောပါ 🎤")
                    recordAndTranscribe(ctx)
                }
                restart(ctx)
            }
            override fun onPartialResults(partial: Bundle?) {
                val texts = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
                if (texts.any { isWake(it) }) {
                    try { sr.cancel() } catch (_: Exception) {}
                    toast(ctx, "Muse နားထောင်နေတယ်… ပြောပါ 🎤")
                    recordAndTranscribe(ctx)
                    restart(ctx)
                }
            }
            override fun onError(error: Int) { restart(ctx) }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try { sr.startListening(intent) } catch (_: Exception) { restart(ctx) }
    }

    private fun restart(ctx: Context) {
        if (!listening) return
        main.postDelayed({ listenForWake(ctx) }, 600)
    }

    private fun isWake(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("muse") || t.contains("mews") || t.contains("muze") ||
            t.contains("မြူး") || t.contains("မူ့")
    }

    /** Bubble tap / assistant panel: skip wake word, record one command now. */
    fun listenOnce(ctx: Context, onResult: ((String?, String?) -> Unit)? = null) {
        toast(ctx, "ပြောပါ 🎤")
        recordAndTranscribe(ctx.applicationContext, onResult)
    }

    /** RecognitionService entry: transcribe one utterance, no toast command UI. */
    fun transcribeOnce(ctx: Context, onResult: (String?, String?) -> Unit) {
        recordAndTranscribe(ctx.applicationContext, onResult, runCommand = false)
    }

    private fun recordAndTranscribe(ctx: Context, onResult: ((String?, String?) -> Unit)? = null, runCommand: Boolean = true) {
        AvatarView.listening = true
        thread(name = "mickplus-voice") {
            try {
                val wav = recordWav(maxSeconds = 10)
                if (wav == null) { toast(ctx, "အသံ မကြားရဘူး"); main.post { onResult?.invoke(null, "အသံ မကြားရဘူး") }; return@thread }
                val key = Prefs.whisperKey(ctx)
                if (key.isEmpty()) {
                    toast(ctx, "Groq API key ထည့်ပေးပါ (Mick Plus ထဲမှာ)")
                    main.post { onResult?.invoke(null, "Groq API key ထည့်ပေးပါ") }
                    return@thread
                }
                val text = whisper(ctx, wav, key).trim()
                if (text.isEmpty()) { toast(ctx, "နားမလည်လိုက်ဘူး"); main.post { onResult?.invoke(null, "နားမလည်လိုက်ဘူး") }; return@thread }
                Prefs.setLastVoiceCommand(ctx, text)
                toast(ctx, "ကြားတယ်: $text")
                main.post { onResult?.invoke(text, null) }
                if (runCommand) runSimpleCommand(ctx, text)
            } catch (e: Exception) {
                toast(ctx, "Voice error: ${e.message}")
                main.post { onResult?.invoke(null, "Voice error: ${e.message}") }
            } finally {
                AvatarView.listening = false; AvatarView.level = 0f
            }
        }
    }

    private fun runSimpleCommand(ctx: Context, text: String) {
        val t = text.lowercase()
        val apps = listOf("facebook", "youtube", "telegram", "messenger", "tiktok",
            "chrome", "camera", "gallery", "messages", "settings", "viber", "whatsapp")
        if (t.contains("ဖွင့်") || t.contains("open") || t.contains("သွား")) {
            for (app in apps) if (t.contains(app)) {
                try { ToolEngine.openApp(ctx, app) } catch (_: Exception) {}
                return
            }
        }
    }

    /** Record 16kHz mono PCM until ~1.2s silence or maxSeconds; return WAV bytes. */
    private fun recordWav(maxSeconds: Int): ByteArray? {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(sampleRate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return null
        val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
        if (recorder.state != AudioRecord.STATE_INITIALIZED) return null
        val pcm = ByteArrayOutputStream()
        val buf = ShortArray(1600)
        var silentChunks = 0
        var heardSpeech = false
        recorder.startRecording()
        val deadline = System.currentTimeMillis() + maxSeconds * 1000L
        try {
            while (System.currentTimeMillis() < deadline) {
                val n = recorder.read(buf, 0, buf.size)
                if (n <= 0) continue
                var peak = 0
                for (i in 0 until n) {
                    val v = kotlin.math.abs(buf[i].toInt())
                    if (v > peak) peak = v
                    pcm.write(buf[i].toInt() and 0xff)
                    pcm.write((buf[i].toInt() shr 8) and 0xff)
                }
                AvatarView.level = (peak / 16000f).coerceIn(0f, 1f)
                if (peak > 1200) { heardSpeech = true; silentChunks = 0 }
                else if (heardSpeech && ++silentChunks >= 12) break // ~1.2s silence
            }
        } finally {
            try { recorder.stop() } catch (_: Exception) {}
            recorder.release()
        }
        if (!heardSpeech || pcm.size() < 8000) return null
        return wavHeader(pcm.toByteArray(), sampleRate)
    }

    private fun wavHeader(pcm: ByteArray, sampleRate: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeIntLE(v: Int) { out.write(v and 0xff); out.write((v shr 8) and 0xff); out.write((v shr 16) and 0xff); out.write((v shr 24) and 0xff) }
        fun writeShortLE(v: Int) { out.write(v and 0xff); out.write((v shr 8) and 0xff) }
        out.write("RIFF".toByteArray()); writeIntLE(36 + pcm.size); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); writeIntLE(16); writeShortLE(1); writeShortLE(1)
        writeIntLE(sampleRate); writeIntLE(sampleRate * 2); writeShortLE(2); writeShortLE(16)
        out.write("data".toByteArray()); writeIntLE(pcm.size); out.write(pcm)
        return out.toByteArray()
    }

    private fun whisper(ctx: Context, wav: ByteArray, apiKey: String): String {
        val boundary = "mickplus" + System.currentTimeMillis()
        val conn = URL(Prefs.whisperEndpoint(ctx)).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        conn.connectTimeout = 20000; conn.readTimeout = 60000
        DataOutputStream(conn.outputStream).use { out ->
            fun field(name: String, value: String) {
                out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
            }
            field("model", Prefs.GROQ_MODEL)
            field("language", "my")
            field("prompt", "မြန်မာဘာသာဖြင့် ပြောသော ဖုန်းအမိန့်များ။ Muse, Facebook, YouTube, TikTok, Telegram ဖွင့်ပေး။")
            field("response_format", "json")
            out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"command.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
            out.write(wav)
            out.writeBytes("\r\n--$boundary--\r\n")
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw RuntimeException("Groq HTTP $code ${body.take(160)}")
        return JSONObject(body).optString("text")
    }

    private fun toast(ctx: Context, msg: String) {
        main.post { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
    }
}

