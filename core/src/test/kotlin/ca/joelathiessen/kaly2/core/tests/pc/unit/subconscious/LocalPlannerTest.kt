package ca.joelathiessen.kaly2.core.tests.pc.unit.subconscious

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import ca.joelathiessen.kaly2.core.subconscious.LocalPlanner
import ca.joelathiessen.util.FloatMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.junit.MockitoJUnitRunner
import java.util.ArrayList

@RunWith(MockitoJUnitRunner::class)
class LocalPlannerTest {
    val EPSILON = 0.001f
    val DEFAULT_SENSOR_X = 0f
    val DEFAULT_SENSOR_Y = 0f
    val ROBOT_SIZE = 0.25f
    val OBSTACLE_SIZE = 1f
    val GRID_SIZE = 100f
    val GRID_STEP = 5f
    val ROT_STEP = 0.1f
    val DIST_STEP = 0.1f
    val MAX_ROT = 1f
    val MAX_DIST = 10f
    val GOAL_DIST = 5f

    fun makeMeasurement(
        x: Float,
        y: Float,
        sensorPos: RobotPose = RobotPose(0, 0f, DEFAULT_SENSOR_X, DEFAULT_SENSOR_Y, 0f)
    ): Measurement {
        val deltaX = x - sensorPos.x
        val deltaY = y - sensorPos.y
        val dist = FloatMath.sqrt((deltaX * deltaX) + (deltaY * deltaY))
        val ang = FloatMath.atan2(deltaY, deltaX)
        return Measurement(dist, ang, sensorPos, sensorPos, 0L)
    }

    @Test
    fun testZeroAng() {
        val staticObstacles = ArrayList<Measurement>()
        val startPose = RobotPose(0, 0f, 0f, 0f, 0f)

        val maxAng = 1.0f
        val maxDist = 10.0f
        val distStep = 0.1f

        val desiredPath = ArrayList<RobotPose>()
        val desDist = 3.5f
        val desAng = 0f
        desiredPath.add(RobotPose(1, 0f, desDist, 0f, desAng))

        val planner = LocalPlanner(0.25f, 0.1f, distStep, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, startPose, maxAng, maxDist, desiredPath)

        assertEquals(plan.angle, 0.0f, EPSILON)
        assertEquals(plan.distance, 3.5f, EPSILON)
    }

    @Test
    fun testZeroDist() {
        val staticObstacles = ArrayList<Measurement>()
        val startPose = RobotPose(0, 0f, 0f, 0f, 0f)

        val maxAng = 1.1f
        val maxDist = 10.0f
        val distStep = 0.1f

        val desiredPath = ArrayList<RobotPose>()
        val desDist = 0.0f
        val desAng = 1.0f
        desiredPath.add(RobotPose(1, 0f, desDist, 0f, desAng))

        val planner = LocalPlanner(0.25f, 0.1f, distStep, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, startPose, maxAng, maxDist, desiredPath)

        assertEquals(plan.angle, 1.0f, EPSILON)
        assertEquals(plan.distance, 0.0f, EPSILON)
    }

    @Test
    fun testAngAndDist() {
        val staticObstacles = ArrayList<Measurement>()
        val startPose = RobotPose(0, 0f, 0f, 0f, 0f)

        val maxAng = 1.1f
        val maxDist = 10.0f
        val distStep = 0.1f

        val desiredPath = ArrayList<RobotPose>()
        val desAng = 1.0f
        desiredPath.add(RobotPose(1, 0f, 7f, 7f, desAng))

        val planner = LocalPlanner(0.25f, 0.1f, distStep, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, startPose, maxAng, maxDist, desiredPath)

        assertEquals(plan.angle, 1.0f, EPSILON)
        assertEquals(plan.distance, 9.9f, EPSILON)
    }

    @Test
    fun testBlockedByVertLine() {
        val staticObstacles = ArrayList<Measurement>()
        for (y in -10 until 10 step 1) {
            staticObstacles += makeMeasurement(1.9f, y.toFloat())
        }

        val startPose = RobotPose(0, 0f, 0f, 0f, 0f)

        val maxAng = 1.0f
        val maxDist = 10.0f
        val distStep = 0.1f

        val desiredPath = ArrayList<RobotPose>()
        val desDist = 5.0f
        val desAng = 0.0f
        desiredPath.add(RobotPose(1, 0f, desDist, 0f, desAng))

        val planner = LocalPlanner(0.25f, 0.1f, distStep, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, startPose, maxAng, maxDist, desiredPath)

        assertEquals(plan.angle, 0.0f, EPSILON)
        assertEquals(plan.distance, 0.6f, EPSILON)
    }

