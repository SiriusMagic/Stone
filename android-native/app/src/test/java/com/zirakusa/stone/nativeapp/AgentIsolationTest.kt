package com.zirakusa.stone.nativeapp

import android.os.Looper
import com.zirakusa.stone.nativeapp.automation.actions.BatchItem
import com.zirakusa.stone.nativeapp.automation.actions.StoneJobs
import com.zirakusa.stone.nativeapp.automation.auth.AccessMode
import com.zirakusa.stone.nativeapp.automation.auth.AuthContext
import com.zirakusa.stone.nativeapp.automation.auth.currentAuth
import com.zirakusa.stone.nativeapp.automation.ipc.HubIpc
import com.zirakusa.stone.nativeapp.automation.ipc.StoneMcp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CompletableFuture

/** Each call carries its own authorization in its coroutine, and background jobs belong to whoever started them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentIsolationTest {
    @After fun off() { HubIpc.enable(false) }

    @Test fun authorizationTravelsWithEachCoroutineNotInSharedState() = runBlocking {
        val a = AuthContext("a", "A", AccessMode.READ, setOf("x"))
        val b = AuthContext("b", "B", AccessMode.FULL, emptySet())
        val seen = (1..200).map { index ->
            val auth = if (index % 2 == 0) a else b
            async(Dispatchers.Default + auth) {
                delay((index % 7).toLong())
                withContext(Dispatchers.IO) { yield(); auth to currentAuth() }
            }
        }.map { it.await() }
        seen.forEach { (expected, actual) -> assertSame(expected, actual) }
    }

    @Test fun jobsBelongToTheCallerThatStartedThem() {
        HubIpc.load(RuntimeEnvironment.getApplication()); HubIpc.enable(true)
        val other = AuthContext("other", "Otro", AccessMode.WRITE, emptySet())
        val id = StoneJobs.start("t", listOf(BatchItem("x", null, JSONObject())), owner = StoneMcp.ARKA.tokenId) { _, _ -> JSONObject() }.getString("jobId")
        fun call(tool: String, caller: AuthContext, args: JSONObject = JSONObject()): JSONObject {
            val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call")
                .put("params", JSONObject().put("name", tool).put("arguments", args)).toString()
            val future = CompletableFuture.supplyAsync { JSONObject(StoneMcp.answer(body, caller)!!).getJSONObject("result") }
            while (!future.isDone) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(2) }
            return future.get()
        }
        listOf("stone_job_status", "stone_job_cancel", "stone_job_resume").forEach { tool ->
            val result = call(tool, other, JSONObject().put("jobId", id))
            assertTrue(tool, result.getBoolean("isError"))
            assertEquals(tool, "NOT_FOUND", result.getJSONObject("structuredContent").getJSONObject("error").getString("code"))
        }
        assertEquals(id, call("stone_job_status", StoneMcp.ARKA).getJSONObject("structuredContent").getJSONArray("jobs")
            .getJSONObject(0).getString("jobId"))
    }
}
