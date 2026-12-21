package com.mickplus.phone

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.accessibility.AccessibilityNodeInfo
import com.mickplus.core.ToolOutcome
import com.mickplus.core.ToolSpec
import com.mickplus.core.coordProp
import com.mickplus.core.prop
import org.json.JSONArray
import org.json.JSONObject

/** The phone tools Muse can call through the relay. */
object ToolEngine {

    private fun svc(): ControlService =
        ControlService.instance ?: throw IllegalStateException(
            "Accessibility is not enabled for Mick Plus. Ask Micka to open Mick Plus and enable it.")

    private fun JSONObject.point(name: String): Pair<Int, Int>? {
        val a = optJSONArray(name) ?: return null
        if (a.length() < 2) return null
        return a.optInt(0) to a.optInt(1)
    }

    /** Screenshot pixels -> real screen pixels. */
    private fun toScreen(s: ControlService, x: Int, y: Int): Pair<Int, Int> {
        val (dw, dh) = s.displaySize()
        if (s.shotWidth <= 0 || s.shotHeight <= 0) return x to y
        return (x * dw / s.shotWidth) to (y * dh / s.shotHeight)
    }

    private fun screenText(s: ControlService): String {
        val els = s.readElements()
        val (dw, dh) = s.displaySize()
        val sb = StringBuilder()
        sb.append("Screen ${dw}x$dh")
        if (s.shotWidth > 0) sb.append(", screenshot ${s.shotWidth}x${s.shotHeight}")
        sb.append(". Elements:\n")
        if (els.isEmpty()) sb.append("(no readable elements)\n")
        for (e in els) {
            val r = e.bounds
            // report bounds in screenshot coordinates when we have them
            val (x0, y0) = if (s.shotWidth > 0) (r.left * s.shotWidth / dw) to (r.top * s.shotHeight / dh) else r.left to r.top
            val (x1, y1) = if (s.shotWidth > 0) (r.right * s.shotWidth / dw) to (r.bottom * s.shotHeight / dh) else r.right to r.bottom
            sb.append("[${e.index}] ${e.role} \"${e.label}\" ($x0,$y0)-($x1,$y1)\n")
        }
        return sb.toString()
    }

    private fun observe(image: Boolean): ToolOutcome {
        val s = svc()
        var img: String? = null
        if (image) s.screenshotJpeg()?.let { img = Base64.encodeToString(it, Base64.NO_WRAP) }
        return ToolOutcome(screenText(s), img)
    }

    private fun acted(args: JSONObject, action: () -> String): ToolOutcome {
        val note = action()
        if (!args.optBoolean("observe", true)) return ToolOutcome(note)
        Thread.sleep(args.optInt("settle_ms", 120).coerceIn(0, 3000).toLong())
        val after = observe(args.optBoolean("screenshot", false))
        return ToolOutcome(note + "\n\n" + after.text, after.imageBase64)
    }

