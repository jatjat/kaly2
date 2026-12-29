package ca.joelathiessen.kaly2.core.tests.pc.unit.subconscious

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.pointAhead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PointAheadTest {
    private val EPSILON = 0.001f

    private fun at(x: Float, y: Float = 0f) = RobotPose(0, 0f, x, y, 0f)

    private val path = listOf(at(0f), at(40f), at(40f, 40f))

    private fun check(x: Float, y: Float, robot: RobotPose, lookahead: Float) {
        val point = pointAhead(path, robot, lookahead)!!
        assertEquals(x, point.x, EPSILON)
        assertEquals(y, point.y, EPSILON)
    }

    @Test
    fun isLookaheadFurtherAlongThePath() {
        check(20f, 0f, at(0f), 20f)
        check(30f, 0f, at(10f), 20f)
    }

    @Test
    fun measuresFromThePathsNearestPointToTheRobot() {
        check(30f, 0f, at(10f, 5f), 20f)
    }

    @Test
    fun goesAroundCorners() {
        check(40f, 10f, at(30f), 20f)
    }

    @Test
    fun isNeverAPointTheRobotHasPassed() {
        check(40f, 35f, at(41f, 15f), 20f)
    }

    @Test
    fun stopsAtThePathsEnd() {
        check(40f, 40f, at(40f, 30f), 20f)
        check(40f, 40f, at(40f, 60f), 20f)
    }

    @Test
    fun copesWithVeryShortPaths() {
        assertNull(pointAhead(emptyList(), at(0f), 20f))
        assertEquals(5f, pointAhead(listOf(at(5f)), at(0f), 20f)!!.x, EPSILON)
        assertEquals(5f, pointAhead(listOf(at(5f), at(5f)), at(0f), 20f)!!.x, EPSILON)
    }
}
