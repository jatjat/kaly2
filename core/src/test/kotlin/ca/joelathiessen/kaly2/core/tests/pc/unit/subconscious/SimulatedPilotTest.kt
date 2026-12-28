package ca.joelathiessen.kaly2.core.tests.pc.unit.subconscious

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import ca.joelathiessen.kaly2.core.subconscious.SimulatedPilot
import org.junit.Assert.assertEquals
import org.junit.Test

class SimulatedPilotTest {
    private val EPSILON = 0.001f
    private val STEP_DIST = 2f

    private fun makePilot() = SimulatedPilot(0f, 0f, STEP_DIST, RobotPose(0, 0f, 0f, 0f, 0f), 1f, 20f)

    private fun makePlan(angle: Float, distance: Float) = LocalPlan(angle, distance, 0f, 0f, 0f, 0f, 0f)

    @Test
    fun turnsOnlyAsFarAsItDrives() {
        val pilot = makePilot()

        pilot.execLocalPlan(makePlan(0.5f, 20f))

        assertEquals(0.05f, pilot.poses.realPose.heading, EPSILON)
        assertEquals(0.05f, pilot.poses.odoPose.heading, EPSILON)
    }

    @Test
    fun tenStepsAlongAnArcEndWhereTheArcDoes() {
        val pilot = makePilot()

        for (i in 0 until 10) {
            pilot.execLocalPlan(makePlan(0.5f - 0.05f * i, 20f - STEP_DIST * i))
        }

        assertEquals(0.5f, pilot.poses.realPose.heading, EPSILON)
        assertEquals(40f * Math.sin(0.5).toFloat(), pilot.poses.realPose.x, EPSILON * 10)
        assertEquals(40f * (1f - Math.cos(0.5).toFloat()), pilot.poses.realPose.y, EPSILON * 10)
    }

    @Test
    fun makesTheWholeTurnOfAPlanShorterThanAStep() {
        val pilot = makePilot()

        pilot.execLocalPlan(makePlan(0.5f, 1f))

        assertEquals(0.5f, pilot.poses.realPose.heading, EPSILON)
    }

    @Test
    fun turnsOnTheSpotWhenThePlanGoesNowhere() {
        val pilot = makePilot()

        pilot.execLocalPlan(makePlan(0.5f, 0f))

        assertEquals(0.5f, pilot.poses.realPose.heading, EPSILON)
        assertEquals(0f, pilot.poses.realPose.x, EPSILON)
        assertEquals(0f, pilot.poses.realPose.y, EPSILON)
    }
}