    fun tools(ctx: Context): List<ToolSpec> = listOf(
        ToolSpec("screenshot", "Read the screen: numbered elements plus a picture. Call first.",
            JSONObject().put("image", prop("boolean", "Include picture. Default true.")),
            readOnly = true) { args -> observe(args.optBoolean("image", true)) },

        ToolSpec("zoom", "Crop-zoom a region [x0,y0,x1,y1] in screenshot pixels (returns full screenshot for now).",
            JSONObject().put("region", JSONObject().put("type", "array")
                .put("items", JSONObject().put("type", "integer")).put("minItems", 4).put("maxItems", 4)),
            required = listOf("region"), readOnly = true) { observe(true) },

        ToolSpec("tap", "Tap element by number, or coordinate [x,y] in screenshot pixels.",
            JSONObject().put("element", prop("integer", "Element number"))
                .put("coordinate", coordProp("[x,y] screenshot pixels"))
                .put("long", prop("boolean", "Press and hold"))
                .put("count", prop("integer", "1 or 2"))
                .put("screenshot", prop("boolean", "Return picture after"))) { args ->
            acted(args) {
                val s = svc()
                val (x, y) = when {
                    args.has("element") -> {
                        val e = s.elements.getOrNull(args.optInt("element"))
                            ?: throw IllegalArgumentException("No element ${args.optInt("element")}; take a screenshot first")
                        e.bounds.centerX() to e.bounds.centerY()
                    }
                    args.point("coordinate") != null -> {
                        val p = args.point("coordinate")!!; toScreen(s, p.first, p.second)
                    }
                    else -> throw IllegalArgumentException("Give element or coordinate")
                }
                val dur = if (args.optBoolean("long")) 600L else 40L
                val n = args.optInt("count", 1).coerceIn(1, 2)
                val node = if (args.has("element")) s.elements.getOrNull(args.optInt("element"))?.node else null
                val act = if (args.optBoolean("long")) AccessibilityNodeInfo.ACTION_LONG_CLICK
                          else AccessibilityNodeInfo.ACTION_CLICK
                var viaNode = false
                if (node != null && (node.isClickable || node.isLongClickable)) {
                    viaNode = node.performAction(act)
                    if (viaNode && n > 1) { Thread.sleep(50); node.performAction(act) }
                }
                if (!viaNode) repeat(n) { i -> s.gesture(x, y, x, y, dur); if (i < n - 1) Thread.sleep(50) }
                "Tapped ($x,$y)"
            }
        },

        ToolSpec("swipe", "Drag from start_coordinate to coordinate (screenshot pixels).",
            JSONObject().put("start_coordinate", coordProp("start [x,y]"))
                .put("coordinate", coordProp("end [x,y]"))
                .put("duration_ms", prop("integer", "Drag duration"))
                .put("screenshot", prop("boolean", "Return picture after")),
            required = listOf("start_coordinate", "coordinate")) { args ->
            acted(args) {
                val s = svc()
                val a = args.point("start_coordinate")!!; val b = args.point("coordinate")!!
                val (x1, y1) = toScreen(s, a.first, a.second); val (x2, y2) = toScreen(s, b.first, b.second)
                s.gesture(x1, y1, x2, y2, args.optInt("duration_ms", 300).toLong())
                "Swiped"
            }
        },

        ToolSpec("scroll", "Scroll. Direction is where you want to look: down reveals content further down.",
            JSONObject().put("scroll_direction", JSONObject().put("type", "string")
                    .put("enum", JSONArray(listOf("up", "down", "left", "right"))))
                .put("scroll_amount", prop("integer", "1-10, default 5"))
                .put("element", prop("integer", "Scroll inside element"))
                .put("coordinate", coordProp("Scroll around [x,y]"))
                .put("screenshot", prop("boolean", "Return picture after")),
            required = listOf("scroll_direction")) { args ->
            acted(args) {
                val s = svc()
                val (dw, dh) = s.displaySize()
                var cx = dw / 2; var cy = dh / 2
                args.point("coordinate")?.let { val p = toScreen(s, it.first, it.second); cx = p.first; cy = p.second }
                if (args.has("element")) s.elements.getOrNull(args.optInt("element"))?.let {
                    cx = it.bounds.centerX(); cy = it.bounds.centerY()
                }
                val dir0 = args.optString("scroll_direction")
                val snode = if (args.has("element")) s.elements.getOrNull(args.optInt("element"))?.node
                            else s.elements.firstOrNull { it.role == "scrollable" }?.node
                if (snode != null && snode.isScrollable && !args.has("coordinate")) {
                    val act = when (dir0) {
                        "down", "right" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        "up", "left" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        else -> -1
                    }
                    if (act != -1 && snode.performAction(act)) return@acted "Scrolled $dir0"
                }
                val amt = args.optInt("scroll_amount", 5).coerceIn(1, 10)
                val distY = dh * amt / 14; val distX = dw * amt / 14
                when (args.optString("scroll_direction")) {
                    "down" -> s.gesture(cx, cy + distY / 2, cx, cy - distY / 2, 220)
                    "up" -> s.gesture(cx, cy - distY / 2, cx, cy + distY / 2, 220)
                    "right" -> s.gesture(cx + distX / 2, cy, cx - distX / 2, cy, 220)
                    "left" -> s.gesture(cx - distX / 2, cy, cx + distX / 2, cy, 220)
                    else -> throw IllegalArgumentException("scroll_direction must be up/down/left/right")
                }
                "Scrolled ${args.optString("scroll_direction")}"
            }
        },

        ToolSpec("type", "Type text into focused field or given element.",
            JSONObject().put("text", prop("string", "Text to enter"))
                .put("element", prop("integer", "Field element number"))
                .put("replace", prop("boolean", "Clear field first"))
                .put("submit", prop("boolean", "Press enter after"))
                .put("screenshot", prop("boolean", "Return picture after")),
            required = listOf("text")) { args ->
            acted(args) {
                val s = svc()
                if (args.has("element")) {
                    val e = s.elements.getOrNull(args.optInt("element"))
                        ?: throw IllegalArgumentException("No such element")
                    val focused = e.node?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) == true ||
                                  e.node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    if (!focused) {
                        s.gesture(e.bounds.centerX(), e.bounds.centerY(), e.bounds.centerX(), e.bounds.centerY(), 50)
                        Thread.sleep(120)
                    }
                }
                val text = args.optString("text")
                val node = s.focusedEditable()
                var done = false
                if (node != null) {
                    val current = node.text?.toString() ?: ""
                    val value = if (args.optBoolean("replace")) text else current + text
                    val bundle = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                    }
                    done = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
                }
                if (!done) {
                    val cm = ctx.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("mickplus", text))
                    node?.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                }
                if (args.optBoolean("submit")) {
                    Thread.sleep(60)
                    if (Build.VERSION.SDK_INT >= 30) node?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                }
                "Typed"
            }
        },

        ToolSpec("key", "Press: back, home, recents, notifications, quick_settings, wake, lock, volume_up, volume_down.",
            JSONObject().put("text", prop("string", "Key name"))
                .put("repeat", prop("integer", "Times"))
                .put("screenshot", prop("boolean", "Return picture after")),
            required = listOf("text")) { args ->
            acted(args) {
                val s = svc()
                val name = args.optString("text").lowercase().trim()
                val reps = args.optInt("repeat", 1).coerceIn(1, 20); repeat(reps) { i ->
                    when (name) {
                        "back" -> s.global(AccessibilityService.GLOBAL_ACTION_BACK)
                        "home" -> s.global(AccessibilityService.GLOBAL_ACTION_HOME)
                        "recents" -> s.global(AccessibilityService.GLOBAL_ACTION_RECENTS)
                        "notifications" -> s.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                        "quick_settings" -> s.global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                        "lock" -> if (Build.VERSION.SDK_INT >= 28) s.global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                        "wake" -> wake(ctx)
                        "volume_up" -> volume(ctx, true)
                        "volume_down" -> volume(ctx, false)
                        else -> throw IllegalArgumentException("Unknown key: $name")
                    }
                    if (i < reps - 1) Thread.sleep(50)
                }
                "Key $name"
            }
        },

        ToolSpec("wait", "Wait milliseconds, then return screen reading.",
            JSONObject().put("ms", prop("integer", "Milliseconds, max 30000"))
                .put("screenshot", prop("boolean", "Return picture after"))) { args ->
            Thread.sleep(args.optInt("ms", 1000).coerceIn(0, 30000).toLong())
            if (!args.optBoolean("observe", true)) ToolOutcome("Waited")
            else observe(args.optBoolean("screenshot", false))
        },

        ToolSpec("open_app", "Open an app by name or package.",
            JSONObject().put("name", prop("string", "App name or package"))
                .put("screenshot", prop("boolean", "Return picture after")),
            required = listOf("name")) { args ->
            acted(args) { openApp(ctx, args.optString("name")) }
        },

        ToolSpec("list_apps", "List installed launchable apps.",
            JSONObject(), readOnly = true) { ToolOutcome(listApps(ctx)) },

        ToolSpec("open_url", "Open a URL in the browser.",
            JSONObject().put("url", prop("string", "URL"))
                .put("screenshot", prop("boolean", "Return picture after")),
            required = listOf("url")) { args ->
            acted(args) {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(args.optString("url")))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Opened URL"
            }
        },

        ToolSpec("notifications", "List active notifications.",
            JSONObject(), readOnly = true) { ToolOutcome(NotifListener.describe()) },

        ToolSpec("clipboard", "Get clipboard text, or set it with text.",
            JSONObject().put("text", prop("string", "Text to set (omit to read)"))) { args ->
            val cm = ctx.getSystemService(ClipboardManager::class.java)
            if (args.has("text")) {
                cm.setPrimaryClip(ClipData.newPlainText("mickplus", args.optString("text")))
                ToolOutcome("Clipboard set")
            } else {
                ToolOutcome(cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: "(empty)")
            }
        },

        ToolSpec("batch", "Run several actions in ONE request: actions=[{tool,args}...] e.g. tap then type then key. No screen read between actions; one observe at end unless observe=false.",
            JSONObject().put("actions", JSONObject().put("type", "array"))
                .put("observe", prop("boolean", "Observe at end. Default true."))
                .put("screenshot", prop("boolean", "Return picture at end")),
            required = listOf("actions")) { args ->
            val all = tools(ctx).associateBy { it.name }
            val notes = mutableListOf<String>()
            val arr = args.optJSONArray("actions") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val name = a.optString("tool")
                if (name == "batch") throw IllegalArgumentException("No nested batch")
                val spec = all[name] ?: throw IllegalArgumentException("Unknown tool: $name")
                val sub = a.optJSONObject("args") ?: JSONObject()
                sub.put("observe", false)
                notes += spec.run(sub).text.lineSequence().firstOrNull() ?: name
            }
            if (!args.optBoolean("observe", true)) ToolOutcome(notes.joinToString("\n"))
            else {
                Thread.sleep(120)
                val after = observe(args.optBoolean("screenshot", false))
                ToolOutcome(notes.joinToString("\n") + "\n\n" + after.text, after.imageBase64)
            }
        },

        ToolSpec("device_info", "Phone model, Android, battery, screen, Mick Plus status, last voice command.",
            JSONObject(), readOnly = true) { ToolOutcome(deviceInfo(ctx)) },
    )

    fun openApp(ctx: Context, name: String): String {
        val pm = ctx.packageManager
        pm.getLaunchIntentForPackage(name)?.let {
            ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "Opened $name"
        }
        val apps = launchable(ctx)
        val match = apps.firstOrNull { it.first.equals(name, true) }
            ?: apps.firstOrNull { it.first.contains(name, true) }
            ?: throw IllegalArgumentException("App not found: $name. Use list_apps.")
        val intent = pm.getLaunchIntentForPackage(match.second)
            ?: throw IllegalArgumentException("Cannot launch ${match.first}")
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opened ${match.first} (${match.second})"
    }

    private fun launchable(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }.sortedBy { it.first.lowercase() }
    }

    private fun listApps(ctx: Context): String =
        launchable(ctx).joinToString("\n") { "${it.first} — ${it.second}" }

    private fun wake(ctx: Context) {
        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        @Suppress("DEPRECATION")
        val lock = pm.newWakeLock(
            android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "mickplus:wake")
        lock.acquire(3000)
    }

    private fun volume(ctx: Context, up: Boolean) {
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,
            if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0)
    }

    private fun deviceInfo(ctx: Context): String {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val m = ctx.resources.displayMetrics
        val keyguard = ctx.getSystemService(android.app.KeyguardManager::class.java)
        return """
            Phone: ${Build.MANUFACTURER} ${Build.MODEL}
            Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            Screen: ${m.widthPixels}x${m.heightPixels}
            Battery: $battery%
            Locked: ${keyguard.isKeyguardLocked}
            Mick Plus: v${BuildConfig.VERSION_NAME}, accessibility=${ControlService.instance != null}, relay=${Prefs.RELAY_BASE}, online=${Prefs.online}
            Last voice command: ${Prefs.lastVoiceCommand(ctx).ifEmpty { "(none)" }}
        """.trimIndent()
    }
}
