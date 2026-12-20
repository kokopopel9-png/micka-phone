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
            append(if (text.isBlank())
                "Screen text မရသေးဘူး — Settings မှာ \"Use text from screen\" ဖွင့်ထားပါ။"
            else "📄 Screen ပေါ်က စာ:\n" + text.take(600))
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

        fun body(text: String, size: Float = 15f, color: Int = textSoft) = TextView(ctx).apply {
            this.text = text; textSize = size; setTextColor(color)
            setLineSpacing(dp(4).toFloat(), 1f); setPadding(0, dp(2), 0, dp(8))
        }
        fun primaryBtn(text: String, action: () -> Unit) = Button(ctx).apply {
            this.text = text; textSize = 16f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = rounded(accentDark, 14, accent)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
            setOnClickListener { action() }
        }
        fun ghostBtn(text: String, action: () -> Unit) = Button(ctx).apply {
            this.text = text; textSize = 15f; setTextColor(textSoft)
            background = rounded(Color.TRANSPARENT, 14, cardStroke)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
            setOnClickListener { action() }
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
            background = rounded(bg, 24, cardStroke)
        }
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(AvatarView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(102))
        })
        val titles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), 0, 0)
        }
        titles.addView(TextView(ctx).apply {
            text = "Muse"; textSize = 28f; setTextColor(textMain)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        titles.addView(body("Mick Plus • Default Assistant", 14f, accent))
        titles.addView(body(if (Prefs.online) "🟢 Online — ခိုင်းလို့ရပြီ" else "🟡 ချိတ်နေတယ်…", 14f))
        header.addView(titles)
        root.addView(header)

        statusView = body("မြန်မာလို ပြောပါ — Send နှိပ်စရာမလိုဘူး၊ ပြောသမျှ အလိုအလျောက် ပို့ပေးမယ် 🎤")
        root.addView(statusView)
        transcriptView = body("", 16f, textMain)
        root.addView(transcriptView)

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun quick(label: String, app: String) = ghostBtn(label) {
            try { ToolEngine.openApp(ctx, app) } catch (_: Exception) {}
            hide()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { topMargin = dp(8); marginEnd = dp(6) }
        }
        row.addView(quick("Facebook", "facebook"))
        row.addView(quick("YouTube", "youtube"))
        row.addView(quick("TikTok", "tiktok"))
        root.addView(row)

        screenView = body("Screen အချက်အလက် စောင့်နေတယ်…", 13f)
        val screenCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardBg, 18, cardStroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
        }
        screenCard.addView(screenView)
        root.addView(screenCard)

        root.addView(ghostBtn("Mick Plus ဖွင့်ရန်") {
            ctx.startActivity(Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            hide()
        })
        root.addView(TextView(ctx).apply {
            text = "Home ကြာကြာနှိပ် / assist gesture နဲ့ အမြဲခေါ်လို့ရတယ်"
            textSize = 12f; setTextColor(Color.rgb(110, 130, 120))
            gravity = Gravity.CENTER; setPadding(0, dp(16), 0, 0)
        })

        return ScrollView(ctx).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(root)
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
