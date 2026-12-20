package dev.familiar.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Voice command: record Burmese speech, transcribe with a Whisper-compatible
// middleman STT (Groq by default, OpenAI optional) using the owner's own API
// key, then show the text for confirmation. The relay only carries
// agent -> phone traffic, so a confirmed command is copied/shared to Muse,
// or a simple "open <app>" command runs locally.

private const val PREFS = "voice"
private const val KEY_API = "stt_api_key"
private const val KEY_PROVIDER = "stt_provider" // "groq" or "openai"

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

@Composable
fun VoiceScreen(app: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs(context).getString(KEY_PROVIDER, "groq") ?: "groq") }
    var apiKey by remember { mutableStateOf(prefs(context).getString(KEY_API, "") ?: "") }
    var recording by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("မြန်မာလို ပြောပြီး ခိုင်းပါ") }
    var transcript by remember { mutableStateOf("") }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var audioFile by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose { try { recorder?.release() } catch (_: Exception) {} }
    }

    fun startRecording() {
        val file = File(context.cacheDir, "voice-command.m4a")
        val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        rec.setAudioSource(MediaRecorder.AudioSource.MIC)
        rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        rec.setAudioSamplingRate(16000)
        rec.setAudioEncodingBitRate(64000)
        rec.setOutputFile(file.absolutePath)
        try {
            rec.prepare(); rec.start()
            recorder = rec; audioFile = file; recording = true
            status = "နားထောင်နေတယ်… ပြောပြီးရင် ရပ်ပါ"
        } catch (e: Exception) {
            status = "Record မရဘူး: ${e.message}"
            try { rec.release() } catch (_: Exception) {}
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else status = "Microphone permission လိုပါတယ်"
    }

    fun stopAndTranscribe() {
        val rec = recorder ?: return
        recording = false
        try { rec.stop() } catch (_: Exception) {}
        try { rec.release() } catch (_: Exception) {}
        recorder = null
        val file = audioFile
        if (file == null || !file.exists() || file.length() < 1000) {
            status = "အသံ မရလိုက်ဘူး၊ ပြန်ပြောကြည့်ပါ"; return
        }
        if (apiKey.isBlank()) { status = "အရင် STT API key ထည့်ပါ (Groq free ရတယ်)"; return }
        busy = true; status = "Whisper နဲ့ စာပြောင်းနေတယ်…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { transcribe(file, provider, apiKey.trim()) }
            }
            busy = false
            result.onSuccess { text ->
                transcript = text
                status = "မှန်လား စစ်ပြီး အတည်ပြုပါ"
            }.onFailure { e -> status = "STT မရဘူး: ${e.message}" }
        }
    }

    ScreenFrame(top = { TopRow(onBack = onBack) }) {
        Text("အသံနဲ့ ခိုင်းရန်", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.s))
        Text(status, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.l))

        PrimaryButton(
            text = when { busy -> "ခဏစောင့်ပါ…"; recording -> "⏹ ရပ်ပြီး စာပြောင်းမယ်"; else -> "🎤 ပြောမယ်" },
            onClick = {
                if (busy) return@PrimaryButton
                if (recording) stopAndTranscribe()
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            modifier = Modifier.fillMaxWidth().height(64.dp),
        )

        if (transcript.isNotBlank()) {
            Spacer(Modifier.height(Space.l))
            OutlinedTextField(
                value = transcript, onValueChange = { transcript = it },
                label = { Text("ကြားလိုက်တဲ့စာ (ပြင်လို့ရတယ်)") },
                modifier = Modifier.fillMaxWidth(), minLines = 2,
            )
            Spacer(Modifier.height(Space.m))
            PrimaryButton(text = "📋 Copy လုပ်ပြီး Muse ကို ပို့ရန်", onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("voice command", transcript))
                app.say("Copy လုပ်ပြီးပြီ — Muse chat မှာ paste လုပ်ပါ")
            }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.s))
            SecondaryButton(text = "Share လုပ်ရန်", onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, transcript)
                }
                context.startActivity(Intent.createChooser(intent, "Command ပို့ရန်"))
            }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.s))
            SecondaryButton(text = "▶ App ဖွင့်တဲ့ command ဆို တန်းလုပ်ရန်", onClick = {
                status = openAppFromCommand(context, transcript)
            }, modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(Space.section))
        Text("STT setting (တစ်ဆင့်ခံ)", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.s))
        Text(
            "Groq Whisper က free tier ရှိပြီး မြန်မာစာ ရတယ်။ console.groq.com မှာ key အခမဲ့ ယူပါ။ " +
                "Key က ဒီဖုန်းထဲမှာပဲ သိမ်းထားတယ်။",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.m))
        SecondaryButton(
            text = if (provider == "groq") "Provider: Groq Whisper (free)" else "Provider: OpenAI Whisper",
            onClick = {
                provider = if (provider == "groq") "openai" else "groq"
                prefs(context).edit().putString(KEY_PROVIDER, provider).apply()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.s))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it; prefs(context).edit().putString(KEY_API, it.trim()).apply() },
            label = { Text("STT API key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.xl))
    }
}

/** Whisper-compatible transcription; language=my forces Burmese. */
private fun transcribe(file: File, provider: String, apiKey: String): String {
    val (endpoint, model) = if (provider == "openai")
        "https://api.openai.com/v1/audio/transcriptions" to "whisper-1"
    else
        "https://api.groq.com/openai/v1/audio/transcriptions" to "whisper-large-v3"
    val boundary = "----micka" + UUID.randomUUID().toString().replace("-", "")
    val conn = URL(endpoint).openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.connectTimeout = 30_000; conn.readTimeout = 60_000
    conn.setRequestProperty("Authorization", "Bearer $apiKey")
    conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
    conn.outputStream.use { out ->
        fun field(name: String, value: String) {
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
        }
        field("model", model)
        field("language", "my")
        field("prompt", "မြန်မာဘာသာဖြင့် ပြောသော ဖုန်းအမိန့်များ။ Facebook, YouTube, TikTok, Telegram ဖွင့်ပေး။")
        field("response_format", "json")
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.m4a\"\r\nContent-Type: audio/mp4\r\n\r\n".toByteArray())
        file.inputStream().use { it.copyTo(out) }
        out.write("\r\n--$boundary--\r\n".toByteArray())
    }
    val code = conn.responseCode
    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
    if (code !in 200..299) throw RuntimeException("HTTP $code ${body.take(200)}")
    val text = JSONObject(body).optString("text").trim()
    if (text.isEmpty()) throw RuntimeException("စာ မရလိုက်ဘူး")
    return text
}

/** Local quick action: "Facebook ဖွင့်ပေး" style commands open the named app. */
private fun openAppFromCommand(context: Context, command: String): String {
    val pm = context.packageManager
    val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
    val lower = command.lowercase()
    val match = apps.firstOrNull { app ->
        val label = pm.getApplicationLabel(app).toString()
        label.length > 2 && lower.contains(label.lowercase())
    } ?: return "App နာမည် မတွေ့ဘူး — Copy လုပ်ပြီး Muse ကို ပို့ပါ"
    val intent = pm.getLaunchIntentForPackage(match.packageName)
        ?: return "အဲဒီ app ဖွင့်လို့မရဘူး"
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    return "${pm.getApplicationLabel(match)} ဖွင့်ပြီးပြီ"
}
