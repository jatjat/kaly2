package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.RobotActors
import ca.joelathiessen.kaly2.core.TurnsRunner
import ca.joelathiessen.kaly2.core.featuredetector.SplitAndMerge
import ca.joelathiessen.kaly2.core.map.GlobalMap
import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.CarModel
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.planner.GlobalPathPlanner
import ca.joelathiessen.kaly2.core.planner.linear.LinearPathSegmentRootFactory
import ca.joelathiessen.kaly2.core.slam.FastSLAM
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.slam.NNDataAssociator
import ca.joelathiessen.kaly2.core.subconscious.LocalPlanner
import ca.joelathiessen.kaly2.core.subconscious.SimulatedPilot
import ca.joelathiessen.kaly2.core.subconscious.sensor.SimSensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.SimSpinner
import ca.joelathiessen.util.array2d
import ca.joelathiessen.util.image.AndroidJVMImage
import ca.joelathiessen.util.image.Color
import ca.joelathiessen.util.itractor.ItrActorChannel
import lejos.robotics.geometry.Point
import org.joda.time.DateTime
import java.util.Collections
import java.util.Random
import ca.joelathiessen.kaly2.core.planner.LapGoals

class SimRobotSessionFactory(
    private val odoAngStdDev: Float,
    private val odoDistStdDev: Float,
    private val stepDist: Float,
    private val maxRot: Float,
    private val maxSpeed: Float,
    private val sensorStartAng: Float,
    private val sensorEndAng: Float,
    private val sensorAngIncr: Float,
    private val defaultNumParticles: Int,
    private val defaultDistVariance: Float,
    private val defaultAngVariance: Float,
    private val defaultIdentiryVariance: Float,
    private val mapImage: AndroidJVMImage,
    private val maxSensorRange: Float,
    private val sensorDistStdDev: Float,
    private val sensorAngStdDev: Float,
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
    private val lapPoints: List<RobotPose>,
    private val lapReachedDist: Float,
    private val pathLookahead: Float?,
    private val startPose: RobotPose? = null,
    private val seed: Long? = null
) : RobotSessionFactory {
    private val ROBOT_NAME = "simRobot"
    private val MAP_NAME = "defaultMap"

    override fun makeRobotSession(sid: Long?, sessionStoppedWithNoSubscribersHandler: (stopSid: Long) -> Unit): RobotSessionFactoryResult {
        val currentDate = DateTime()
        val sessionSeed = seed ?: Random().nextLong()

        val robotStorage = persistentStorage.getOrMakeRobotStorage(sid, ROBOT_NAME, false, MAP_NAME, currentDate, sessionSeed)

        if (robotStorage == null) {
            if (sid != null) {
                val serverAddress = persistentStorage.getServerAddress(sid)
                if (serverAddress != null) {
                    return RobotSessionFactoryResult.RemoteRobotSessionAddress(serverAddress)
                }
            }
            return RobotSessionFactoryResult.RobotSessionCreationError()
        } else {
            val initalGoalPose = RobotPose(0L, 0f, 0f, 0f, 0f)

            println("Robot ${robotStorage.sid} has seed $sessionSeed")
            val seeds = Random(sessionSeed)

            val mapData = extractDataFromMapImage(mapImage)
            // The start can be set instead of coming from the map image's red pixel
            val start = startPose ?: mapData.startPose

            val obstacles = MapTree()
            mapData.obstaclePoints.forEach { obstacles.add(it) }

            val simPilot = SimulatedPilot(odoAngStdDev, odoDistStdDev, stepDist, start, maxRot, maxSpeed, seeds.nextLong())
            val simSpinner = SimSpinner(sensorStartAng, sensorEndAng, sensorAngIncr)
            val simSensor = SimSensor(mapData.obstacleGrid, mapImage.width, mapImage.height,
                    maxSensorRange, sensorDistStdDev, sensorAngStdDev, simSpinner, simPilot, seeds.nextLong())

            val featureDetector = SplitAndMerge(lineThreshold, checkWithinAngle, maxRatio)

            val motionModel = CarModel(seeds.nextLong())
            val dataAssoc = NNDataAssociator(nnAsocThreshold)
            val partResamp = FastUnbiasedResampler(seeds.nextLong())

            val slam = FastSLAM(start, motionModel, dataAssoc, partResamp, defaultNumParticles,
                    defaultDistVariance, defaultAngVariance, defaultIdentiryVariance)

            val localPlanner = LocalPlanner(0f, localPlannerRotStep, localPlannerDistStep, localPlannerGridStep,
                    localPlannerGridSize, obstacleSize)

            val factory = LinearPathSegmentRootFactory()
            val globalPathPlanner = GlobalPathPlanner(factory, obstacles, obstacleSize, globalPlannerSearchDist, globalPlannerStepDist,
                    start, initalGoalPose, globalPlannerItrs, seeds.nextLong())

            val map = GlobalMap(obstacleSize, obstacleSize, mapRemoveInvalidObsInterval)

            return RobotSessionFactoryResult.LocalRobotSession(RobotSession(robotStorage.sid,
                    sessionStoppedWithNoSubscribersHandler, start, initalGoalPose, simPilot, simSpinner,
                    simSensor, featureDetector, 0, sampleWaitTime, map, robotStorage, slam, localPlanner, globalPathPlanner,
                    LapGoals(lapPoints, lapReachedDist), pathLookahead,
                    { subConsc, robotCore, planner -> TurnsRunner(RobotActors(subConsc, robotCore, planner) { ItrActorChannel() }, minSubcMeasTime) }))
        }
    }

    private data class MapImageData(
        val startPose: RobotPose,
        val goalPose: RobotPose,
        val obstaclePoints: ArrayList<Point>,
        val obstacleGrid: Array<Array<Point?>>
    )
    private fun extractDataFromMapImage(mapImage: AndroidJVMImage): MapImageData {
        var x = mapImage.width / 2f
        var y = mapImage.height / 2f
        var xEnd = mapImage.width / 2f
        var yEnd = mapImage.height / 2f

        val obsGrid = array2d<Point?>(mapImage.width, mapImage.height, { null })
        val points = ArrayList<Point>()
        for (xInc in 0 until mapImage.width) {
            for (yInc in 0 until mapImage.height) {
                if (mapImage.getColor(xInc, yInc) == Color.BLACK) {
                    points.add(Point(xInc.toFloat(), yInc.toFloat()))
                    obsGrid[xInc][yInc] = Point(xInc.toFloat(), yInc.toFloat())
                } else if (mapImage.getColor(xInc, yInc) == Color.RED) {
                    x = xInc.toFloat()
                    y = yInc.toFloat()
                } else if (mapImage.getColor(xInc, yInc) == Color.GREEN) {
                    xEnd = xInc.toFloat()
                    yEnd = yInc.toFloat()
                }
            }
        }
        val startPose = RobotPose(0, 0f, x, y, 0f)
        val goalPose = RobotPose(0, 0f, xEnd, yEnd, 0f)

        Collections.shuffle(points, Random(0))

        return MapImageData(startPose, goalPose, points, obsGrid)
    }
}