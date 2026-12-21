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

data class Element(val index: Int, val label: String, val role: String, val bounds: Rect,
                   val node: AccessibilityNodeInfo? = null)

/**
 * Accessibility service: screen reading, gestures, screenshot, and the floating
 * Mick Plus bubble that stays over every app so Micka can command by voice anytime.
 */
class ControlService : AccessibilityService() {

    companion object {
        @Volatile var instance: ControlService? = null
        val shotExecutor: java.util.concurrent.Executor = Executors.newSingleThreadExecutor()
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
    private var scrim: View? = null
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
        val d = resources.displayMetrics.density
        val avatar = AvatarView(this)
        val w = (56 * d).toInt(); val h = (56 * d).toInt()
        val params = overlayParams(w, h, 16, 320)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        avatar.setOnTouchListener { v, e ->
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
        try { wm().addView(avatar, params); bubble = avatar } catch (_: Exception) {}
        // keep online dot fresh
        main.postDelayed(object : Runnable {
            override fun run() { avatar.invalidate(); if (bubble != null) main.postDelayed(this, 5000) }
        }, 5000)
    }

    private fun hideBubble() {
        bubble?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        scrim?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        bubble = null; panel = null; scrim = null
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun panelBtn(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 15f
        setTextColor(if (primary) Color.WHITE else Color.rgb(220, 235, 227))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(if (primary) Color.rgb(16, 60, 44) else Color.rgb(32, 44, 38))
            setStroke(dp(1), if (primary) Color.rgb(46, 204, 143) else Color.rgb(52, 72, 62))
        }
        setPadding(dp(10), dp(10), dp(10), dp(10))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        setOnClickListener { action() }
    }

    private fun closePanel() {
        panel?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        scrim?.let { try { wm().removeView(it) } catch (_: Exception) {} }
        panel = null; scrim = null
    }

    private fun togglePanel() {
        if (panel != null) { closePanel(); return }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(248, 20, 28, 25))
                setStroke(dp(1), Color.rgb(52, 72, 62))
            }
            setPadding(dp(18), dp(16), dp(18), dp(16))
            elevation = 16f
        }
        // Header: avatar + name/status
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(AvatarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        })
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), 0, 0)
        }
        titles.addView(TextView(this).apply {
            text = "Muse"; textSize = 20f; setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        })
        titles.addView(TextView(this).apply {
            text = if (Prefs.online) "🟢 Online — အမြဲရှိနေတယ်" else "🟡 ချိတ်နေတယ်…"
            textSize = 13f; setTextColor(Color.rgb(176, 196, 186))
        })
        titles.addView(TextView(this).apply {
            text = "\"Muse\" လို့ ခေါ်ပြီး မြန်မာလို ပြောပါ"
            textSize = 13f; setTextColor(Color.rgb(46, 204, 143))
        })
        header.addView(titles)
        header.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        header.addView(TextView(this).apply {
            text = "✕"; textSize = 18f; setTextColor(Color.rgb(176, 196, 186))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(32, 44, 38))
                setStroke(dp(1), Color.rgb(52, 72, 62))
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setOnClickListener { closePanel() }
        })
        layout.addView(header)

        val last = Prefs.lastVoiceCommand(this)
        if (last.isNotEmpty()) layout.addView(TextView(this).apply {
            text = "နောက်ဆုံးအမိန့်: $last"; textSize = 13f
            setTextColor(Color.rgb(176, 196, 186)); setPadding(dp(4), dp(10), dp(4), dp(2))
        })

        fun row(vararg btns: Button) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            btns.forEach { r.addView(it) }
            layout.addView(r)
        }
        row(panelBtn("🎤 အသံနဲ့ ခိုင်းရန်", true) { closePanel(); VoiceEngine.listenOnce(this) })
        val w = dp(300)
        try {
            val outside = View(this).apply {
                setBackgroundColor(Color.argb(90, 0, 0, 0))
                setOnClickListener { closePanel() }
            }
            wm().addView(outside, overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, 0, 0))
            scrim = outside
            wm().addView(layout, overlayParams(w, WindowManager.LayoutParams.WRAP_CONTENT, 16, 440)); panel = layout
        } catch (_: Exception) { closePanel() }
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
                out.add(Element(out.size, label.take(120), role, Rect(rect), node))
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
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, shotExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val buffer: HardwareBuffer = result.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                        if (bmp != null) {
                            val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                            val scale = 480f / soft.width
                            val scaled = if (scale < 1f)
                                Bitmap.createScaledBitmap(soft, 480, (soft.height * scale).toInt(), true) else soft
                            shotWidth = scaled.width; shotHeight = scaled.height
                            val baos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 50, baos)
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
