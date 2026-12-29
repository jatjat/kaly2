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
import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Drives the website's robot for three laps. The seeds are fixed, so every run is the same. */
class SimulatedRobotTest {
    private val THREE_LAPS = 960
    private val db = PersistentStorage.DbInitTypes.IN_MEMORY_DB

    // The part of the room that the website's map shows. It's startBounds in the website's rMap.tsx
    private val WEBSITE_X = 58f..298f
    private val WEBSITE_Y = 129f..369f

    // Both robots use about 14
    private val MAX_MB_A_STEP = 16

    private val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    private class Run(val steps: List<RobotCoreActedResults>, val bytes: List<Long>, val sid: Long)

    private fun drive(seed: Long, numSteps: Int): Run {
        val steps = ArrayList<RobotCoreActedResults>()
        val bytes = ArrayList<Long>()
        val finished = CountDownLatch(1)
        val session = KalyServer(dbInit = db, seed = seed, minSimStepTime = 0).inprocessAPI.getRobotSession()!!
        val handler = { _: Any, msg: RTMsg ->
            val results = msg.msg
            if (results is RobotCoreActedResults && steps.size < numSteps) {
                bytes.add(threads.totalThreadAllocatedBytes)
                steps.add(results)
                if (steps.size == numSteps) finished.countDown()
            }
        }
        session.subscribeToRTEvents(handler)
        session.startRobot()
        assertTrue("the robot only took ${steps.size} of $numSteps steps", finished.await(120, TimeUnit.SECONDS))
        session.unsubscribeFromRTEvents(handler)
        return Run(steps, bytes, session.sid)
    }

    private fun truePose(step: RobotCoreActedResults): Pose = (step.subconcResults.pilotPoses as SimPilotPoses).realPose

    private fun apart(one: Pose, two: Pose) = distance(one.x, two.x, one.y, two.y)

    private fun turn(from: Double, to: Double) = Math.abs(Math.IEEEremainder(to - from, 2 * Math.PI))

    private fun List<Double>.percentile(percent: Int) = sorted()[(size - 1) * percent / 100]

    @Test
    fun robot1DrivesSmoothLapsThatSlamFollows() = drivesSmoothLapsThatSlamFollows(1)

    @Test
    fun robot2DrivesSmoothLapsThatSlamFollows() = drivesSmoothLapsThatSlamFollows(2)

    private fun drivesSmoothLapsThatSlamFollows(seed: Long) {
        val run = drive(seed, THREE_LAPS)
        val steps = run.steps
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

        // A step's memory follows how long it takes, but is the same on a slow or busy computer
        val mbAStep = (run.bytes.last() - run.bytes.first()) / 1_000_000.0 / (THREE_LAPS - 1)
        assertTrue("seed $seed: a step used $mbAStep MB", mbAStep < MAX_MB_A_STEP)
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
