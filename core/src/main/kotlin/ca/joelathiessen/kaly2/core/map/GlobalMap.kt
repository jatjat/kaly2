package ca.joelathiessen.kaly2.core.map

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.distance
import lejos.robotics.geometry.Point
import java.util.ArrayList
import java.util.HashSet

class GlobalMap(private val stepDist: Float, private val obsSize: Float, private val removeInvalidObsInterval: Int) {
    var obstacleTree = MapTree()
        private set
    private var internalObstacleList = ArrayList<Point>()
    var obstacleList = ArrayList(internalObstacleList)
        get() { return ArrayList(internalObstacleList) }
        private set

    private var shouldRemove = HashSet<Point>()
    private var numCalled = 0

    fun incorporateMeasurements(measurements: List<Measurement>, improvedPose: RobotPose) {
        val mesObstacles = makeObstacles(improvedPose, measurements)
        return incorporateObstacles(mesObstacles, improvedPose)
    }

    private fun makeObstacles(improvedPose: RobotPose, measurements: List<Measurement>): List<Point> {
        return measurements.map {
            val improvedAngle = improvedPose.heading - it.probPose.heading + it.probAngle
            val improvedMesX = improvedPose.x + FloatMath.cos(improvedAngle) * it.distance
            val improvedMesY = improvedPose.y + FloatMath.sin(improvedAngle) * it.distance

            Point(improvedMesX, improvedMesY)
        }
    }

    private fun incorporateObstacles(newObstacles: List<Point>, improvedPose: RobotPose) {
        var newObsSize = 0
        val nearLastSpan = ArrayList<Point?>()
        // The map should have no obstacles between the sensor and the detected obstacle:
        newObstacles.forEach {
            addObstaclesUpToMes(improvedPose, it, obstacleTree, shouldRemove, nearLastSpan)
            newObsSize++
        }

        // It's expensive to recreate the obstacle tree:
        if (numCalled > 0 && numCalled % removeInvalidObsInterval == 0) {
            val nextObstacles = MapTree()
            val nextObstacleList = ArrayList<Point>()
            internalObstacleList.forEach {
                if (shouldRemove.contains(it) == false) {
                    nextObstacles.add(it)
                    nextObstacleList.add(it)
                }
            }
            newObstacles.forEach {
                nextObstacles.add(it)
                nextObstacleList.add(it)
            }

            obstacleTree = nextObstacles
            internalObstacleList = nextObstacleList
            shouldRemove = HashSet()
        } else {
            newObstacles.forEach {
                obstacleTree = obstacleTree.addAsCopy(it)
                internalObstacleList.add(it)
            }
        }
        numCalled++
    }

    private fun addObstaclesUpToMes(
        improvedPose: RobotPose,
        mesObs: Point,
        obstacles: MapTree,
        obstaclesUpToMes: HashSet<Point>,
        nearLastSpan: ArrayList<Point?>
    ) {
        val spanDeltaX = mesObs.x - improvedPose.x
        val spanDeltaY = mesObs.y - improvedPose.y
        val spanDist = distance(mesObs.x, improvedPose.x, mesObs.y, improvedPose.y)

        val stepT = stepDist / spanDist
        val endT = 1f - (obsSize / spanDist)
        var t = 0f
        var numSearches = 0
        while (t < endT) {
            val curX = improvedPose.x + (t * spanDeltaX)
            val curY = improvedPose.y + (t * spanDeltaY)

            // The measurement before this one was probably near the same obstacles
            if (numSearches == nearLastSpan.size) {
                nearLastSpan.add(null)
            }
            val nextObs = obstacles.addCloser(curX, curY, obsSize, obstaclesUpToMes, nearLastSpan[numSearches])
            nearLastSpan[numSearches++] = nextObs
            val maxDist = if (nextObs != null) distance(nextObs.x, curX, nextObs.y, curY) else 0f

            t += Math.max(stepT, maxDist / spanDist)
        }
    }
}