package com.mickplus.phone

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Mick Plus as the phone's Default Digital Assistant (like Muse in
 * Settings → Digital assistant app). Invoked by the assist gesture /
 * home long-press; receives screen text + screenshot when the user
 * enabled "Use text from screen" / "Use screenshot".
 */
class MickAssistantService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        RelayService.start(this)
    }
}

class MickAssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        MickAssistantSession(this)
}

class MickAssistantSession(ctx: android.content.Context) : VoiceInteractionSession(ctx) {

    private var statusView: TextView? = null
    private var transcriptView: TextView? = null
    private var screenView: TextView? = null
    @Volatile private var panelActive = false
    private val transcriptLog = StringBuilder()
    private var screenshotNote = ""

    private val bg = Color.rgb(13, 18, 16)
    private val cardBg = Color.rgb(24, 33, 29)
    private val cardStroke = Color.rgb(42, 58, 50)
    private val accent = Color.rgb(46, 204, 143)
    private val accentDark = Color.rgb(16, 60, 44)
    private val textMain = Color.rgb(240, 247, 243)
    private val textSoft = Color.rgb(176, 196, 186)

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        val structure = state.assistStructure
        val content = state.assistContent
        val text = structure?.let { extractText(it) }.orEmpty()
        if (text.isNotBlank()) Prefs.setLastScreenText(context, text.take(4000))
        val uri = content?.webUri?.toString().orEmpty()
        screenView?.text = buildString {
            if (screenshotNote.isNotEmpty()) append(screenshotNote).append("\n")
            if (uri.isNotEmpty()) append("🔗 ").append(uri).append("\n")
            append(if (text.isBlank()) "" else "📄 Screen စာ ရပြီ")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onHandleAssist(data: Bundle?, structure: AssistStructure?, content: AssistContent?) {
        // Older path kept for compatibility; AssistState path above is primary.
        val text = structure?.let { extractText(it) }.orEmpty()
        if (text.isNotBlank()) Prefs.setLastScreenText(context, text.take(4000))
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot != null) {
            screenshotNote = "🖼️ Screenshot ရပြီ (${screenshot.width}×${screenshot.height})"
            Prefs.setLastScreenshotInfo(context, screenshotNote)
            screenView?.text = screenshotNote + "\n" + (screenView?.text ?: "")
        }
    }

    private fun extractText(structure: AssistStructure): String {
        val out = StringBuilder()
        fun walk(node: AssistStructure.ViewNode, depth: Int) {
            if (depth > 40 || out.length > 6000) return
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                out.append(it).append("\n")
            }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                out.append(it).append("\n")
            }
            for (i in 0 until node.childCount) walk(node.getChildAt(i), depth + 1)
        }
        for (i in 0 until structure.windowNodeCount) {
            structure.getWindowNodeAt(i)?.rootViewNode?.let { walk(it, 0) }
        }
        return out.toString().trim()
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        panelActive = true
        listenLoop()
    }

    override fun onHide() {
        panelActive = false
        super.onHide()
    }

    /** Continuous conversation: everything spoken is auto-sent, no Send button. */
    private fun listenLoop() {
        if (!panelActive) return
        statusView?.text = "နားထောင်နေတယ်… ပြောသမျှ အလိုအလျောက် ပို့ပေးမယ် 🎤"
        VoiceEngine.listenOnce(context) { text, err ->
            if (!panelActive) return@listenOnce
            when {
                text != null -> {
                    // Auto-send: transcript already stored for Muse + command executed
                    // inside VoiceEngine; here we just show it and keep listening.
                    if (transcriptLog.isNotEmpty()) transcriptLog.append("\n")
                    transcriptLog.append("🗣️ ").append(text).append("  ✓ ပို့ပြီး")
                    transcriptView?.text = transcriptLog.toString()
                    statusView?.text = "✓ ပို့ပြီး — ဆက်ပြောပါ 🎤"
                }
                err != null -> statusView?.text = err
                else -> statusView?.text = "နားမလည်လိုက်ဘူး — ထပ်ပြောပါ 🎤"
            }
            android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed({ listenLoop() }, 800)
        }
    }

    override fun onCreateContentView(): View {
        val ctx = context
        RelayService.start(ctx)
        // Compact bottom sheet like Muse / Google Assistant: background app stays visible.
        try {
            window?.apply {
                setGravity(Gravity.BOTTOM)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setDimAmount(0.25f)
            }
        } catch (_: Exception) {}

        fun body(text: String, size: Float = 14f, color: Int = textSoft) = TextView(ctx).apply {
            this.text = text; textSize = size; setTextColor(color)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        fun chip(label: String, action: () -> Unit) = Button(ctx).apply {
            text = label; textSize = 13f; setTextColor(textSoft)
            background = rounded(Color.TRANSPARENT, 20, cardStroke)
            setPadding(dp(10), dp(6), dp(10), dp(6)); minHeight = dp(36); minimumHeight = dp(36)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(6) }
            setOnClickListener { action() }
        }

        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
                setColor(bg); setStroke(dp(1), cardStroke)
            }
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        }
        // Drag handle
        sheet.addView(View(ctx).apply {
            background = rounded(cardStroke, 3)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(10)
            }
        })
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(AvatarView(ctx).apply { layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)) })
        val titles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(TextView(ctx).apply {
            text = "Muse"; textSize = 19f; setTextColor(textMain)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        titles.addView(body(if (Prefs.online) "🟢 Online — Mick Plus" else "🟡 ချိတ်နေတယ်…", 12f, accent))
        header.addView(titles)
        header.addView(TextView(ctx).apply {
            text = "✕"; textSize = 18f; setTextColor(textSoft); setPadding(dp(10), dp(6), dp(4), dp(6))
            setOnClickListener { hide() }
        })
        sheet.addView(header)

        statusView = body("နားထောင်နေတယ်… ပြောသမျှ အလိုအလျောက် ပို့ပေးမယ် 🎤", 14f).apply {
            setPadding(0, dp(8), 0, 0); maxLines = 2
        }
        sheet.addView(statusView)
        transcriptView = body("", 15f, textMain).apply {
            setPadding(0, dp(4), 0, 0); maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        sheet.addView(transcriptView)
        // Screen info kept tiny (one line), not a full card
        screenView = body("", 11f, Color.rgb(110, 130, 120)).apply { maxLines = 1; setPadding(0, dp(4), 0, 0) }
        sheet.addView(screenView)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        }
        fun quick(label: String, app: String) = chip(label) {
            try { ToolEngine.openApp(ctx, app) } catch (_: Exception) {}
            hide()
        }
        row.addView(quick("Facebook", "facebook"))
        row.addView(quick("YouTube", "youtube"))
        row.addView(quick("TikTok", "tiktok"))
        row.addView(chip("Mick Plus") {
            ctx.startActivity(Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            hide()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = 0 })
        sheet.addView(row)

        return android.widget.FrameLayout(ctx).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(sheet)
        }
    }
}

/** Speech recognition for the assistant role — Groq Whisper (Burmese). */
class MickRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        try { listener?.readyForSpeech(Bundle()) } catch (_: Exception) {}
        VoiceEngine.transcribeOnce(this) { text, err ->
            try {
                if (text != null) {
                    val b = Bundle().apply {
                        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
                            arrayListOf(text))
                        putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(0.9f))
                    }
                    listener?.results(b)
                } else {
                    listener?.error(SpeechRecognizer.ERROR_NO_MATCH)
                }
            } catch (_: Exception) {}
        }
    }

    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}
