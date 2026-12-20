package com.mickplus.phone

import android.Manifest
import android.app.role.RoleManager
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Mick Plus home — clean, professional Burmese UI. */
class MainActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var accessibilityView: TextView
    private lateinit var linkView: TextView
    private lateinit var lastVoiceView: TextView
    private lateinit var groqStatusView: TextView
    private lateinit var assistantView: TextView

    // Palette — deep green night theme, one accent.
    private val bg = Color.rgb(13, 18, 16)
    private val cardBg = Color.rgb(24, 33, 29)
    private val cardStroke = Color.rgb(42, 58, 50)
    private val accent = Color.rgb(46, 204, 143)
    private val accentDark = Color.rgb(16, 60, 44)
    private val textMain = Color.rgb(240, 247, 243)
    private val textSoft = Color.rgb(176, 196, 186)
    private val warn = Color.rgb(255, 193, 87)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RelayService.start(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)

        fun title(text: String, size: Float = 20f) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(textMain)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        }
        fun body(text: String) = TextView(this).apply {
            this.text = text; textSize = 15f; setTextColor(textSoft)
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(2), 0, dp(8))
        }
        fun card(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardBg, 20, cardStroke)
            setPadding(dp(20), dp(18), dp(20), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(16) }
        }
        fun primaryBtn(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text; textSize = 16f; setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = rounded(accentDark, 14, accent)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
            setOnClickListener { action() }
        }
        fun ghostBtn(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text; textSize = 15f; setTextColor(textSoft)
            background = rounded(Color.TRANSPARENT, 14, cardStroke)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
            setOnClickListener { action() }
        }
        fun field(hintText: String, value: String, password: Boolean = false) = EditText(this).apply {
            hint = hintText; setText(value)
            textSize = 15f; setTextColor(textMain); setHintTextColor(Color.rgb(120, 140, 130))
            background = rounded(Color.rgb(17, 24, 21), 14, cardStroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
            setBackgroundColor(bg)
        }

        // Header — Muse personal assistant avatar + name
        val headerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        headerRow.addView(AvatarView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(102))
        })
        val headerTitles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), 0, 0)
        }
        headerTitles.addView(TextView(this).apply {
            text = "Mick Plus"; textSize = 32f; setTextColor(textMain)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        headerTitles.addView(TextView(this).apply {
            text = "Muse — ကိုယ်ပိုင် assistant"
            textSize = 15f; setTextColor(textSoft); setPadding(0, dp(2), 0, 0)
        })
        headerTitles.addView(TextView(this).apply {
            text = "ဖုန်းကို အသံနဲ့ ခိုင်းရန်  •  v${BuildConfig.VERSION_NAME}"
            textSize = 14f; setTextColor(accent); setPadding(0, dp(2), 0, dp(4))
        })
        headerRow.addView(headerTitles)
        root.addView(headerRow)
        root.addView(body("Muse avatar က app တိုင်းပေါ်မှာ အမြဲပေါ်နေမယ် — နှိပ်ရင် panel ပွင့်ပြီး အသံနဲ့ ခိုင်းလို့ရတယ်၊ drag ဆွဲပြီး ရွှေ့လို့လည်း ရတယ်။"))
        statusView = body("")
        root.addView(statusView)

        // 0. Default Digital Assistant (like Muse)
        val assistCard = card()
        assistCard.addView(title("၀။ Default Digital Assistant လုပ်ပါ"))
        assistantView = body("")
        assistCard.addView(assistantView)
        assistCard.addView(body("Muse လိုပဲ Mick Plus ကို ဖုန်းရဲ့ default assistant လုပ်ထားရင် Home ကြာကြာနှိပ် / assist gesture နဲ့ ဘယ်နေရာကမဆို ခေါ်လို့ရတယ်။ Screen text နဲ့ screenshot ကိုလည်း ဖတ်လို့ရမယ်။\n\nအဆင့် ၁ — အောက်က ခလုတ်နှိပ်ပါ\nအဆင့် ၂ — Mick Plus ကို ရွေးပါ\nအဆင့် ၃ — Use text from screen နဲ့ Use screenshot ဖွင့်ထားပါ"))
        assistCard.addView(primaryBtn("Default Assistant ရွေးရန်") {
            requestAssistantRole()
        })
        assistCard.addView(ghostBtn("Digital assistant settings ဖွင့်ရန်") {
            try { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
            catch (_: Exception) {
                try { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                catch (_: Exception) {}
            }
        })
        root.addView(assistCard)

        // 1. Accessibility
        val accCard = card()
        accCard.addView(title("၁။ Personal Accessibility ဖွင့်ပါ"))
        accessibilityView = body("")
        accCard.addView(accessibilityView)
        accCard.addView(body("အဆင့် ၁ — အောက်က ခလုတ်နှိပ်ပါ\nအဆင့် ၂ — Installed apps ထဲက Mick Plus ကိုရွေးပါ\nအဆင့် ၃ — Use Mick Plus ကို ဖွင့်ပြီး Allow လုပ်ပါ\n\nဖွင့်ပြီးရင် Muse avatar က app တိုင်းပေါ်မှာ အမြဲပေါ်နေမယ်။"))
        accCard.addView(primaryBtn("Accessibility Settings ဖွင့်ရန်") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(accCard)

        // 2. Voice / Groq
        val voiceCard = card()
        voiceCard.addView(title("၂။ အသံနဲ့ ခိုင်းရန် (Groq)"))
        voiceCard.addView(body("\"Muse\" လို့ ခေါ်ပြီး မြန်မာလို ဆက်ပြောပါ။\nGroq Whisper က အသံကို မြန်မာစာ ပြောင်းပေးမယ်။"))
        groqStatusView = body("")
        voiceCard.addView(groqStatusView)
        val keyField = field("Groq API key ထည့်ပါ (gsk_…)", Prefs.whisperKey(this), password = true)
        voiceCard.addView(keyField)
        voiceCard.addView(body("Key ကို console.groq.com မှာ free ယူလို့ရတယ်။ Key က ဒီဖုန်းထဲမှာပဲ သိမ်းတယ်။"))
        voiceCard.addView(primaryBtn("Groq key သိမ်းရန်") {
            Prefs.setWhisperKey(this, keyField.text.toString())
            Prefs.setWhisperEndpoint(this, Prefs.GROQ_ENDPOINT)
            Toast.makeText(this, "သိမ်းပြီးပြီ ✅", Toast.LENGTH_SHORT).show()
            refresh()
        })
        val voiceSwitch = Switch(this).apply {
            text = "အမြဲနားထောင်ရန်"
            textSize = 16f; setTextColor(textMain)
            setPadding(0, dp(14), 0, dp(4))
            isChecked = Prefs.voiceEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                Prefs.setVoiceEnabled(this@MainActivity, on)
                if (on) VoiceEngine.start(this@MainActivity) else VoiceEngine.stop()
            }
        }
        voiceCard.addView(voiceSwitch)
        voiceCard.addView(ghostBtn("🎤 အခုပြောပြီး စမ်းရန်") {
            Prefs.setWhisperKey(this, keyField.text.toString())
            VoiceEngine.listenOnce(this)
        })
        lastVoiceView = body("")
        voiceCard.addView(lastVoiceView)
        root.addView(voiceCard)

        // 3. Relay link
        val linkCard = card()
        linkCard.addView(title("၃။ Muse ချိတ်ရန်"))
        linkView = TextView(this).apply {
            textSize = 13f; setTextColor(accent)
            background = rounded(Color.rgb(17, 24, 21), 14, cardStroke)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        linkCard.addView(linkView)
        linkCard.addView(body("ကိုယ့် relay: ${Prefs.RELAY_BASE}\nLink ကို Muse ကိုပေးပါ။ Key ကို တခြားသူကို မပေးပါနဲ့။"))
        linkCard.addView(primaryBtn("Link copy လုပ်ရန်") {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("mickplus-link", Prefs.agentLink(this)))
            Toast.makeText(this, "Copy ပြီးပြီ", Toast.LENGTH_SHORT).show()
        })
        linkCard.addView(ghostBtn("Key အသစ်လုပ်ရန်") {
            Prefs.regenerateKey(this); refresh()
            Toast.makeText(this, "Key အသစ်ဖြစ်ပြီ — link အသစ် Muse ကိုပေးပါ", Toast.LENGTH_LONG).show()
        })
        root.addView(linkCard)

        // 4. Notifications
        val notifCard = card()
        notifCard.addView(title("၄။ Notification ဖတ်ရန်"))
        notifCard.addView(body("Optional — Muse က notification တွေ ဖတ်လို့ရအောင်။"))
        notifCard.addView(ghostBtn("Notification access ဖွင့်ရန်") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(notifCard)

        root.addView(TextView(this).apply {
            text = "Mick Plus • ကိုယ့်ဖုန်း၊ ကိုယ့် relay"
            textSize = 12f; setTextColor(Color.rgb(110, 130, 120))
            gravity = Gravity.CENTER; setPadding(0, dp(24), 0, 0)
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        })
        refresh()
    }

    private fun isDefaultAssistant(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT))
                return rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        }
        val current = Settings.Secure.getString(contentResolver, "voice_interaction_service") ?: ""
        return current.contains(packageName)
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                !rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), 42)
                    return
                } catch (_: Exception) {}
            }
        }
        try { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
        catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            catch (_: Exception) {}
        }
    }

    override fun onResume() {
        super.onResume()
        RelayService.start(this)
        if (::statusView.isInitialized) refresh()
    }

    private fun refresh() {
        if (::assistantView.isInitialized) {
            val isAssist = isDefaultAssistant()
            assistantView.text = if (isAssist)
                "✅ Mick Plus က Default Assistant ဖြစ်နေပြီ — Home ကြာကြာနှိပ်ပြီး ခေါ်ကြည့်ပါ"
                else "⚠️ Default Assistant မဖြစ်သေးဘူး — အောက်က အဆင့်တွေ လုပ်ပေးပါ"
            assistantView.setTextColor(if (isAssist) accent else warn)
        }
        val accOn = ControlService.isEnabled(this)
        accessibilityView.text = if (accOn) "✅ ဖွင့်ပြီးသား — Muse avatar ပေါ်နေရမယ်"
            else "⚠️ မဖွင့်ရသေးဘူး — အောက်က အဆင့်တွေ လုပ်ပေးပါ"
        accessibilityView.setTextColor(if (accOn) accent else warn)
        statusView.text = if (Prefs.online) "🟢 Online — Muse ချိတ်လို့ရပြီ"
            else "🟡 ချိတ်နေတယ်… ${Prefs.lastError}"
        groqStatusView.text = if (Prefs.whisperKey(this).isNotEmpty())
            "✅ Groq key ထည့်ပြီးသား — အသံနဲ့ ခိုင်းလို့ရပြီ"
            else "⚠️ Groq API key မထည့်ရသေးဘူး"
        groqStatusView.setTextColor(if (Prefs.whisperKey(this).isNotEmpty()) accent else warn)
        linkView.text = Prefs.agentLink(this)
        lastVoiceView.text = "နောက်ဆုံးကြားတဲ့ အမိန့်: ${Prefs.lastVoiceCommand(this).ifEmpty { "(မရှိသေး)" }}"
    }
}

