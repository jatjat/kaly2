package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.KalyWebSocket
import org.eclipse.jetty.websocket.WebSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Opens, resets, pauses and closes pages all at once, and checks that nothing breaks, locks up or keeps running. */
class ManyPagesTest {
    private val PAGES = 8
    private val VISITS = 4

    private val connection = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WebSocket.Connection::class.java)) { _, method, _ ->
        if (method.name == "isOpen") true else null
    } as WebSocket.Connection

    private fun robotThreads() = Thread.getAllStackTraces().keys.filter { it.isAlive && it.name == "Sim" }

    @Test
    fun pagesCanComeAndGoAtTheSameTime() {
        val manager = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB).robotSessionManager
        val problems = Collections.synchronizedList(ArrayList<Throwable>())
        val finished = CountDownLatch(PAGES)

        repeat(PAGES) { page ->
            thread(isDaemon = true) {
                val random = Random(page.toLong())
                try {
                    repeat(VISITS) {
                        val socket = KalyWebSocket(manager)
                        socket.onOpen(connection)
                        socket.onMessage("""{"msgType":"robotSessionSubscribe","msg":{}}""")
                        repeat(3) {
                            socket.onMessage("""{"msgType":"robotSessionSettings","msg":{"shouldRun":${random.nextInt(4) > 0},"shouldReset":${random.nextBoolean()}}}""")
                            Thread.sleep(random.nextInt(30).toLong())
                        }
                        socket.onClose(1000, null)
                    }
                } catch (problem: Throwable) {
                    problems.add(problem)
                } finally {
                    finished.countDown()
                }
            }
        }

        val allFinished = finished.await(60, TimeUnit.SECONDS)
        val locked = ManagementFactory.getThreadMXBean().findDeadlockedThreads()
        assertTrue("threads are waiting for each other: ${locked?.size}", locked == null)
        assertTrue("some pages never finished", allFinished)
        assertEquals("pages failed", emptyList<Throwable>(), problems)

        val giveUp = System.currentTimeMillis() + 10_000
        while (robotThreads().isNotEmpty() && System.currentTimeMillis() < giveUp) Thread.sleep(50)
        assertEquals("robots still running with nobody watching", 0, robotThreads().size)
    }
}
