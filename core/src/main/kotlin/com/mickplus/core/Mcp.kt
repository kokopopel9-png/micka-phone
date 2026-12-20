package com.mickplus.core

import org.json.JSONArray
import org.json.JSONObject

/** Result of one phone tool: text plus an optional base64 image. */
data class ToolOutcome(val text: String, val imageBase64: String? = null, val isError: Boolean = false)

class ToolSpec(
    val name: String,
    val description: String,
    val properties: JSONObject,
    val required: List<String> = emptyList(),
    val readOnly: Boolean = false,
    val run: (JSONObject) -> ToolOutcome,
) {
    fun schema(): JSONObject = JSONObject()
        .put("type", "object")
        .put("properties", properties)
        .put("additionalProperties", false)
        .also { if (required.isNotEmpty()) it.put("required", JSONArray(required)) }
}

fun prop(type: String, desc: String): JSONObject = JSONObject().put("type", type).put("description", desc)
fun coordProp(desc: String): JSONObject = JSONObject().put("type", "array")
    .put("items", JSONObject().put("type", "integer")).put("minItems", 2).put("maxItems", 2)
    .put("description", desc)

/** Minimal MCP (JSON-RPC) server for the phone. Transport-free: strings in, strings out. */
class McpEngine(private val version: String, tools: List<ToolSpec>) {
    private val byName = tools.associateBy { it.name }
    private val lock = Any()

    fun handle(body: String): String? {
        val msg = try { JSONObject(body) } catch (e: Exception) {
            return error(null, -32700, "Parse error")
        }
        val id = if (msg.has("id") && !msg.isNull("id")) msg.get("id") else null
        val method = msg.optString("method", "")
        if (method.isEmpty() || id == null) return null // notification / response
        val params = msg.optJSONObject("params") ?: JSONObject()
        return try {
            when (method) {
                "initialize" -> result(id, JSONObject()
                    .put("protocolVersion", params.optString("protocolVersion", "2025-03-26"))
                    .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                    .put("serverInfo", JSONObject().put("name", "mick-plus").put("version", version))
                    .put("instructions", "This is Micka's real Android phone (Mick Plus). Start with screenshot; act on elements by number from the latest reading. Coordinates are screenshot pixels."))
                "ping" -> result(id, JSONObject())
                "tools/list" -> result(id, JSONObject().put("tools", JSONArray().also { arr ->
                    for (t in byName.values) arr.put(JSONObject()
                        .put("name", t.name).put("description", t.description).put("inputSchema", t.schema())
                        .put("annotations", JSONObject().put("readOnlyHint", t.readOnly)))
                }))
                "tools/call" -> result(id, call(params))
                "resources/list" -> result(id, JSONObject().put("resources", JSONArray()))
                "prompts/list" -> result(id, JSONObject().put("prompts", JSONArray()))
                else -> error(id, -32601, "Method not found: $method")
            }
        } catch (e: IllegalArgumentException) {
            error(id, -32602, e.message ?: "Invalid params")
        } catch (e: Exception) {
            error(id, -32603, e.message ?: e.javaClass.simpleName)
        }
    }

    private fun call(params: JSONObject): JSONObject {
        val name = params.optString("name").ifEmpty { throw IllegalArgumentException("tools/call needs a name") }
        val tool = byName[name] ?: throw IllegalArgumentException("Unknown tool: $name")
        val args = params.optJSONObject("arguments") ?: JSONObject()
        val outcome = try {
            synchronized(lock) { tool.run(args) }
        } catch (e: Throwable) {
            ToolOutcome(e.message ?: e.javaClass.simpleName, isError = true)
        }
        val content = JSONArray()
        if (outcome.text.isNotEmpty() || outcome.imageBase64 == null)
            content.put(JSONObject().put("type", "text").put("text", outcome.text))
        if (outcome.imageBase64 != null)
            content.put(JSONObject().put("type", "image").put("data", outcome.imageBase64).put("mimeType", "image/jpeg"))
        return JSONObject().put("content", content).put("isError", outcome.isError)
    }

    private fun result(id: Any, r: JSONObject): String =
        JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", r).toString()

    private fun error(id: Any?, code: Int, message: String): String =
        JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL)
            .put("error", JSONObject().put("code", code).put("message", message)).toString()
}
