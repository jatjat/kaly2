package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.RobotActors
import ca.joelathiessen.kaly2.core.RobotCoreActed
import ca.joelathiessen.kaly2.core.ThreadedRunner
import ca.joelathiessen.kaly2.core.featuredetector.SplitAndMerge
import ca.joelathiessen.kaly2.core.map.GlobalMap
import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.AccurateSlamOdometry
import ca.joelathiessen.kaly2.core.odometry.CarModel
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.planner.GlobalPathPlanner
import ca.joelathiessen.kaly2.core.planner.linear.LinearPathSegmentRootFactory
import ca.joelathiessen.kaly2.core.ev3.DistSensorComm
import ca.joelathiessen.kaly2.core.ev3.RobotComm
import ca.joelathiessen.kaly2.core.ev3.RobotInfo
import ca.joelathiessen.kaly2.core.ev3.SerialConnectionCreator
import ca.joelathiessen.kaly2.core.ev3.TextMessenger
import ca.joelathiessen.kaly2.core.recording.RecordedChannel
import ca.joelathiessen.kaly2.core.recording.RecordedRobot
import ca.joelathiessen.kaly2.core.recording.ReplayedChannel
import ca.joelathiessen.kaly2.core.recording.Replayer
import ca.joelathiessen.kaly2.core.slam.FastSLAM
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.slam.NNDataAssociator
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import ca.joelathiessen.kaly2.core.subconscious.LocalPlanner
import ca.joelathiessen.kaly2.core.subconscious.PilotPoses
import ca.joelathiessen.kaly2.core.subconscious.RealPilotPoses
import ca.joelathiessen.kaly2.core.subconscious.RobotPilot
import ca.joelathiessen.kaly2.core.subconscious.SubconsciousActed
import ca.joelathiessen.kaly2.core.subconscious.sensor.Kaly2Sensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.Spinnable
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.rotate
import org.joda.time.DateTime
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean

class RealRobotSessionFactory(
    private val wheelRadius: Float,
    private val wheelBase: Float,
    private val maxDriveAngle: Float,
    private val maxSpeedRadsPerSec: Float,
    private val robotSize: Float,
    private val maxRot: Float,
    private val distToSpeedConv: Float,
    private val defaultNumParticles: Int,
    private val defaultDistVariance: Float,
    private val defaultAngVariance: Float,
    private val defaultIdentityVariance: Float,
    private val lineThreshold: Float,
    private val checkWithinAngle: Float,
    private val maxRatio: Float,
    private val localPlannerRotStep: Float,
    private val localPlannerDistStep: Float,
    private val localPlannerGridStep: Float,
    private val localPlannerGridSize: Float,
    private val obstacleSize: Float,
    private val globalPlannerSearchDist: Float,
    private val globalPlannerStepDist: Float,
    private val globalPlannerItrs: Int,
    private val mapRemoveInvalidObsInterval: Int,
    private val minSubcMeasTime: Long,
    private val sampleWaitTime: Long,
    private val nnAsocThreshold: Float,
    private val persistentStorage: PersistentStorage,
    private val robotSerialCreator: SerialConnectionCreator,
    private val sensorSerialCreator: SerialConnectionCreator
) : RobotSessionFactory {
    private val ROBOT_NAME = "realRobot"
    private val MAP_NAME = "defaultMap"
    private val initalGoalPose = RobotPose(0L, 0f, 0f, 0f, 0f)
    private val startPose = initalGoalPose

    override fun makeRobotSession(sid: Long?, sessionStoppedWithNoSubscribersHandler: (stopSid: Long) -> Unit): RobotSessionFactoryResult {
        val currentDate = DateTime()
        val sessionSeed = Random().nextLong()

        val robotStorage = persistentStorage.getOrMakeRobotStorage(sid, ROBOT_NAME, true, MAP_NAME, currentDate, sessionSeed)

        if (robotStorage == null) {
            if (sid != null) {
                val serverAddress = persistentStorage.getServerAddress(sid)
                if (serverAddress != null) {
                    return RobotSessionFactoryResult.RemoteRobotSessionAddress(serverAddress)
                }
            }
            return RobotSessionFactoryResult.RobotSessionCreationError()
        } else {
            println("Robot ${robotStorage.sid} has seed $sessionSeed")
            val parts = Parts(sessionSeed)

            val robotTextMessenger = TextMessenger(robotSerialCreator)
            val robotComm = RobotComm(robotTextMessenger)

            val realPilot = RealPilot(robotComm, wheelRadius, wheelBase, maxDriveAngle, maxSpeedRadsPerSec, distToSpeedConv, startPose, maxRot)
            val realSpinner = RealSpinner(robotComm)

            val sensorMessenger = TextMessenger(sensorSerialCreator)
            val sensorComm = DistSensorComm(sensorMessenger)
            val realSensor = RealSensor(sensorComm, robotComm, { realPilot.poses.odoPose.heading })

            return RobotSessionFactoryResult.LocalRobotSession(RobotSession(robotStorage.sid,
                    sessionStoppedWithNoSubscribersHandler, startPose, initalGoalPose, realPilot, realSpinner,
                    realSensor, parts.featureDetector, minSubcMeasTime, sampleWaitTime, parts.map, robotStorage, parts.slam,
                    parts.localPlanner, parts.globalPathPlanner,
                    makeRunner = { subConsc, robotCore, planner ->
                        ThreadedRunner(RobotActors(subConsc, robotCore, planner) { RecordedChannel(it, robotStorage) })
                    }))
        }
    }

    fun makeReplayer(sid: Long): Replayer {
        val robotStorage = requireNotNull(persistentStorage.getRobotStorage(sid)) { "Robot $sid isn't saved, or is still running" }
        val parts = Parts(robotStorage.getSessionHistory().seed)
        val steps = robotStorage.getIterations(0, Long.MAX_VALUE).sortedBy { it.itrNum }
        val robot = RecordedRobot(steps, maxRot, maxSpeedRadsPerSec * wheelRadius)
        val subconscious = SubconsciousActed(robot, AccurateSlamOdometry(startPose), parts.localPlanner, robot, robot, ArrayList(), 0, 0)
        val robotCore = RobotCoreActed(initalGoalPose, parts.slam, parts.featureDetector, parts.map, null)
        val actors = RobotActors(subconscious, robotCore, parts.globalPathPlanner) { ReplayedChannel(robotStorage.getTurns(it)) }
        robotStorage.getSettings().forEach { actors.robotCoreInput.addMsg(it) }
        robotStorage.releaseSessionHistory()
        return Replayer(actors, robot, steps)
    }

    private inner class Parts(seed: Long) {
        private val seeds = Random(seed)

        val featureDetector = SplitAndMerge(lineThreshold, checkWithinAngle, maxRatio)
        val slam = FastSLAM(startPose, CarModel(seeds.nextLong()), NNDataAssociator(nnAsocThreshold),
                FastUnbiasedResampler(seeds.nextLong()), defaultNumParticles, defaultDistVariance, defaultAngVariance, defaultIdentityVariance)
        val localPlanner = LocalPlanner(robotSize, localPlannerRotStep, localPlannerDistStep, localPlannerGridStep,
                localPlannerGridSize, obstacleSize)
        val globalPathPlanner = GlobalPathPlanner(LinearPathSegmentRootFactory(), MapTree(), obstacleSize, globalPlannerSearchDist,
                globalPlannerStepDist, startPose, initalGoalPose, globalPlannerItrs, seeds.nextLong())
        val map = GlobalMap(obstacleSize, obstacleSize, mapRemoveInvalidObsInterval)
    }
}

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
