package dev.familiar.app

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread

/**
 * Floating mic button shown by the accessibility service over other apps, so
 * Micka can speak a Burmese command from inside any app without opening
 * Micka Phone or Muse. Tap = record, tap again = stop + transcribe via
 * Whisper middleman; result is copied to clipboard and, for "open <app>"
 * commands, executed locally. Long-press hides it until the service restarts.
 */
class VoiceOverlay(private val service: AccessibilityService) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var button: TextView? = null
    private var recorder: MediaRecorder? = null
    private var audioFile: File? = null
    private var recording = false
    private var busy = false

    fun show() {
        if (button != null) return
        val density = service.resources.displayMetrics.density
        val size = (56 * density).toInt()
        val view = TextView(service).apply {
            text = "🎤"; textSize = 24f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0xCC6C4BD8.toInt())
            }
            contentDescription = "အသံနဲ့ ခိုင်းရန်"
        }
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END; x = (12 * density).toInt(); y = (160 * density).toInt() }

        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY; startX = params.x; startY = params.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downX - event.rawX).toInt(); val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 24) moved = true
                    params.x = startX + dx; params.y = startY + dy
                    try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) onTap(view); true }
                else -> false
            }
        }
        view.setOnLongClickListener { hide(); toast("Mic ဖျောက်ထားတယ် — Accessibility ပိတ်ပြီး ပြန်ဖွင့်ရင် ပြန်ပေါ်မယ်"); true }
        try { wm.addView(view, params); button = view } catch (_: Exception) {}
    }

    fun hide() {
        button?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        button = null
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null; recording = false
    }

    private fun toast(msg: String) = main.post { Toast.makeText(service, msg, Toast.LENGTH_LONG).show() }

    private fun onTap(view: TextView) {
        if (busy) return
        if (recording) stopAndTranscribe(view) else startRecording(view)
    }

    private fun startRecording(view: TextView) {
        if (VoiceStt.apiKey(service).isBlank()) {
            toast("အရင် Micka Phone > အသံနဲ့ ခိုင်းရန် မှာ Groq API key ထည့်ပါ"); return
        }
        val file = File(service.cacheDir, "voice-overlay.m4a")
        val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(service) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(16000); rec.setAudioEncodingBitRate(64000)
            rec.setOutputFile(file.absolutePath); rec.prepare(); rec.start()
            recorder = rec; audioFile = file; recording = true
            view.text = "⏹"; toast("နားထောင်နေတယ်… ပြောပြီးရင် mic ပြန်နှိပ်ပါ")
        } catch (e: Exception) {
            toast("Record မရဘူး: ${e.message}"); try { rec.release() } catch (_: Exception) {}
        }
    }

    private fun stopAndTranscribe(view: TextView) {
        recording = false; view.text = "…"; busy = true
        try { recorder?.stop() } catch (_: Exception) {}
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        val file = audioFile
        if (file == null || !file.exists() || file.length() < 1000) {
            busy = false; view.text = "🎤"; toast("အသံ မရလိုက်ဘူး"); return
        }
        thread {
            val result = runCatching { VoiceStt.transcribe(service, file) }
            main.post {
                busy = false; view.text = "🎤"
                result.onSuccess { text ->
                    val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("voice command", text))
                    val action = VoiceStt.openAppFromCommand(service, text)
                    toast("ကြားတာ: $text\n$action (Copy လုပ်ထားတယ်)")
                }.onFailure { toast("STT မရဘူး: ${it.message}") }
            }
        }
    }
}
