package ca.joelathiessen.kaly2.core.tests.pc.unit.sensor

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.SimPilotPoses
import ca.joelathiessen.kaly2.core.subconscious.SimulatedPilot
import ca.joelathiessen.kaly2.core.subconscious.sensor.SimSensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.SimSpinner
import ca.joelathiessen.util.array2d
import lejos.robotics.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class SimSensorTest {

    /** The angle that the sensor gives for a wall straight to the right on the map */
    private fun measuredAngle(realHeading: Float, odoHeading: Float): Float {
        val walls = array2d<Point?>(100, 100) { null }
        walls[90][50] = Point(90f, 50f)
        val pilot = mock<SimulatedPilot> {
            on { poses } doReturn SimPilotPoses(RobotPose(0, 0f, 10f, 50f, realHeading), RobotPose(0, 0f, 0f, 0f, odoHeading))
        }
        val sample = FloatArray(2)
        SimSensor(walls, 100, 100, 200f, spinner = SimSpinner(0f, 1f, 0.1f), simPilot = pilot).fetchSample(sample, 0)
        return sample[1]
    }

    @Test
    fun theAngleIsRightIfTheOdometrysHeadingIs() = assertEquals(0f, measuredAngle(realHeading = 0.5f, odoHeading = 0.5f), 0.001f)

    @Test
    fun theSensorCannotKnowThatTheOdometrysHeadingIsWrong() =
        assertEquals(0.2f, measuredAngle(realHeading = 0.5f, odoHeading = 0.7f), 0.001f)
}
