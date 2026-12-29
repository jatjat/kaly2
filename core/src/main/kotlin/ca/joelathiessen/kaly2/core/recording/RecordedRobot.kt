package ca.joelathiessen.kaly2.core.recording

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.persistence.RobotStorage
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import ca.joelathiessen.kaly2.core.subconscious.RealPilotPoses
import ca.joelathiessen.kaly2.core.subconscious.RobotPilot
import ca.joelathiessen.kaly2.core.subconscious.sensor.Kaly2Sensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.Spinnable

/** Stands in for a robot's wheels and sensor, and gives the readings that were saved. */
class RecordedRobot(
    private val steps: List<RobotStorage.Iteration>,
    override val maxDesiredPlanRot: Float,
    override val maxDesiredPlanDist: Float
) : RobotPilot, Spinnable, Kaly2Sensor {
    private var stepNum = 0
    private var fetched = 0
    private var started = false

    val hasNextStep: Boolean
        get() = stepNum < steps.size

    private val step: RobotStorage.Iteration
        get() = steps[stepNum]

    override val poses: RealPilotPoses
        get() {
            val pose = if (fetched == 0) step.odoPose else step.measurements[fetched - 1].odoPose
            return RealPilotPoses(RobotPose(0, 0f, pose.x, pose.y, pose.heading))
        }

    override val turningClockwise = false

    override val spinning: Boolean
        get() {
            val isSpinning = started || fetched < step.measurements.size
            started = false
            return isSpinning
        }

    override fun spin() {
        started = true
    }

    override fun fetchSample(sample: FloatArray, offset: Int) {
        val measurement = step.measurements[fetched]
        sample[offset] = measurement.distance
        sample[offset + 1] = measurement.probAngle
        fetched++
    }

    override fun execLocalPlan(plan: LocalPlan) {
        stepNum++
        fetched = 0
    }
}
