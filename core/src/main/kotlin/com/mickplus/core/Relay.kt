package com.mickplus.core

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Phone side of the relay protocol:
 *   GET  {base}/phone/poll?hold=20   (Bearer key) -> 200 {id, body} | 204 idle
 *   POST {base}/phone/reply          (Bearer key) {id, body}
 * The agent side posts MCP JSON-RPC to {base}/mcp/<key> and waits for the reply.
 */
class RelayClient(val base: String, private val key: String) {

    data class Request(val id: String, val body: String)

    /** Returns a queued request, or null when idle. [idleMs] is the relay's suggested pause. */
    fun poll(holdSeconds: Int = 20): Pair<Request?, Long> {
        val conn = open("$base/phone/poll?hold=$holdSeconds", "GET")
        conn.readTimeout = (holdSeconds + 15) * 1000
        return when (conn.responseCode) {
            200 -> {
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                Request(json.getString("id"), json.getString("body")) to 0L
            }
            204 -> null to (conn.getHeaderField("X-Familiar-Idle-Ms")?.toLongOrNull() ?: 8000L)
            else -> throw RuntimeException("poll HTTP ${conn.responseCode}")
        }
    }

    fun reply(id: String, body: String?) {
        val conn = open("$base/phone/reply", "POST")
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        val payload = JSONObject().put("id", id).put("body", body ?: JSONObject.NULL).toString()
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
        val code = conn.responseCode
        if (code !in 200..299) throw RuntimeException("reply HTTP $code")
    }

    private fun open(url: String, method: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = false
        return conn
    }
}
