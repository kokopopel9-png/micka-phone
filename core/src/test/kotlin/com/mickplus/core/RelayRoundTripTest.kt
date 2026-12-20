package com.mickplus.core

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelayRoundTripTest {
    @Test fun mcpEngineListsTools() {
        val engine = McpEngine("test", listOf(
            ToolSpec("device_info", "info", JSONObject(), readOnly = true) { ToolOutcome("ok") }
        ))
        val out = JSONObject(engine.handle(
            """{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}""")!!)
        assertEquals("device_info",
            out.getJSONObject("result").getJSONArray("tools").getJSONObject(0).getString("name"))
    }

    /** Live round trip through Micka's own relay, when FAMILIAR_RELAY_URL is set (CI). */
    @Test fun liveRelayRoundTrip() {
        val base = System.getenv("FAMILIAR_RELAY_URL")?.trimEnd('/') ?: return
        val key = "testkey" + UUID.randomUUID().toString().replace("-", "")
        val engine = McpEngine("test", listOf(
            ToolSpec("device_info", "info", JSONObject(), readOnly = true) { ToolOutcome("phone-alive") }
        ))
        val client = RelayClient(base, key)
        val phone = thread {
            repeat(10) {
                val (req, idle) = client.poll(20)
                if (req != null) { client.reply(req.id, engine.handle(req.body)); return@thread }
                Thread.sleep(idle.coerceIn(500, 9000))
            }
        }
        Thread.sleep(2500) // let the phone mark itself online
        val conn = URL("$base/mcp/$key").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.readTimeout = 60000
        OutputStreamWriter(conn.outputStream).use {
            it.write("""{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"device_info","arguments":{}}}""")
        }
        val body = conn.inputStream.bufferedReader().readText()
        phone.join(30000)
        assertTrue(body.contains("phone-alive"), "relay round trip failed: $body")
    }
}