    @Test
    fun testGoAroundVertLine() {
        val staticObstacles = ArrayList<Measurement>()
        for (y in -10 until 1 step 1) {
            staticObstacles += makeMeasurement(4.9f, y - 0.6f)
        }

        val startPose = RobotPose(0, 0f, 0f, 0f, 0f)

        val maxAng = 1.0f
        val maxDist = 10.0f
        val distStep = 0.1f

        val desiredPath = ArrayList<RobotPose>()
        val desDist = 5.0f
        val desAng = 0.0f
        desiredPath.add(RobotPose(1, 0f, desDist, 0f, desAng))

        val planner = LocalPlanner(0.25f, 0.1f, distStep, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, startPose, maxAng, maxDist, desiredPath)

        assertEquals(plan.angle, 0.4f, EPSILON)
        assertEquals(plan.distance, 4.9f, EPSILON)
    }

    @Test
    fun testDrivesAwayFromAWallItIsTooCloseTo() {
        val staticObstacles = ArrayList<Measurement>()
        for (y in -10 until 10 step 1) {
            staticObstacles += makeMeasurement(-1f, y.toFloat())
        }
        val desiredPath = arrayListOf(RobotPose(1, 0f, 5f, 0f, 0f))

        val planner = LocalPlanner(0.25f, 0.1f, 0.1f, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, RobotPose(0, 0f, 0f, 0f, 0f), 1.0f, 10.0f, desiredPath)

        assertEquals(5f, plan.distance, 0.11f)
    }

    @Test
    fun testDrivesNoCloserToAWallItIsTooCloseTo() {
        val staticObstacles = ArrayList<Measurement>()
        for (y in -10 until 10 step 1) {
            staticObstacles += makeMeasurement(1f, y.toFloat())
        }
        val desiredPath = arrayListOf(RobotPose(1, 0f, 5f, 0f, 0f))

        val planner = LocalPlanner(0.25f, 0.1f, 0.1f, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(staticObstacles, RobotPose(0, 0f, 0f, 0f, 0f), 1.0f, 10.0f, desiredPath)

        assertEquals(0f, plan.endX, EPSILON)
    }

    @Test
    fun testPlansWithObstaclesAtTheEdgeOfItsGrid() {
        val edge = GRID_SIZE / 2
        val obstacles = arrayListOf(makeMeasurement(edge, 0f), makeMeasurement(-edge, 0f), makeMeasurement(0f, edge), makeMeasurement(0f, -edge))
        val desiredPath = arrayListOf(RobotPose(1, 0f, GOAL_DIST, 0f, 0f))

        val planner = LocalPlanner(ROBOT_SIZE, ROT_STEP, DIST_STEP, GRID_STEP, GRID_SIZE, OBSTACLE_SIZE)
        val plan = planner.makePlan(obstacles, RobotPose(0, 0f, 0f, 0f, 0f), MAX_ROT, MAX_DIST, desiredPath)

        assertEquals(GOAL_DIST, plan.distance, DIST_STEP + EPSILON)
    }

    @Test
    fun testPlansTheSameWhereverTheRobotIs() {
        fun planAt(x: Float, y: Float): LocalPlan {
            val obstacles = ArrayList<Measurement>()
            for (offset in -10 until 1) {
                obstacles += makeMeasurement(x + 5f, y + offset - 0.5f, RobotPose(0, 0f, x, y, 0f))
            }
            val desiredPath = arrayListOf(RobotPose(1, 0f, x + 5f, y, 0f))
            return LocalPlanner(0.25f, 0.1f, 0.1f, 5.0f, 100.0f, 1.0f).makePlan(obstacles, RobotPose(0, 0f, x, y, 0f), 1f, 10f, desiredPath)
        }

        val plan = planAt(0f, 0f)
        assertTrue("goes around the wall", plan.angle > 0.2f && plan.distance > 4f)
        listOf(-512f to -512f, 1024f to -2048f, -2048f to 1024f).forEach { (x, y) ->
            assertEquals("angle at $x, $y", plan.angle, planAt(x, y).angle, 0.11f)
            assertEquals("distance at $x, $y", plan.distance, planAt(x, y).distance, 0.11f)
        }
    }

    @Test
    fun testTurnsTheShortWayAfterSeveralLaps() {
        val threeLaps = (3 * 2 * Math.PI).toFloat()
        val desiredPath = arrayListOf(RobotPose(1, 0f, 0f, 0f, 1.0f))

        val planner = LocalPlanner(0.25f, 0.1f, 0.1f, 5.0f, 100.0f, 1.0f)
        val plan = planner.makePlan(ArrayList(), RobotPose(0, 0f, 0f, 0f, threeLaps), 1.1f, 10.0f, desiredPath)

        assertEquals(1.0f, plan.angle, EPSILON)
        assertEquals(0.0f, plan.distance, EPSILON)
    }
}