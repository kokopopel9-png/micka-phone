package com.mickplus.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class Element(val index: Int, val label: String, val role: String, val bounds: Rect)

/**
 * Accessibility service: screen reading, gestures, screenshot, and the floating
 * Mick Plus bubble that stays over every app so Micka can command by voice anytime.
 */
class ControlService : AccessibilityService() {

    companion object {
        @Volatile var instance: ControlService? = null
        fun isEnabled(ctx: android.content.Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return flat.split(':').any { it.startsWith(ctx.packageName + "/") }
        }
    }

    @Volatile var elements: List<Element> = emptyList()
    @Volatile var shotWidth = 0
    @Volatile var shotHeight = 0
    private var bubble: View? = null
    private var panel: View? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        instance = this
        RelayService.start(this)
        main.post { showBubble() }
        if (Prefs.voiceEnabled(this)) VoiceEngine.start(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        hideBubble()
        super.onDestroy()
    }

    // ---- floating bubble -------------------------------------------------

    private fun wm() = getSystemService(WindowManager::class.java)

    private fun overlayParams(w: Int, h: Int, x: Int, y: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }

    fun showBubble() {
        if (bubble != null) return
        val btn = Button(this).apply {
            text = "🎤"
            textSize = 22f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(235, 16, 60, 44))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.rgb(46, 204, 143))
            }
            setTextColor(Color.WHITE)
            elevation = 12f
        }
        val size = (56 * resources.displayMetrics.density).toInt()
        val params = overlayParams(size, size, 24, 300)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        btn.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt(); val dy = (e.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 12) moved = true
                    params.x = startX + dx; params.y = startY + dy
                    try { wm().updateViewLayout(v, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) togglePanel(); true }
                else -> false
            }
        }
        try { wm().addView(btn, params); bubble = btn } catch (_: Exception) {}
    }

    private fun hideBubble() {
        bubble?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        bubble = null; panel = null
    }

    private fun togglePanel() {
        if (panel != null) {
            try { wm().removeView(panel) } catch (_: Exception) {}
            panel = null; return
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24 * resources.displayMetrics.density
                setColor(Color.argb(245, 24, 33, 29))
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.rgb(42, 58, 50))
            }
            setPadding(48, 40, 48, 40)
        }
        layout.addView(TextView(this).apply {
            text = "Mick Plus"
            setTextColor(Color.WHITE); textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        layout.addView(TextView(this).apply {
            text = if (Prefs.online) "🟢 Muse ချိတ်ထားတယ် — \"Muse\" လို့ ခေါ်ပြီး ပြောပါ"
                   else "🟡 ချိတ်နေတယ်…"
            setTextColor(Color.rgb(176, 196, 186)); textSize = 14f
            setPadding(0, 8, 0, 16)
        })
        fun panelBtn(label: String, action: () -> Unit) = Button(this).apply {
            text = label; textSize = 15f; setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14 * resources.displayMetrics.density
                setColor(Color.rgb(16, 60, 44))
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.rgb(46, 204, 143))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = 16 }
            setOnClickListener { togglePanel(); action() }
        }
        layout.addView(panelBtn("🎤 အသံနဲ့ ခိုင်းရန်") { VoiceEngine.listenOnce(this@ControlService) })
        layout.addView(panelBtn("🏠 Home သွားရန်") {
            performGlobalAction(GLOBAL_ACTION_HOME)
        })
        layout.addView(panelBtn("📘 Facebook ဖွင့်ရန်") {
            try { ToolEngine.openApp(this@ControlService, "facebook") } catch (_: Exception) {}
        })
        layout.addView(panelBtn("▶️ YouTube ဖွင့်ရန်") {
            try { ToolEngine.openApp(this@ControlService, "youtube") } catch (_: Exception) {}
        })
        layout.addView(panelBtn("💬 Messages ဖွင့်ရန်") {
            try { ToolEngine.openApp(this@ControlService, "messages") } catch (_: Exception) {}
        })
        layout.addView(panelBtn("⚙️ Mick Plus ဖွင့်ရန်") {
            startActivity(Intent(this@ControlService, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        val w = (280 * resources.displayMetrics.density).toInt()
        try { wm().addView(layout, overlayParams(w, WindowManager.LayoutParams.WRAP_CONTENT, 24, 380)); panel = layout }
        catch (_: Exception) {}
    }

    // ---- screen reading ----------------------------------------------------

    fun readElements(): List<Element> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<Element>()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40 || out.size >= 250) return
            val rect = Rect(); node.getBoundsInScreen(rect)
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
            val interesting = label.isNotEmpty() || node.isClickable || node.isEditable || node.isScrollable
            if (interesting && rect.width() > 0 && rect.height() > 0 && node.isVisibleToUser) {
                val role = when {
                    node.isEditable -> "input"
                    node.isClickable -> "button"
                    node.isScrollable -> "scrollable"
                    else -> "text"
                }
                out.add(Element(out.size, label.take(120), role, Rect(rect)))
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        elements = out
        return out
    }

    fun displaySize(): Pair<Int, Int> {
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    /** Screenshot scaled to at most 600px wide, JPEG. Null when capture is blocked. */
    fun screenshotJpeg(): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val latch = CountDownLatch(1)
        var bytes: ByteArray? = null
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, Executors.newSingleThreadExecutor(),
            object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val buffer: HardwareBuffer = result.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                        if (bmp != null) {
                            val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                            val scale = 600f / soft.width
                            val scaled = if (scale < 1f)
                                Bitmap.createScaledBitmap(soft, 600, (soft.height * scale).toInt(), true) else soft
                            shotWidth = scaled.width; shotHeight = scaled.height
                            val baos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                            bytes = baos.toByteArray()
                        }
                        buffer.close()
                    } catch (_: Exception) {}
                    latch.countDown()
                }
                override fun onFailure(errorCode: Int) { latch.countDown() }
            })
        latch.await(8, TimeUnit.SECONDS)
        return bytes
    }

    // ---- actions -----------------------------------------------------------

    fun gesture(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 120): Boolean {
        val path = Path().apply { moveTo(x1.toFloat(), y1.toFloat()); lineTo(x2.toFloat(), y2.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(40, 10000))
        val latch = CountDownLatch(1)
        var ok = false
        val dispatched = dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) { ok = true; latch.countDown() }
                override fun onCancelled(g: GestureDescription?) { latch.countDown() }
            }, null)
        if (!dispatched) return false
        latch.await(durationMs + 3000, TimeUnit.MILLISECONDS)
        return ok
    }

    fun global(action: Int): Boolean = performGlobalAction(action)

    fun focusedEditable(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        fun walk(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 40) return null
            if (node.isEditable && (node.isFocused || node.isAccessibilityFocused)) return node
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)?.let { return it }
            return null
        }
        return walk(root, 0) ?: findFirstEditable(root, 0)
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > 40) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) findFirstEditable(node.getChild(i), depth + 1)?.let { return it }
        return null
    }
}
