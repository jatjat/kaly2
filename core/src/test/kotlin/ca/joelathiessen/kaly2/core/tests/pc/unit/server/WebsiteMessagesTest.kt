package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.KalyWebSocket
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.eclipse.jetty.websocket.WebSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Talks to kaly2 the way the live website does, and checks every field its page reads.
 *
 * If this fails, the live website would break too. First deploy a website that works with the old kaly2 and
 * the new one, then change kaly2.
 */
class WebsiteMessagesTest {
    private val PAGE_READS = mapOf(
        "connectionOpen" to emptySet(),
        "robotSessionSubscribe" to setOf("success", "sessionID"),
        "robotSessionSettings" to setOf("isRunning"),
        "slamInfo" to setOf("particles", "odoPose", "truePose", "bestPose")
    )

    private val sent = LinkedBlockingQueue<String>()
    private val connection = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WebSocket.Connection::class.java)) { _, method, args ->
        when (method.name) {
            "sendMessage" -> { sent.add(args[0] as String); null }
            "isOpen" -> true
            else -> null
        }
    } as WebSocket.Connection

    private fun next(type: String, matching: (JsonObject) -> Boolean = { true }): JsonObject {
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (true) {
            val text = sent.poll(giveUp - System.nanoTime(), TimeUnit.NANOSECONDS)
            assertTrue("kaly2 didn't send the $type the page waits for", text != null)
            val message = JsonParser().parse(text).asJsonObject
            assertTrue("every message says its type and wraps its fields in msg: $text", message.has("msgType") && message.has("msg"))
            val fields = message["msg"].asJsonObject
            if (message["msgType"].asString == type && matching(fields)) {
                PAGE_READS[type]!!.forEach {
                    assertTrue("the page reads $it from $type, but got $fields", fields.has(it) && !fields[it].isJsonNull)
                }
                return fields
            }
        }
    }

    @Test
    fun everythingThePageNeedsWorks() {
        val server = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB)
        val page = KalyWebSocket(server.robotSessionManager)

        page.onOpen(connection)
        next("connectionOpen")

        page.onMessage("""{"msgType":"robotSessionSubscribe","msg":{}}""")
        val robot = next("robotSessionSubscribe")["sessionID"].asLong

        page.onMessage("""{"msgType":"robotSessionSettings","msg":{"shouldRun":true,"shouldReset":false}}""")
        assertEquals(true, next("robotSessionSettings")["isRunning"].asBoolean)
        val step = next("slamInfo")
        assertEquals(robot, step["sessionID"].asLong)
        listOf("odoPose", "truePose", "bestPose").forEach { pose ->
            listOf("x", "y").forEach { assertTrue("the page reads $pose.$it", step[pose].asJsonObject.has(it)) }
        }

        page.onMessage("""{"msgType":"slamSettings","msg":{"numParticles":5,"sensorDistVar":0.5,"sensorAngVar":0.01}}""")
        next("slamInfo") { it["particles"].asJsonArray.size() == 5 }

        page.onMessage("""{"msgType":"robotSessionSettings","msg":{"shouldRun":false,"shouldReset":false}}""")
        assertEquals(false, next("robotSessionSettings")["isRunning"].asBoolean)

        page.onMessage("""{"msgType":"robotSessionSettings","msg":{"shouldRun":true,"shouldReset":true}}""")
        assertEquals(true, next("robotSessionSettings")["isRunning"].asBoolean)
        assertEquals("a new robot starts from the beginning", 0L, next("slamInfo") { it["sessionID"].asLong != robot }["iteration"].asLong)

        page.onMessage("""{"msgType":"pastSlamInfos","msg":{"firstItr":0,"lastItr":5}}""")
        page.onClose(1000, null)
    }
}
