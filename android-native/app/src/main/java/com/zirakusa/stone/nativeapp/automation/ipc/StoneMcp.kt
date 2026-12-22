package com.zirakusa.stone.nativeapp.automation.ipc

import android.content.Context
import com.zirakusa.stone.nativeapp.BuildConfig
import com.zirakusa.stone.nativeapp.automation.actions.ActionException
import com.zirakusa.stone.nativeapp.automation.actions.ActionRisk
import com.zirakusa.stone.nativeapp.automation.actions.StoneAutomation
import com.zirakusa.stone.nativeapp.automation.auth.AccessMode
import com.zirakusa.stone.nativeapp.automation.auth.AuthContext
import com.zirakusa.stone.nativeapp.automation.activity.ActivityLog
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Stone's tools for Arka (Gateway Hub): JSON-RPC answered inside the app, over Android IPC only. No
 * server, port, relay or token. Arka is the only caller and decides what may run; here every call still goes through
 * [StoneAutomation] (parameter checks, and CRITICAL actions such as deleting a playlist still ask on the phone).
 */
object StoneMcp {
    /** The one caller: Arka, with read and write access. */
    val ARKA = AuthContext("arka", "Arka", AccessMode.WRITE, emptySet())
    private val VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")

    /** One JSON-RPC request (or a batch); null for notifications only. */
    fun answer(body: String, caller: AuthContext = ARKA): String? = try {
        val text = body.trim()
        if (text.startsWith("[")) {
            val batch = JSONArray(text)
            JSONArray((0 until batch.length()).mapNotNull { handle(batch.getJSONObject(it), caller) }).takeIf { it.length() > 0 }?.toString()
        } else handle(JSONObject(text), caller)?.toString()
    } catch (_: JSONException) { error(null, -32700, "Invalid JSON").toString() }

    private fun handle(message: JSONObject, caller: AuthContext): JSONObject? {
        val id = message.opt("id")
        if (id == null || id == JSONObject.NULL) return null // a notification: nothing to answer
        val params = message.optJSONObject("params") ?: JSONObject()
        return try {
            val result = when (val method = message.optString("method")) {
                "initialize" -> JSONObject()
                    .put("protocolVersion", params.optString("protocolVersion").takeIf { it in VERSIONS } ?: VERSIONS.first())
                    .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                    .put("serverInfo", JSONObject().put("name", "stone").put("title", "Stone").put("version", BuildConfig.VERSION_NAME))
                    .put("instructions", "Controls the Stone music/video player on this phone. Call stone_help to find a tool by " +
                        "intention. Search the library first (library_search) to get song ids; player_state shows what is playing. " +
                        "Edit tools accept dryRun=true to preview changes; every edit is backed up and metadata_undo reverts it. " +
                        "Errors carry a code (structuredContent.error.code). Only critical actions (like deleting a playlist) " +
                        "ask the user on the phone (up to 60 s).")
                "ping" -> JSONObject()
                "tools/list" -> JSONObject().put("tools", JSONArray(StoneAutomation.available(caller.access, caller.blocked).map { action ->
                    JSONObject().put("name", action.toolName).put("description", action.description).put("inputSchema", action.inputSchema())
                        .put("annotations", JSONObject().put("readOnlyHint", action.risk == ActionRisk.READ)
                            .put("destructiveHint", action.risk == ActionRisk.CRITICAL))
                }))
                "tools/call" -> call(params, caller)
                // Optional lists some clients ask for at start-up; Stone has none of these.
                "resources/list" -> JSONObject().put("resources", JSONArray())
                "resources/templates/list" -> JSONObject().put("resourceTemplates", JSONArray())
                "prompts/list" -> JSONObject().put("prompts", JSONArray())
                else -> return error(id, -32601, "Method not found: $method. Supported: initialize, ping, tools/list, tools/call.")
            }
            JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)
        } catch (failure: IllegalArgumentException) {
            error(id, -32602, failure.message ?: "Invalid params")
        } catch (failure: Exception) {
            error(id, -32603, failure.message ?: "Internal error")
        }
    }

    private fun call(params: JSONObject, caller: AuthContext): JSONObject {
        val name = params.optString("name")
        val arguments = params.optJSONObject("arguments") ?: JSONObject()
        return try {
            val result = runBlocking { StoneAutomation.execute(name, arguments, caller.access, caller.tokenName, caller.tokenId, caller.blocked) }
            JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", result.toString())))
                .put("isError", false).apply { if (result is JSONObject) put("structuredContent", result) }
        } catch (failure: ActionException) {
            if (StoneAutomation.find(name) == null) throw IllegalArgumentException(
                "Unknown tool '$name'. Call tools/list or the stone_help tool to see the valid names.")
            // Tool errors go in the result, with a stable code, so the model can read them and correct itself.
            val text = "[${failure.code}] ${failure.message}" + (failure.hint?.let { " Hint: $it" } ?: "")
            JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
                .put("structuredContent", JSONObject().put("ok", false).put("error", failure.json()))
                .put("isError", true)
        }
    }

    private fun error(id: Any?, code: Int, message: String) = JSONObject().put("jsonrpc", "2.0")
        .put("id", id ?: JSONObject.NULL).put("error", JSONObject().put("code", code).put("message", message))
}

/** Arka's door, `content://<applicationId>.hublink` (signature permission; [HubIpc] checks it is Arka and the switch is on). */
class HubLinkProvider : HubIpcProvider() {
    /** Providers start with Stone's process, before the screen or the player: tag saves cut off are finished here. */
    override fun onCreate(): Boolean {
        val started = super.onCreate()
        context?.let { runCatching { com.zirakusa.stone.nativeapp.feature.player.tags.TagSafety.atProcessStart(it) } }
        return started
    }

    override fun run(context: Context, request: String): String? {
        ActivityLog.attachOnce(StoneSettingsStore(context.applicationContext))
        return StoneMcp.answer(request)
    }
}
