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
    fun whisperEndpoint(ctx: Context): String =
        prefs(ctx).getString("whisper_endpoint", "https://api.openai.com/v1/audio/transcriptions")
            ?: "https://api.openai.com/v1/audio/transcriptions"
    fun setWhisperEndpoint(ctx: Context, v: String) =
        prefs(ctx).edit().putString("whisper_endpoint", v.trim()).apply()
    fun voiceEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("voice_enabled", false)
    fun setVoiceEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("voice_enabled", v).apply()
    fun lastVoiceCommand(ctx: Context): String = prefs(ctx).getString("last_voice", "") ?: ""
    fun setLastVoiceCommand(ctx: Context, v: String) = prefs(ctx).edit().putString("last_voice", v).apply()
}
