package ca.joelathiessen.kaly2.core.tests.pc.unit.planner

import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.planner.AStarPathPlanner
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.distance
import lejos.robotics.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AStarPathPlannerTest {
    private val OBS_SIZE = 2f

    private fun pose(x: Float, y: Float) = RobotPose(0, 0f, x, y, 0f)

    private fun map(points: List<Point>) = MapTree().also { map -> points.forEach { map.add(it) } }

    private fun wall(x: Float, ys: IntRange) = ys.map { Point(x, it.toFloat()) }

    private fun planner(obstacles: MapTree, start: RobotPose, end: RobotPose) =
        AStarPathPlanner(obstacles, OBS_SIZE, 400f, 10f, start, end)

    private fun assertClear(path: List<RobotPose>, obstacles: List<Point>, clearance: Float) {
        path.zipWithNext().forEach { (from, to) ->
            val length = distance(from.x, to.x, from.y, to.y)
            for (step in 0..length.toInt()) {
                val x = from.x + (to.x - from.x) * step / length
                val y = from.y + (to.y - from.y) * step / length
                val nearest = obstacles.map { distance(it.x, x, it.y, y) }.minOrNull()!!
                assertTrue("$x, $y is $nearest from an obstacle", nearest >= clearance - 0.01f)
            }
        }
    }

    @Test
    fun goesStraightWhenNothingIsInTheWay() {
        val path = planner(MapTree(), pose(0f, 0f), pose(100f, 50f)).getManeuvers()

        assertEquals(2, path.size)
        assertEquals(100f, path.last().x)
        assertEquals(50f, path.last().y)
        assertEquals(FloatMath.atan2(50f, 100f), path.last().heading)
    }

    @Test
    fun goesAroundAWall() {
        val wall = wall(50f, -60..60)
        val path = planner(map(wall), pose(0f, 0f), pose(100f, 0f)).getManeuvers()

        assertEquals(100f, path.last().x)
        assertEquals(0f, path.last().y)
        assertClear(path, wall, OBS_SIZE)
        assertTrue("only turns at the wall", path.size <= 5)
    }

    @Test
    fun getsCloseToAGoalItCannotReach() {
        val box = wall(80f, -40..40) + wall(160f, -40..40) + (80..160).flatMap { listOf(Point(it.toFloat(), -40f), Point(it.toFloat(), 40f)) }
        val path = planner(map(box), pose(0f, 0f), pose(120f, 0f)).getManeuvers()

        assertTrue(path.last().x > 60f)
        assertClear(path, box, OBS_SIZE)
    }

    @Test
    fun leavesAWallItIsAlreadyTooCloseTo() {
        val wall = wall(-1f, -60..60)
        val path = planner(map(wall), pose(0f, 0f), pose(-50f, 0f)).getManeuvers()

        assertTrue(path.size > 2)
        assertEquals(-50f, path.last().x)
        assertClear(path, wall, 1f)
    }
}
