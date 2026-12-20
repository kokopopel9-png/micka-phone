package dev.familiar.app

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONObject

/** Shared Whisper-compatible middleman STT (Groq default, OpenAI optional). */
object VoiceStt {
    fun apiKey(context: Context): String =
        context.getSharedPreferences("voice", Context.MODE_PRIVATE).getString("stt_api_key", "") ?: ""

    fun provider(context: Context): String =
        context.getSharedPreferences("voice", Context.MODE_PRIVATE).getString("stt_provider", "groq") ?: "groq"

    fun transcribe(context: Context, file: File): String {
        val key = apiKey(context).trim()
        require(key.isNotEmpty()) { "STT API key မထည့်ရသေးဘူး" }
        val (endpoint, model) = if (provider(context) == "openai")
            "https://api.openai.com/v1/audio/transcriptions" to "whisper-1"
        else
            "https://api.groq.com/openai/v1/audio/transcriptions" to "whisper-large-v3"
        val boundary = "----micka" + UUID.randomUUID().toString().replace("-", "")
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.connectTimeout = 30_000; conn.readTimeout = 60_000
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        conn.outputStream.use { out ->
            fun field(name: String, value: String) {
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
            }
            field("model", model); field("language", "my")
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

    /** "Facebook ဖွင့်ပေး" style local action; returns a status line. */
    fun openAppFromCommand(context: Context, command: String): String {
        val pm = context.packageManager
        val lower = command.lowercase()
        val match = pm.getInstalledApplications(0).firstOrNull { app ->
            val label = pm.getApplicationLabel(app).toString()
            label.length > 2 && lower.contains(label.lowercase())
        } ?: return "App နာမည် မတွေ့ဘူး"
        val intent = pm.getLaunchIntentForPackage(match.packageName) ?: return "အဲဒီ app ဖွင့်လို့မရဘူး"
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "${pm.getApplicationLabel(match)} ဖွင့်ပြီးပြီ"
    }
}
