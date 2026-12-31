package ca.joelathiessen.kaly2.core.ev3

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import ca.joelathiessen.kaly2.core.subconscious.PilotPoses
import ca.joelathiessen.kaly2.core.subconscious.RealPilotPoses
import ca.joelathiessen.kaly2.core.subconscious.RobotPilot
import ca.joelathiessen.kaly2.core.subconscious.sensor.Kaly2Sensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.Spinnable
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.rotate
import java.util.concurrent.atomic.AtomicBoolean

class RealPilot(
    private val robotComm: RobotComm,
    private val wheelRadius: Float,
    private val wheelBase: Float,
    private val maxDriveAngle: Float,
    private val maxSpeedRadsPerSec: Float,
    private val distToSpeedConv: Float,
    startPose: RobotPose,
    override val maxDesiredPlanRot: Float
) : RobotPilot {
    override val maxDesiredPlanDist: Float
        get() = maxSpeedRadsPerSec * wheelRadius
    override val poses: PilotPoses
        get() = synchronized(pilotPosesLock) { pilotPoses }
    private val pilotPosesLock = Any()
    private var pilotPoses = RealPilotPoses(startPose)
    private var prevInfo: RobotInfo? = null

    init {
        robotComm.subscribeToRobotInfo { info ->
            val pose = synchronized(pilotPosesLock) {
                pilotPoses.odoPose
            }
            val lastTravelAngle = prevInfo?.travelAngle ?: info.travelAngle
            prevInfo = info
            val distance = (info.travelAngle - lastTravelAngle) * wheelRadius
            val turn = distance * FloatMath.tan(info.steerAngle) / wheelBase
            val moved = rotate(turn, distance, pose.heading)
            synchronized(pilotPosesLock) {
                pilotPoses = RealPilotPoses(RobotPose(0, 0f, pose.x + moved.deltaX, pose.y + moved.deltaY, pose.heading + turn))
            }
        }
    }

    override fun execLocalPlan(plan: LocalPlan) {
        val driveSpeed = Math.min(plan.distance * distToSpeedConv, maxSpeedRadsPerSec)
        val driveAngle = FloatMath.atan2(wheelBase * plan.angle, plan.distance).coerceIn(-maxDriveAngle, maxDriveAngle)
        robotComm.driveAtAngle(driveAngle, driveSpeed)
    }
}

class RealSpinner(private val robotCommsManager: RobotComm) : Spinnable {
    private val isSpinning = AtomicBoolean(false)
    private val isTurningClockwise = AtomicBoolean(false)
    override val spinning: Boolean
        get() = isSpinning.get()
    override val turningClockwise: Boolean
        get() = isTurningClockwise.get()

    init {
        robotCommsManager.subscribeToRobotInfo { info ->
            isSpinning.set(info.sensorSpinning)
        }
    }

    override fun spin() {
        robotCommsManager.spinSensor()
    }
}

class RealSensor(
    sensorCommsManager: DistSensorComm,
    robotCommsManager: RobotComm,
    private val getHeading: () -> Float
) : Kaly2Sensor {
    private val distLock = Any()
    private var dist: Float = 0f
    @Volatile private var sensorAngle = 0f

    init {
        sensorCommsManager.subscribeToDistSensorInfo { distIn ->
            synchronized(distLock) {
                dist = distIn
            }
        }
        robotCommsManager.subscribeToRobotInfo { info -> sensorAngle = info.sensorAngle }
    }

    override fun fetchSample(sample: FloatArray, offset: Int) {
        sample[offset] = synchronized(distLock) {
            dist
        }
        sample[offset + 1] = getHeading() + sensorAngle
    }
}
