package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.persistence.RobotStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import ca.joelathiessen.kaly2.core.tests.pc.unit.util.mbAStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SavedStepsTest {
    private val STEPS = 60
    // It uses about 15
    private val MAX_MB_A_STEP = 16
    private val db = PersistentStorage.DbInitTypes.IN_MEMORY_DB
    private val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    @Test
    fun savesEveryStep() {
        val steps = ArrayList<RobotCoreActedResults>()
        val bytes = ArrayList<Long>()
        val finished = CountDownLatch(1)
        val session = KalyServer(dbInit = db, seed = 3, minSimStepTime = 0).inprocessAPI.getRobotSession()!!
        val handler = { _: Any, msg: RTMsg ->
            val results = msg.msg
            if (results is RobotCoreActedResults && steps.size < STEPS) {
                bytes.add(threads.totalThreadAllocatedBytes)
                steps.add(results)
                if (steps.size == STEPS) finished.countDown()
            }
        }
        session.subscribeToRTEvents(handler)
        session.startRobot()
        assertTrue("the robot only took ${steps.size} of $STEPS steps", finished.await(120, TimeUnit.SECONDS))
        session.unsubscribeFromRTEvents(handler)

        val saved = RobotStorage(session.sid, "test", "", "", db.dbUrl).getIterations(0, Long.MAX_VALUE).associateBy { it.itrNum }
        steps.forEach { step ->
            val savedStep = saved[step.numItrs]
            assertTrue("step ${step.numItrs} wasn't saved", savedStep != null)
            assertEquals(step.slamPose.x, savedStep!!.slamPose.x)
            assertEquals(step.subconcResults.measurements.size, savedStep.measurements.size)
            assertEquals(step.particlePoses.size, savedStep.particles.size)
        }

        // A step's memory follows how long it takes, but is the same on a slow or busy computer
        val mbAStep = mbAStep(bytes)
        assertTrue("a step used $mbAStep MB", mbAStep < MAX_MB_A_STEP)
    }
}
