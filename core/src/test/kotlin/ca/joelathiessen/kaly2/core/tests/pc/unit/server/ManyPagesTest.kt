package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.KalySessionService
import ca.joelathiessen.kaly2.proto.ControlRequest
import ca.joelathiessen.kaly2.proto.ModifySessionSettingsRequest
import ca.joelathiessen.kaly2.proto.SessionServiceGrpc
import ca.joelathiessen.kaly2.proto.SubscribeNewRequest
import ca.joelathiessen.kaly2.proto.SubscribeResponse
import io.grpc.Grpc
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.stub.StreamObserver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import java.util.Collections
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Opens, pauses and closes pages all at once, and checks that nothing breaks, locks up or keeps running. */
class ManyPagesTest {
    private val PAGES = 8
    private val VISITS = 4

    /** A page that's opened, and closed once it has its robot's first step. */
    private class Page(website: SessionServiceGrpc.SessionServiceStub, private val problems: MutableList<Throwable>) : StreamObserver<SubscribeResponse> {
        val gotStep = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val requests: StreamObserver<ControlRequest> = website.control(this)

        override fun onNext(step: SubscribeResponse) = gotStep.countDown()

        override fun onCompleted() = closed.countDown()

        override fun onError(problem: Throwable) {
            problems.add(problem)
            closed.countDown()
        }
    }

    private fun robotThreads() = Thread.getAllStackTraces().keys.filter { it.isAlive && it.name == "Sim" }

    @Test
    fun pagesCanComeAndGoAtTheSameTime() {
        val manager = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB).robotSessionManager
        val server = Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create()).addService(KalySessionService(manager)).build().start()
        val channel = Grpc.newChannelBuilderForAddress("localhost", server.port, InsecureChannelCredentials.create()).build()
        val problems = Collections.synchronizedList(ArrayList<Throwable>())
        val finished = CountDownLatch(PAGES)

        repeat(PAGES) { page ->
            thread(isDaemon = true) {
                val random = Random(page.toLong())
                try {
                    repeat(VISITS) {
                        val visit = Page(SessionServiceGrpc.newStub(channel), problems)
                        visit.requests.onNext(ControlRequest.newBuilder().setSubscribeNew(SubscribeNewRequest.getDefaultInstance()).build())
                        assertTrue("a page got no robot", visit.gotStep.await(30, TimeUnit.SECONDS))
                        repeat(3) {
                            visit.requests.onNext(ControlRequest.newBuilder()
                                .setModifySessionSettings(ModifySessionSettingsRequest.newBuilder().setShouldRun(random.nextInt(4) > 0)).build())
                            Thread.sleep(random.nextInt(30).toLong()) // visitors come and go at different moments
                        }
                        visit.requests.onCompleted()
                        assertTrue("a page couldn't close", visit.closed.await(30, TimeUnit.SECONDS))
                    }
                } catch (problem: Throwable) {
                    problems.add(problem)
                } finally {
                    finished.countDown()
                }
            }
        }

        val allFinished = finished.await(60, TimeUnit.SECONDS)
        channel.shutdownNow()
        server.shutdownNow()
        val locked = ManagementFactory.getThreadMXBean().findDeadlockedThreads()
        assertTrue("threads are waiting for each other: ${locked?.size}", locked == null)
        assertTrue("some pages never finished", allFinished)
        assertEquals("pages failed", emptyList<Throwable>(), problems)

        val giveUp = System.currentTimeMillis() + 10_000
        while (robotThreads().isNotEmpty() && System.currentTimeMillis() < giveUp) Thread.sleep(50)
        assertEquals("robots still running with nobody watching", 0, robotThreads().size)
    }
}
