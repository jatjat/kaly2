package ca.joelathiessen.kaly2.core.tests.pc.unit.simulation

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.simulation.configureSimRobotFactory
import ca.joelathiessen.kaly2.core.subconscious.SimPilotPoses
import ca.joelathiessen.kaly2.core.tests.pc.unit.util.mbAStep
import ca.joelathiessen.util.distance
import lejos.robotics.navigation.Pose
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory

/** Drives the website's robot for three laps. The seeds are fixed, so every run is the same. */
class SimulatedRobotTest {
    private val THREE_LAPS = 960

    // The part of the room that the website's map shows. It's startBounds in the website's rMap.tsx
    private val WEBSITE_X = 58f..298f
    private val WEBSITE_Y = 129f..369f

    // Both robots use about 10
    private val MAX_MB_A_STEP = 12

    private val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    private class Run(val steps: List<RobotCoreActedResults>, val bytes: List<Long>)

    private fun drive(seed: Long, numSteps: Int): Run {
        val robot = configureSimRobotFactory().makeRobot(seed).runner
        val bytes = ArrayList<Long>()
        val steps = List(numSteps) { robot.step().also { bytes.add(threads.currentThreadAllocatedBytes) } }
        return Run(steps, bytes)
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
        val mbAStep = mbAStep(run.bytes)
        assertTrue("seed $seed: a step used $mbAStep MB", mbAStep < MAX_MB_A_STEP)
    }
}
