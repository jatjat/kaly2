package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.RobotActors
import ca.joelathiessen.kaly2.core.RobotCoreActed
import ca.joelathiessen.kaly2.core.recording.ThreadedRunner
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
import ca.joelathiessen.kaly2.core.ev3.RealPilot
import ca.joelathiessen.kaly2.core.ev3.RealSensor
import ca.joelathiessen.kaly2.core.ev3.RealSpinner
import ca.joelathiessen.kaly2.core.ev3.RobotComm
import ca.joelathiessen.kaly2.core.ev3.SerialConnectionCreator
import ca.joelathiessen.kaly2.core.ev3.TextMessenger
import ca.joelathiessen.kaly2.core.recording.RecordedChannel
import ca.joelathiessen.kaly2.core.recording.RecordedRobot
import ca.joelathiessen.kaly2.core.recording.ReplayedChannel
import ca.joelathiessen.kaly2.core.recording.Replayer
import ca.joelathiessen.kaly2.core.slam.FastSLAM
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.subconscious.LocalPlanner
import ca.joelathiessen.kaly2.core.subconscious.SubconsciousActed
import org.joda.time.DateTime
import java.util.Random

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
    private val maxSensorRange: Float,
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

            val subConsc = SubconsciousActed(realPilot, AccurateSlamOdometry(startPose), parts.localPlanner, realSensor, realSpinner,
                    ArrayList(), minSubcMeasTime, sampleWaitTime)
            val robotCore = RobotCoreActed(initalGoalPose, parts.slam, parts.featureDetector, parts.map, robotStorage)
            val runner = ThreadedRunner(RobotActors(subConsc, robotCore, parts.globalPathPlanner) { RecordedChannel(it, robotStorage) })

            return RobotSessionFactoryResult.LocalRobotSession(RobotSession(robotStorage.sid,
                    sessionStoppedWithNoSubscribersHandler, startPose, robotStorage, runner))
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
        val slam = FastSLAM(startPose, CarModel(), FastUnbiasedResampler(seeds.nextLong()),
                defaultNumParticles, defaultDistVariance, defaultAngVariance, maxSensorRange, seeds.nextLong())
        val localPlanner = LocalPlanner(robotSize, localPlannerRotStep, localPlannerDistStep, localPlannerGridStep,
                localPlannerGridSize, obstacleSize)
        val globalPathPlanner = GlobalPathPlanner(LinearPathSegmentRootFactory(), MapTree(), obstacleSize, globalPlannerSearchDist,
                globalPlannerStepDist, startPose, initalGoalPose, globalPlannerItrs, seeds.nextLong())
        val map = GlobalMap(obstacleSize, obstacleSize, mapRemoveInvalidObsInterval)
    }
}
