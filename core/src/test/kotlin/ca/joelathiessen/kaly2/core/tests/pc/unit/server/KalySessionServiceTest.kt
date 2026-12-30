package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.KalySessionService
import ca.joelathiessen.kaly2.core.server.RobotSessionManager
import ca.joelathiessen.kaly2.proto.ControlRequest
import ca.joelathiessen.kaly2.proto.GetPastIterationsRequest
import ca.joelathiessen.kaly2.proto.ModifySessionSettingsRequest
import ca.joelathiessen.kaly2.proto.ModifySlamSettingsRequest
import ca.joelathiessen.kaly2.proto.SessionServiceGrpc
import ca.joelathiessen.kaly2.proto.SubscribeExistingRequest
import ca.joelathiessen.kaly2.proto.SubscribeNewRequest
import ca.joelathiessen.kaly2.proto.SubscribeResponse
import io.grpc.Context
import io.grpc.Grpc
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.grpc.stub.StreamObserver
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Calls kaly2 over a real gRPC connection, and checks everything that the live website and kaly2ios use.
 *
 * If this fails, they would break too. First make kaly2 work with the old and the new version of them.
 */
class KalySessionServiceTest {
    companion object {
        // Every test uses it, like every visitor does. Starting another one would empty the database
        private val manager = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB).robotSessionManager
    }

    private val server = Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create()).addService(KalySessionService(manager)).build().start()
    private val channel = Grpc.newChannelBuilderForAddress("localhost", server.port, InsecureChannelCredentials.create()).build()
    private val calls = SessionServiceGrpc.newBlockingStub(channel).withDeadlineAfter(60, TimeUnit.SECONDS)

    /** One page of the website, with one stream for everything. */
    private inner class Page : StreamObserver<SubscribeResponse> {
        private val steps = LinkedBlockingQueue<SubscribeResponse>()
        val end = LinkedBlockingQueue<Status>()
        val requests: StreamObserver<ControlRequest> = SessionServiceGrpc.newStub(channel).control(this)

        override fun onNext(step: SubscribeResponse) {
            steps.add(step)
        }

        override fun onError(problem: Throwable) {
            end.add(Status.fromThrowable(problem))
        }

        override fun onCompleted() {
            end.add(Status.OK)
        }

        fun subscribe() = requests.onNext(ControlRequest.newBuilder().setSubscribeNew(SubscribeNewRequest.getDefaultInstance()).build())

        fun run(shouldRun: Boolean) = requests.onNext(ControlRequest.newBuilder()
            .setModifySessionSettings(ModifySessionSettingsRequest.newBuilder().setShouldRun(shouldRun)).build())

        fun step(wanted: (SubscribeResponse) -> Boolean = { true }): SubscribeResponse {
            val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            while (true) {
                val step = steps.poll(giveUp - System.nanoTime(), TimeUnit.NANOSECONDS)
                assertTrue("kaly2 didn't send the step the page waits for", step != null)
                if (wanted(step!!)) return step
            }
        }

        fun stepsStop() {
            while (steps.poll(1, TimeUnit.SECONDS) != null) { /* the last ones from before it paused */ }
        }
    }

    private fun assertNotFound(call: () -> Any) =
        assertEquals(Status.Code.NOT_FOUND, (runCatching(call).exceptionOrNull() as? StatusRuntimeException)?.status?.code)

    @After
    fun stop() {
        channel.shutdownNow()
        server.shutdownNow()
    }

    @Test
    fun everythingThePageNeedsWorks() {
        val page = Page()
        page.subscribe()
        val first = page.step()
        assertEquals("a new robot starts from the beginning", 0L, first.iteration.iterationNo)
        assertTrue("the page reads every pose", first.iteration.run { hasOdoPose() && hasTruePose() && hasBestPose() })
        page.step { it.iteration.truePose != first.iteration.truePose }

        page.requests.onNext(ControlRequest.newBuilder().setModifySlamSettings(ModifySlamSettingsRequest.newBuilder().setNumParticles(5).setSensorDistVar(0.5f).setSensorAngVar(0.01f)).build())
        page.step { it.iteration.particlesCount == 5 }

        page.run(false)
        page.stepsStop()
        page.run(true)
        assertEquals("the same robot carries on", first.robotSessionId, page.step().robotSessionId)

        page.requests.onCompleted()
        assertEquals(Status.Code.OK, page.end.poll(20, TimeUnit.SECONDS)?.code)
        assertTrue("the robot stops when the page leaves", manager.findSession(first.robotSessionId) == null)
    }

    @Test
    fun everyPageGetsItsOwnRobot() {
        val pages = List(2) { Page().apply { subscribe() } }

        assertEquals(2, pages.map { it.step().robotSessionId }.toSet().size)
    }

    @Test
    fun aPageHasToSubscribeFirst() {
        val page = Page()
        page.run(true)

        assertEquals(Status.Code.FAILED_PRECONDITION, page.end.poll(20, TimeUnit.SECONDS)?.code)
    }

    @Test
    fun settingsThatMakeNoSenseAreRefused() {
        val good = ModifySlamSettingsRequest.newBuilder().setNumParticles(20).setSensorDistVar(0.5f).setSensorAngVar(0.01f).build()
        val bad = listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f).flatMap {
            listOf(good.toBuilder().setSensorDistVar(it).build(), good.toBuilder().setSensorAngVar(it).build())
        } + listOf(0, 101, Int.MAX_VALUE).map { good.toBuilder().setNumParticles(it).build() }

        for (settings in bad) {
            val page = Page()
            page.subscribe()
            val robot = page.step().robotSessionId
            page.requests.onNext(ControlRequest.newBuilder().setModifySlamSettings(settings).build())
            assertEquals("for $settings", Status.Code.INVALID_ARGUMENT, page.end.poll(20, TimeUnit.SECONDS)?.code)
            assertTrue("the robot stops", manager.findSession(robot) == null)
        }

        val watcher = calls.subscribeNew(SubscribeNewRequest.getDefaultInstance())
        val robot = watcher.next().robotSessionId
        val refused = runCatching { calls.modifySlamSettings(bad.first().toBuilder().setRobotSessionId(robot).build()) }.exceptionOrNull()
        assertEquals(Status.Code.INVALID_ARGUMENT, (refused as? StatusRuntimeException)?.status?.code)
        assertEquals("its robot drives on", robot, watcher.next().robotSessionId)
    }

    @Test
    fun everythingKaly2iosUsesWorks() {
        val steps = calls.subscribeNew(SubscribeNewRequest.getDefaultInstance())
        val robot = steps.next().robotSessionId
        assertEquals("others can watch the same robot", robot,
            calls.subscribeExisting(SubscribeExistingRequest.newBuilder().setRobotSessionId(robot).build()).next().robotSessionId)

        calls.modifySlamSettings(ModifySlamSettingsRequest.newBuilder().setRobotSessionId(robot).setNumParticles(5)
            .setSensorDistVar(0.5f).setSensorAngVar(0.01f).build())
        while (steps.next().iteration.particlesCount != 5) { /* a step from before the change */ }
        val past = GetPastIterationsRequest.newBuilder().setRobotSessionId(robot)
        while (calls.getPastIterations(past.build()).iterationsCount < 4) {
            steps.next() // they're saved a moment after they're sent
        }
        assertEquals("the newest comes first", listOf(2L, 1L), calls.getPastIterations(past.setFirstIterationNo(1).setUptoIterationNo(2).build()).iterationsList.map { it.iterationNo })

        calls.modifySessionSettings(ModifySessionSettingsRequest.newBuilder().setRobotSessionId(robot).setShouldRun(false).build())
    }

    @Test
    fun theRobotStopsWhenItsClientIsGone() {
        val client = Context.current().withCancellation()
        var robot = 0L
        client.run { robot = calls.subscribeNew(SubscribeNewRequest.getDefaultInstance()).next().robotSessionId }
        client.cancel(null)

        val giveUp = System.currentTimeMillis() + 20_000
        while (manager.findSession(robot) != null && System.currentTimeMillis() < giveUp) Thread.sleep(20)
        assertEquals(null, manager.findSession(robot))
    }

    @Test
    fun robotsThatDontExistAreNotFound() {
        assertNotFound { calls.subscribeExisting(SubscribeExistingRequest.newBuilder().setRobotSessionId(999).build()).next() }
        assertNotFound { calls.getPastIterations(GetPastIterationsRequest.newBuilder().setRobotSessionId(999).build()) }
        assertNotFound { calls.modifySlamSettings(ModifySlamSettingsRequest.newBuilder().setRobotSessionId(999).build()) }
        assertNotFound { calls.modifySessionSettings(ModifySessionSettingsRequest.newBuilder().setRobotSessionId(999).build()) }
    }

    @Test
    fun aRobotOnAnotherServerSaysWhichOne() {
        val otherManager = mock<RobotSessionManager>()
        whenever(otherManager.getHandler(7)).thenReturn(RobotSessionManager.GetHandlerResult.RemoteRobotSessionAddressResult("other"))
        val other = Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create()).addService(KalySessionService(otherManager)).build().start()
        val toOther = Grpc.newChannelBuilderForAddress("localhost", other.port, InsecureChannelCredentials.create()).build()
        try {
            val answer = SessionServiceGrpc.newBlockingStub(toOther).withDeadlineAfter(20, TimeUnit.SECONDS)
                .subscribeExisting(SubscribeExistingRequest.newBuilder().setRobotSessionId(7).build()).asSequence().toList()

            assertEquals(listOf("other"), answer.map { it.retryServer })
        } finally {
            toOther.shutdownNow()
            other.shutdownNow()
        }
    }
}
