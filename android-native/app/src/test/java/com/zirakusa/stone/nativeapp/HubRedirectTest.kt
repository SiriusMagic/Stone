package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.automation.ApiMode
import com.zirakusa.stone.nativeapp.automation.HubLink
import com.zirakusa.stone.nativeapp.automation.auth.AccessMode
import com.zirakusa.stone.nativeapp.automation.auth.ApiToken
import com.zirakusa.stone.nativeapp.automation.auth.ApiTokens
import com.zirakusa.stone.nativeapp.automation.auth.TokenKind
import com.zirakusa.stone.nativeapp.automation.server.McpServer
import com.zirakusa.stone.nativeapp.data.persistence.SecretBox
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Stone's own switches (Ajustes › Modo MCP) and Arka's channel together: Arka's «Activar MCP» turns «Redireccionar a
 * Hub» on and off, «status» reports every switch, and Lucía's tools on the phone need «Permitir MCP local».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HubRedirectTest {
    @After fun reset() {
        if (ApiMode.hubRedirect) ApiMode.redirectToHub(false)
        ApiMode.allowLocalMcp(false)
        McpServer.stop(); ApiMode.relayUrl = ""; ApiTokens.replaceForTests(emptyList())
    }

    @Test fun kindAndUseSurviveSaving() {
        val token = ApiToken("a", "Arka", "stn_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", AccessMode.FULL, 1, kind = TokenKind.REDIRECT, usage = "Arka")
        val back = ApiToken.parse(ApiToken.serialize(listOf(token))).single()
        assertEquals(TokenKind.REDIRECT, back.kind); assertEquals("Arka", back.usage)
        // Tokens saved by older versions have no type: they are LLM tokens.
        assertEquals(TokenKind.LLM, ApiToken.parse("""[{"id":"x","secret":"s","mode":"write"}]""").single().kind)
    }

    /** Coming from 1.7.30–1.7.35 (only Arka's token was kept): that token stays the hub's, so its link keeps working. */
    @Test fun arkasTokenIsStillTheHubToken() {
        val store = StoneSettingsStore(RuntimeEnvironment.getApplication())
        val hub = ApiToken("h", "Gateway Hub", "stn_" + "h".repeat(40), AccessMode.FULL, 1, kind = TokenKind.REDIRECT)
        store.setLook("api.tokens", SecretBox.seal(ApiToken.serialize(listOf(hub))))
        ApiTokens.load(store, "Principal")
        assertEquals(hub.secret, ApiTokens.redirectToken().secret)
    }

    @Test fun arkaTurnsTheRedirectOnAndOff() {
        ApiMode.relayUrl = "https://stone-relay.example.workers.dev"
        assertFalse(ApiMode.hubRedirect)
        assertEquals("NOT_SAME_DEVELOPER", HubLink.connect(false).getString(HubLink.KEY_ERROR))
        assertEquals("REDIRECT_OFF", HubLink.answer(true).getString(HubLink.KEY_ERROR))
        val answer = HubLink.connect(true)
        assertTrue(ApiMode.hubRedirect); assertEquals(ApiMode.hubLink(), answer.getString(HubLink.KEY_LINK))
        val hub = ApiTokens.redirectToken()
        assertEquals(listOf(hub), ApiTokens.served(true))
        assertTrue(ApiMode.hubLink().endsWith("?token=${hub.secret}"))
        assertTrue(HubLink.status(true).getBoolean("remote"))
        assertEquals("NOT_SAME_DEVELOPER", HubLink.disconnect(false).getString(HubLink.KEY_ERROR))
        assertFalse(HubLink.disconnect(true).getBoolean("remote"))
        assertFalse(ApiMode.hubRedirect)
        assertNull(HubLink.status(true).getString(HubLink.KEY_ERROR))
    }

    /** Lucía runs Stone's tools on the phone only with «Permitir MCP local» on. */
    @Test fun luciaNeedsPermitirMcpLocal() {
        val list = """{"jsonrpc":"2.0","id":3,"method":"tools/list"}"""
        assertEquals("NOT_SAME_DEVELOPER", HubLink.tool(false, list).getString(HubLink.KEY_ERROR))
        assertEquals("LOCAL_MCP_OFF", HubLink.tool(true, list).getString(HubLink.KEY_ERROR))
        ApiMode.allowLocalMcp(true)
        assertTrue(HubLink.status(true).getBoolean("localMcp"))
        assertEquals("BAD_REQUEST", HubLink.tool(true, "").getString(HubLink.KEY_ERROR))
        val answer = org.json.JSONObject(HubLink.tool(true, list).getString("response")!!)
        assertEquals(3, answer.getInt("id"))
        assertTrue(answer.getJSONObject("result").getJSONArray("tools").toString().contains("player_set_shuffle"))
    }
}
