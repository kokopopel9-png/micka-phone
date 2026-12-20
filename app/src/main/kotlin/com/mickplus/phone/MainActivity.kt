package com.mickplus.phone

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var accessibilityView: TextView
    private lateinit var linkView: TextView
    private lateinit var lastVoiceView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RelayService.start(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 56, 48, 56)
            setBackgroundColor(Color.rgb(16, 20, 18))
        }
        fun title(text: String, size: Float = 26f) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(Color.WHITE)
            setPadding(0, 28, 0, 12)
        }
        fun body(text: String) = TextView(this).apply {
            this.text = text; textSize = 15f; setTextColor(Color.rgb(200, 215, 205))
            setPadding(0, 6, 0, 6)
        }
        fun card(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(28, 36, 32))
            setPadding(36, 28, 36, 28)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = 24 }
        }
        fun btn(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text; textSize = 16f
            setOnClickListener { action() }
        }

        root.addView(title("Mick Plus v${BuildConfig.VERSION_NAME}"))
        statusView = body("")
        root.addView(statusView)

        // Accessibility setup card — always at the top.
        val accCard = card()
        accCard.addView(title("၁။ Accessibility ဖွင့်ပါ", 20f))
        accessibilityView = body("")
        accCard.addView(accessibilityView)
        accCard.addView(body("အဆင့် ၁ — အောက်က ခလုတ်နှိပ်ပါ\nအဆင့် ၂ — Installed apps / Downloaded apps ထဲက Mick Plus ကိုရွေးပါ\nအဆင့် ၃ — Use Mick Plus ကို ဖွင့်ပြီး Allow လုပ်ပါ\nဖွင့်ပြီးရင် 🎤 bubble က app တိုင်းပေါ်မှာ အမြဲပေါ်နေမယ်။"))
        accCard.addView(btn("Accessibility Settings ဖွင့်ရန်") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(accCard)

        // Relay link card.
        val linkCard = card()
        linkCard.addView(title("၂။ Muse ချိတ်ရန် link", 20f))
        linkView = body("")
        linkCard.addView(linkView)
        linkCard.addView(body("Relay: ${Prefs.RELAY_BASE} (ကိုယ့် relay)\nဒီ link ကို Muse ကိုပေးပါ။ Key ကို တခြားသူကို မပေးပါနဲ့။"))
        linkCard.addView(btn("Link copy လုပ်ရန်") {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("mickplus-link", Prefs.agentLink(this)))
            Toast.makeText(this, "Copy ပြီးပြီ", Toast.LENGTH_SHORT).show()
        })
        linkCard.addView(btn("Key အသစ်လုပ်ရန်") {
            Prefs.regenerateKey(this); refresh()
            Toast.makeText(this, "Key အသစ်ဖြစ်ပြီ — link အသစ် Muse ကိုပေးပါ", Toast.LENGTH_LONG).show()
        })
        root.addView(linkCard)

        // Voice card.
        val voiceCard = card()
        voiceCard.addView(title("၃။ အသံနဲ့ ခိုင်းရန်", 20f))
        voiceCard.addView(body("\"Muse\" လို့ ခေါ်ပြီး မြန်မာလို ဆက်ပြောပါ။ Whisper က စာပြောင်းပေးမယ်။"))
        val voiceSwitch = Switch(this).apply {
            text = "အမြဲနားထောင်ရန် (always listening)"
            setTextColor(Color.WHITE); textSize = 16f
            isChecked = Prefs.voiceEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                Prefs.setVoiceEnabled(this@MainActivity, on)
                if (on) VoiceEngine.start(this@MainActivity) else VoiceEngine.stop()
            }
        }
        voiceCard.addView(voiceSwitch)
        val keyField = EditText(this).apply {
            hint = "Whisper API key (ကိုယ့် key ထည့်ပါ)"
            setText(Prefs.whisperKey(this@MainActivity))
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        voiceCard.addView(keyField)
        val endpointField = EditText(this).apply {
            hint = "Whisper endpoint"
            setText(Prefs.whisperEndpoint(this@MainActivity))
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        voiceCard.addView(endpointField)
        voiceCard.addView(btn("Voice settings သိမ်းရန်") {
            Prefs.setWhisperKey(this, keyField.text.toString())
            Prefs.setWhisperEndpoint(this, endpointField.text.toString())
            Toast.makeText(this, "သိမ်းပြီးပြီ", Toast.LENGTH_SHORT).show()
        })
        voiceCard.addView(btn("🎤 အခုပြောပြီး စမ်းရန်") { VoiceEngine.listenOnce(this) })
        lastVoiceView = body("")
        voiceCard.addView(lastVoiceView)
        root.addView(voiceCard)

        val notifCard = card()
        notifCard.addView(title("၄။ Notification ဖတ်ရန် (optional)", 20f))
        notifCard.addView(btn("Notification access ဖွင့်ရန်") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(notifCard)

        setContentView(ScrollView(this).apply { addView(root) })
        refresh()
    }

    override fun onResume() {
        super.onResume()
        RelayService.start(this)
        if (::statusView.isInitialized) refresh()
    }

    private fun refresh() {
        val accOn = ControlService.isEnabled(this)
        accessibilityView.text = if (accOn) "✅ Accessibility ဖွင့်ပြီးသား — 🎤 bubble ပေါ်နေရမယ်"
            else "❌ Accessibility မဖွင့်ရသေးဘူး — အောက်က အဆင့်တွေ လုပ်ပေးပါ"
        statusView.text = if (Prefs.online) "🟢 Online — Muse ချိတ်လို့ရပြီ"
            else "🟡 ချိတ်နေတယ်… ${Prefs.lastError}"
        linkView.text = Prefs.agentLink(this)
        lastVoiceView.text = "နောက်ဆုံးကြားတဲ့ အမိန့်: ${Prefs.lastVoiceCommand(this).ifEmpty { "(မရှိသေး)" }}"
    }
}
