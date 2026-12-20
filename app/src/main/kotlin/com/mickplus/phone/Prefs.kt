package com.mickplus.phone

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

object Prefs {
    const val RELAY_BASE = BuildConfig.RELAY_BASE // https://familiar-relay-indol.vercel.app

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("mick_plus", Context.MODE_PRIVATE)

    /** The phone's own access key. Generated on first launch, never leaves the phone except to the relay. */
    fun key(ctx: Context): String {
        val p = prefs(ctx)
        p.getString("key", null)?.let { return it }
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        val key = (1..32).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        p.edit().putString("key", key).apply()
        return key
    }

    fun regenerateKey(ctx: Context) { prefs(ctx).edit().remove("key").apply(); key(ctx) }

    fun agentLink(ctx: Context): String = "$RELAY_BASE/mcp/${key(ctx)}"

    var online: Boolean = false
    var lastError: String = ""

    fun whisperKey(ctx: Context): String = prefs(ctx).getString("whisper_key", "") ?: ""
    fun setWhisperKey(ctx: Context, v: String) = prefs(ctx).edit().putString("whisper_key", v.trim()).apply()
    const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
    const val GROQ_MODEL = "whisper-large-v3-turbo"
    fun whisperEndpoint(ctx: Context): String {
        val saved = prefs(ctx).getString("whisper_endpoint", null)
        // Migrate old OpenAI default to Groq.
        if (saved.isNullOrBlank() || saved.contains("api.openai.com")) return GROQ_ENDPOINT
        return saved
    }
    fun setWhisperEndpoint(ctx: Context, v: String) =
        prefs(ctx).edit().putString("whisper_endpoint", v.trim()).apply()
    fun voiceEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("voice_enabled", false)
    fun setVoiceEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("voice_enabled", v).apply()
    fun lastVoiceCommand(ctx: Context): String = prefs(ctx).getString("last_voice", "") ?: ""
    fun setLastVoiceCommand(ctx: Context, v: String) = prefs(ctx).edit().putString("last_voice", v).apply()
    fun lastScreenText(ctx: Context): String = prefs(ctx).getString("last_screen", "") ?: ""
    fun setLastScreenText(ctx: Context, v: String) = prefs(ctx).edit().putString("last_screen", v).apply()
    fun setLastScreenshotInfo(ctx: Context, v: String) = prefs(ctx).edit().putString("last_shot", v).apply()
}

