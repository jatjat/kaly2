package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SimSeedTest {
    private val STEPS = 200
    private val DEFAULT_SEED = 1L

    private class Run(server: KalyServer, private val steps: Int) {
        private val finished = CountDownLatch(1)
        private val positions = ArrayList<List<Float>>()
        private val session = server.inprocessAPI.getRobotSession()!!
        private val handler = { _: Any, msg: RTMsg -> onStep(msg) }

        init {
            session.subscribeToRTEvents(handler)
            session.startRobot()
        }

        private fun onStep(msg: RTMsg) {
            val results = msg.msg
            if (results is RobotCoreActedResults && positions.size < steps) {
                val poses = listOf(results.slamPose, results.subconcResults.pilotPoses.odoPose) + results.particlePoses
                positions.add(poses.flatMap { listOf(it.x, it.y, it.heading) })
                if (positions.size == steps) finished.countDown()
            }
        }

        fun finish(): List<List<Float>> {
            assertEquals("the robot finished its steps", true, finished.await(60, TimeUnit.SECONDS))
            session.unsubscribeFromRTEvents(handler)
            return positions
        }
    }

    private fun server(seed: Long) = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB, seed = seed, minSimStepTime = 0)

    @Test
    fun theSameSeedGivesTheSameRun() {
        val server = server(5)
        val first = Run(server, STEPS)
        val second = Run(server, STEPS)

        val firstPositions = first.finish()
        val secondPositions = second.finish()
        for (i in 0 until STEPS) {
            assertEquals("step $i", firstPositions[i], secondPositions[i])
        }

        assertNotEquals(firstPositions, Run(server(6), STEPS).finish())
    }

    @Test
    fun withoutASeedEveryRobotGetsTheDefaultOne() {
        val withoutASeed = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB, minSimStepTime = 0)
        assertEquals(Run(server(DEFAULT_SEED), STEPS).finish(), Run(withoutASeed, STEPS).finish())
    }
}
