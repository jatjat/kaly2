package ca.joelathiessen.kaly2.core.tests.pc.unit.odometry

import ca.joelathiessen.kaly2.core.odometry.AccurateSlamOdometry
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import org.junit.Assert.assertEquals
import org.junit.Test

class AccurateSlamOdometryTest {
    private val EPSILON = 0.001f

    private fun pose(x: Float, y: Float, heading: Float) = RobotPose(0, 0f, x, y, heading)

    private fun output(slam: RobotPose, odoThen: RobotPose, odoNow: RobotPose): RobotPose {
        val odometry = AccurateSlamOdometry(odoThen) { odoNow }
        odometry.setInputPoses(slam, odoThen)
        return odometry.getOutputPose()
    }

    @Test
    fun addsTheOdometrysMovementWhenTheHeadingsAgree() {
        val out = output(pose(10f, 20f, 0.3f), pose(1f, 2f, 0.3f), pose(3f, 5f, 0.4f))

        assertEquals(12f, out.x, EPSILON)
        assertEquals(23f, out.y, EPSILON)
        assertEquals(0.4f, out.heading, EPSILON)
    }

    @Test
    fun turnsTheOdometrysMovementToSlamsHeading() {
        val quarterTurn = (Math.PI / 2).toFloat()
        val out = output(pose(10f, 20f, quarterTurn), pose(0f, 0f, 0f), pose(2f, 0f, 0f))

        assertEquals(10f, out.x, EPSILON)
        assertEquals(22f, out.y, EPSILON)
        assertEquals(quarterTurn, out.heading, EPSILON)
    }

    @Test
    fun keepsTheDistanceDrivenWhateverTheHeadings() {
        for (difference in listOf(-2f, -0.5f, 0.2f, 1f, 3f)) {
            val out = output(pose(0f, 0f, difference), pose(0f, 0f, 0f), pose(3f, 4f, 0f))

            assertEquals(5.0, Math.hypot(out.x.toDouble(), out.y.toDouble()), 0.001)
        }
    }
}
