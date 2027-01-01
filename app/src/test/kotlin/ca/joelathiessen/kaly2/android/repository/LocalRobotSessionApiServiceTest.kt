package ca.joelathiessen.kaly2.android.repository

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import ca.joelathiessen.kaly2.core.server.messages.RTRobotMsg
import ca.joelathiessen.kaly2.core.server.messages.RTSlamInfoMsg
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Uses a real server with a simulated robot. */
class LocalRobotSessionApiServiceTest {
    private val received = LinkedBlockingQueue<RTRobotMsg>()
    private val happened = ArrayList<Any?>()
    private val fail = { failure: ApiServiceFailure -> happened.add(failure.javaClass.simpleName); Unit }

    companion object {
        private val OTHER_ROBOTS_STEPS = 20

        private val server = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB)
        private val service = LocalRobotSessionApiService(server, Executor { it.run() })
    }

    @After
    fun leaveTheRobot() {
        service.setRobotSessionSettings(false, {}, {})
        service.unsubscribeFromRobotSession({}, {})
    }

    private fun subscribe(sid: Long? = null) =
        service.subscribeToRobotSession(sid, false, { received.add(it) }, { happened.add(it) }, fail)

    private fun nextStep(isRight: (RTSlamInfoMsg) -> Boolean = { true }): RTSlamInfoMsg {
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (true) {
            val message = received.poll(giveUp - System.nanoTime(), TimeUnit.NANOSECONDS) ?: throw AssertionError("no step came")
            if (message is RTSlamInfoMsg && isRight(message)) return message
        }
    }

    /** Checks that no steps come from the app's robot, while another robot on the same server takes some. */
    private fun noStepsComeWhileAnotherRobotDrives(why: String) {
        received.clear()
        letAnotherRobotDrive()
        assertTrue(why, received.isEmpty())
    }

    private fun letAnotherRobotDrive() {
        val steps = CountDownLatch(OTHER_ROBOTS_STEPS)
        val other = server.inprocessAPI.getRobotSession()!!
        val onMessage = { _: Any, message: RTMsg -> if (message.msg is RTSlamInfoMsg) steps.countDown() }
        other.subscribeToRTEvents(onMessage)
        other.startRobot()
        val drove = steps.await(20, TimeUnit.SECONDS)
        other.unsubscribeFromRTEvents(onMessage)
        assertTrue("the other robot drives", drove)
    }

    @Test
    fun runsPausesAndLeavesARobot() {
        subscribe()
        val sid = happened.single() as Long
        service.setRobotSessionSettings(true, { happened.add("started") }, fail)
        assertEquals(sid, nextStep().sessionID)

        service.setSlamSettings(5, 0.01f, 0.5f, { happened.add("set") }, fail)
        nextStep { it.particles.size == 5 && it.iteration > 3 }

        service.setRobotSessionSettings(false, { happened.add("paused") }, fail)
        // The robot can still finish the step that it's taking
        letAnotherRobotDrive()
        noStepsComeWhileAnotherRobotDrives("the paused robot still drives")

        service.getPastIterations(1, 3, { past -> happened.add(past.slamInfos.map { it.iteration }.sorted()) }, fail)
        service.unsubscribeFromRobotSession({ happened.add("left") }, fail)
        assertEquals(listOf(sid, "started", "set", "paused", listOf(1L, 2L, 3L), "left"), happened)

        subscribe()
        assertTrue("a new robot", happened.last() != sid)
    }

    @Test
    fun givesTheAppEverythingTheServerSends() {
        subscribe()
        service.setRobotSessionSettings(true, {}, fail)
        nextStep()

        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (received.poll(1, TimeUnit.SECONDS) !is RobotCoreActedResults) assertTrue(System.nanoTime() < giveUp)
    }

    @Test
    fun saysWhenThereIsNoRobot() {
        service.setRobotSessionSettings(true, { happened.add("started") }, fail)
        service.setSlamSettings(5, 0.01f, 0.5f, { happened.add("set") }, fail)
        service.getPastIterations(0, 3, { happened.add("past") }, fail)
        subscribe(12345)

        assertEquals(List(3) { "NoSessionPresentFailure" } + "NoSessionObtainedFailure", happened)
    }

    @Test
    fun keepsItsRobotWhenAskedToSubscribeAgain() {
        subscribe()
        subscribe()
        subscribe(happened[0] as Long)

        assertEquals(List(2) { "SubscribedToAnotherSessionFailure" }, happened.drop(1))
    }

    @Test
    fun leavesItsRobotToSubscribeToAnother() {
        subscribe()
        service.setRobotSessionSettings(true, {}, fail)
        val first = nextStep().sessionID
        subscribe(12345)

        assertEquals("NoSessionObtainedFailure", happened.last())
        noStepsComeWhileAnotherRobotDrives("steps still come from $first")
    }
}
