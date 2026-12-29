package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.persistence.RobotStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import ca.joelathiessen.kaly2.core.subconscious.SimPilotPoses
import ca.joelathiessen.util.distance
import lejos.robotics.navigation.Pose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Drives the website's robot for three laps. The seeds are fixed, so every run is the same. */
class SimulatedRobotTest {
    private val THREE_LAPS = 960
    private val db = PersistentStorage.DbInitTypes.IN_MEMORY_DB

    // The part of the room that the website's map shows. It's startBounds in the website's rMap.tsx
    private val WEBSITE_X = 58f..298f
    private val WEBSITE_Y = 129f..369f

    private class Run(val steps: List<RobotCoreActedResults>, val sid: Long)

    private fun drive(seed: Long, numSteps: Int): Run {
        val steps = ArrayList<RobotCoreActedResults>()
        val finished = CountDownLatch(1)
        val session = KalyServer(dbInit = db, seed = seed, minSimStepTime = 0).inprocessAPI.getRobotSession()!!
        val handler = { _: Any, msg: RTMsg ->
            val results = msg.msg
            if (results is RobotCoreActedResults && steps.size < numSteps) {
                steps.add(results)
                if (steps.size == numSteps) finished.countDown()
            }
        }
        session.subscribeToRTEvents(handler)
        session.startRobot()
        assertTrue("the robot only took ${steps.size} of $numSteps steps", finished.await(120, TimeUnit.SECONDS))
        session.unsubscribeFromRTEvents(handler)
        return Run(steps, session.sid)
    }

    private fun truePose(step: RobotCoreActedResults): Pose = (step.subconcResults.pilotPoses as SimPilotPoses).realPose

    private fun apart(one: Pose, two: Pose) = distance(one.x, two.x, one.y, two.y)

    private fun turn(from: Double, to: Double) = Math.abs(Math.IEEEremainder(to - from, 2 * Math.PI))

    private fun List<Double>.percentile(percent: Int) = sorted()[(size - 1) * percent / 100]

    @Test
    fun drivesSmoothLapsThatSlamFollows() {
        for (seed in 1L..2L) {
            val steps = drive(seed, THREE_LAPS).steps
            val poses = steps.map { truePose(it) }
            val moves = poses.zipWithNext()

            val driven = moves.map { (from, to) -> apart(from, to).toDouble() }.sum()
            assertTrue("seed $seed: drove $driven, about three laps is 1800", driven > 1700)
            val stops = moves.count { (from, to) -> apart(from, to) < 0.01f }
            assertTrue("seed $seed: stood still for $stops steps", stops < THREE_LAPS / 50)
            val turns = moves.map { (from, to) -> Math.toDegrees(turn(from.heading.toDouble(), to.heading.toDouble())) }
            assertTrue("seed $seed: turned ${turns.percentile(99)} degrees in a step", turns.percentile(99) < 8)

            val xs = poses.map { it.x }
            val ys = poses.map { it.y }
            assertTrue("seed $seed: off the website's map, x $xs", xs.all { it in WEBSITE_X })
            assertTrue("seed $seed: off the website's map, y $ys", ys.all { it in WEBSITE_Y })
            assertTrue("seed $seed: only drove in part of the room", xs.maxOrNull()!! - xs.minOrNull()!! > 160)

            val slamErrors = steps.map { apart(it.slamPose, truePose(it)).toDouble() }
            assertTrue("seed $seed: SLAM was off by ${slamErrors.percentile(95)}", slamErrors.percentile(95) < 10)
            val headingErrors = steps.map { Math.toDegrees(turn(it.slamPose.heading.toDouble(), truePose(it).heading.toDouble())) }
            assertTrue("seed $seed: SLAM's heading was off by ${headingErrors.percentile(95)}", headingErrors.percentile(95) < 12)
        }
    }

    @Test
    fun savesEveryStep() {
        val run = drive(3, 60)

        val saved = RobotStorage(run.sid, "test", "", "", db.dbUrl).getIterations(0, Long.MAX_VALUE).associateBy { it.itrNum }

        run.steps.forEach { step ->
            val savedStep = saved[step.numItrs]
            assertTrue("step ${step.numItrs} wasn't saved", savedStep != null)
            assertEquals(step.slamPose.x, savedStep!!.slamPose.x)
            assertEquals(step.subconcResults.measurements.size, savedStep.measurements.size)
            assertEquals(step.particlePoses.size, savedStep.particles.size)
        }
    }
}
