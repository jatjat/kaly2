package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.ev3.DistSensorComm
import ca.joelathiessen.kaly2.core.ev3.RobotComm
import ca.joelathiessen.kaly2.core.ev3.RobotInfo
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.server.RealPilot
import ca.joelathiessen.kaly2.core.server.RealSensor
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import com.nhaarman.mockito_kotlin.any
import com.nhaarman.mockito_kotlin.argumentCaptor
import com.nhaarman.mockito_kotlin.atLeastOnce
import com.nhaarman.mockito_kotlin.mock
import com.nhaarman.mockito_kotlin.verify
import com.nhaarman.mockito_kotlin.whenever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealPilotTest {
    private val WHEEL_RADIUS = 10f
    private val WHEEL_BASE = 20f
    private val MAX_ANGLE = 1f
    private val MAX_SPEED = 2f

    private val subscribers = ArrayList<(RobotInfo) -> Unit>()
    private val robot = mock<RobotComm>().apply {
        whenever(subscribeToRobotInfo(any())).thenAnswer {
            @Suppress("UNCHECKED_CAST")
            subscribers.add(it.arguments[0] as (RobotInfo) -> Unit)
            Unit
        }
    }
    private val pilot = RealPilot(robot, WHEEL_RADIUS, WHEEL_BASE, MAX_ANGLE, MAX_SPEED, 10f, RobotPose(0, 0f, 0f, 0f, 0f), 1f)

    private fun robotSays(travelAngle: Float, steerAngle: Float = 0f, sensorAngle: Float = 0f) =
        subscribers.forEach { it(RobotInfo(steerAngle, sensorAngle, false, travelAngle, 0f)) }

    private fun commandFor(angle: Float, distance: Float): Pair<Float, Float> {
        pilot.execLocalPlan(LocalPlan(angle, distance, 0f, 0f, 0f, 0f, 0f))
        val sentAngle = argumentCaptor<Float>()
        val sentSpeed = argumentCaptor<Float>()
        verify(robot, atLeastOnce()).driveAtAngle(sentAngle.capture(), sentSpeed.capture())
        return Pair(sentAngle.lastValue, sentSpeed.lastValue)
    }

    @Test
    fun drivesAsFarAsItsWheelsTurn() {
        listOf(3f, 3.5f, 4f, 4.5f, 4.5f).forEach { robotSays(it) }

        assertEquals("1.5 radians of a wheel of radius 10", 15f, pilot.poses.odoPose.x, 0.001f)
        assertEquals(0f, pilot.poses.odoPose.y, 0.001f)
    }

    @Test
    fun turnsAsMuchAsThePlanAsksFor() {
        val (steerAngle, _) = commandFor(0.5f, 20f)

        for (part in 0..10) robotSays(2f * part / 10, steerAngle)

        assertEquals(0.5f, pilot.poses.odoPose.heading, 0.001f)
        assertEquals("an arc of 20 turning 0.5", 20f * Math.sin(0.5).toFloat() / 0.5f, pilot.poses.odoPose.x, 0.01f)
        assertEquals("an arc of 20 turning 0.5", 20f * (1 - Math.cos(0.5).toFloat()) / 0.5f, pilot.poses.odoPose.y, 0.01f)
    }

    @Test
    fun standsStillWhileItsWheelsDo() {
        repeat(5) { robotSays(1f, steerAngle = 0.4f) }

        assertEquals(0f, pilot.poses.odoPose.heading, 0f)
    }

    @Test
    fun stopsWhenThePlanIsToStop() {
        assertEquals(Pair(0f, 0f), commandFor(0f, 0f))
    }

    @Test
    fun neverAsksForMoreThanTheRobotCanDo() {
        assertEquals(Pair(-MAX_ANGLE, MAX_SPEED), commandFor(-1f, 1f).let { (angle, _) -> Pair(angle, commandFor(0f, 100f).second) })
        assertTrue(commandFor(1f, 5f).first <= MAX_ANGLE)
    }

    @Test
    fun readingsHaveTheirAngleInTheRoom() {
        var sendDist: (Float) -> Unit = {}
        val distances = mock<DistSensorComm>()
        whenever(distances.subscribeToDistSensorInfo(any())).thenAnswer {
            @Suppress("UNCHECKED_CAST")
            sendDist = it.arguments[0] as (Float) -> Unit
            Unit
        }
        val sensor = RealSensor(distances, robot, { 0.5f })
        sendDist(42f)
        robotSays(0f, sensorAngle = 0.7f)

        val sample = FloatArray(2)
        sensor.fetchSample(sample, 0)

        assertEquals(42f, sample[0], 0f)
        assertEquals("the sensor's angle plus the robot's", 1.2f, sample[1], 0.0001f)
    }
}
