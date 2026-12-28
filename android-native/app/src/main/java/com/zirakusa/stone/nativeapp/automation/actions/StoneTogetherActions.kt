package com.zirakusa.stone.nativeapp.automation.actions

import com.zirakusa.stone.nativeapp.playback.StonePlaybackService
import com.zirakusa.stone.nativeapp.playback.together.Together
import com.zirakusa.stone.nativeapp.playback.together.TogetherPhase
import org.json.JSONArray
import org.json.JSONObject

/**
 * «Escuchar juntos» para agentes. Dejar entrar a alguien no es una herramienta a propósito: quien está delante compara el
 * código de las dos pantallas.
 */
internal object StoneTogetherActions {
    private fun ok(message: String) = JSONObject().put("ok", true).put("message", message)
    private fun active() = Together.screen.value.also {
        if (!it.active) throw ActionException("Nobody is listening together now.", "NOT_TOGETHER", "Use together_start first.")
    }

    fun all(): List<StoneAction> = listOf(
        StoneAction("together.status", "«Escuchar juntos»: whether this phone is listening in sync with nearby phones, who is in, " +
            "what plays, what comes next and who added it.", ActionRisk.READ) {
            val s = Together.screen.value
            JSONObject().put("phase", s.phase.name.lowercase()).put("host", s.group.host).put("playing", s.group.playing)
                .put("phones", JSONArray(s.group.phones.map { it.name })).put("everyoneAdds", s.group.open)
                .put("song", s.group.now?.title ?: JSONObject.NULL).put("waitingToEnter", JSONArray(s.requests.map { it.name }))
                .put("next", JSONArray(s.group.next.map { JSONObject().put("title", it.title).put("artist", it.artist)
                    .put("by", s.group.phone(it.by) ?: JSONObject.NULL) }))
                .put("adjustMs", s.adjustMs).put("side", listOf("both", "left", "right")[s.side]).put("pausedHere", s.paused)
        },
        StoneAction("together.start", "«Escuchar juntos» / jam: opens it on the phone so nearby phones with Stone hear the same song at the " +
            "same time, with no internet. host = this phone's music for everyone; join = look for a phone that is hosting. The person may " +
            "have to accept Android's permission, and always compares the code before someone enters.", ActionRisk.REVERSIBLE, listOf(
                ActionParam("mode", "string", "host or join.", true, options = listOf("host", "join")))) { args ->
            StoneAutomation.requireHost()
            val phase = when (args.getString("mode")) {
                "host" -> TogetherPhase.HOST
                "join" -> TogetherPhase.SEARCHING
                else -> throw ActionException("mode must be host or join", "INVALID_PARAM")
            }
            if (Together.screen.value.active) throw ActionException("Already listening together.", "BUSY", "Use together_leave first.")
            Together.sheet = true; Together.wanted = phase
            ok("Opened on the phone. together_status tells when someone is in.")
        },
        StoneAction("together.leave", "Leave «Escuchar juntos». If this phone is the host, it ends for everyone. Borrowed copies are deleted.",
            ActionRisk.REVERSIBLE) { Together.leave(); ok("Left") },
        StoneAction("together.everyone_adds", "As the host, let guests add songs from their own phones to the shared queue, or not.",
            ActionRisk.REVERSIBLE, listOf(ActionParam("enabled", "boolean", "true: everyone can add songs.", true))) { args ->
            if (!active().group.host) throw ActionException("Only the host decides this.", "NOT_HOST")
            val on = args.getBoolean("enabled")
            Together.allow(on); ok(if (on) "Everyone can add songs" else "Only the host adds songs")
        },
        StoneAction("together.sound", "Fine-tune this phone in «Escuchar juntos»: adjustMs corrects a Bluetooth speaker that sounds late, and side " +
            "makes this phone the left or right speaker. Remembered. Omitted values stay.", ActionRisk.REVERSIBLE, listOf(
                ActionParam("adjustMs", "integer", "-${Together.ADJUST_MAX} to ${Together.ADJUST_MAX}."),
                ActionParam("side", "string", "both, left or right.", options = listOf("both", "left", "right")))) { args ->
            val context = StonePlaybackService.instance?.applicationContext ?: throw ActionException("Open Stone on the phone.", "STONE_CLOSED")
            val side = if (args.has("side")) listOf("both", "left", "right").indexOf(args.getString("side")) else null
            val ms = if (args.has("adjustMs")) args.getInt("adjustMs") else null
            if (side == -1) throw ActionException("side must be both, left or right", "INVALID_PARAM")
            if (ms != null && ms !in -Together.ADJUST_MAX..Together.ADJUST_MAX) throw ActionException("adjustMs must be between -${Together.ADJUST_MAX} and ${Together.ADJUST_MAX}", "INVALID_PARAM")
            side?.let { Together.side(context, it) }; ms?.let { Together.adjust(context, it) }
            ok("Done").put("adjustMs", Together.screen.value.adjustMs)
        },
    )
}
