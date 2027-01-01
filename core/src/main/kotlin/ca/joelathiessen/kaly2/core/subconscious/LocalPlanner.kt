package ca.joelathiessen.kaly2.core.subconscious

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.Rotation
import ca.joelathiessen.util.array2d
import java.util.ArrayList

data class LocalPlan(
    val angle: Float,
    val distance: Float,
    val startX: Float,
    val startY: Float,
    val startAngle: Float,
    val endX: Float,
    val endY: Float
)

class LocalPlanner(
    val robotSize: Float,
    val rotStep: Float,
    val distStep: Float,
    val gridStep: Float,
    val gridSize: Float,
    val staticObstacleSize: Float
) {
    private val halfGridSize = gridSize / 2
    private val numSteps = (gridSize / gridStep).toInt()

    private data class GridPoint(val x: Float, val y: Float)

    fun makePlan(
        staticObstacles: List<Measurement>,
        startPose: RobotPose,
        maxRot: Float,
        maxDist: Float,
        desiredPath: List<RobotPose>
    ): LocalPlan {
        val searchGrid = array2d<ArrayList<GridPoint>?>(numSteps, numSteps, { null })
        val checkDist = robotSize + staticObstacleSize

        // fill the search grid with obstacles:
        staticObstacles.forEach {
            val xHalfGrid = it.x + halfGridSize - startPose.x
            val yHalfGrid = it.y + halfGridSize - startPose.y

            val xStartOffset = ((xHalfGrid - checkDist) / gridStep).toInt()
            val xStart = Math.max(xStartOffset, 0)
            val xEndOffset = ((xHalfGrid + checkDist) / gridStep).toInt()
            val xEnd = Math.min(xEndOffset, numSteps - 1)

            val yStartOffset = ((yHalfGrid - checkDist) / gridStep).toInt()
            val yStart = Math.max(yStartOffset, 0)
            val yEndOffset = ((yHalfGrid + checkDist) / gridStep).toInt()
            val yEnd = Math.min(yEndOffset, numSteps - 1)

            for (x in xStart..xEnd) {
                for (y in yStart..yEnd) {
                    val container = searchGrid[x][y] ?: ArrayList<GridPoint>().also { made -> searchGrid[x][y] = made }
                    container.add(GridPoint(it.x, it.y))
                }
            }
        }

        val clearance = Math.min(checkDist, distToNearestObstacle(startPose, searchGrid))

        // find the cheapest non-colliding path:
        val heading = startPose.heading
        var curRot = -1 * maxRot
        var minCost = Float.MAX_VALUE
        var bestRot = 0.0f
        var bestDist = 0.0f
        var bestX = 0.0f
        var bestY = 0.0f
        while (curRot < maxRot) {
            val rotation = Rotation(curRot, heading)
            val headingCost = getHeadingCost(heading + curRot, desiredPath)
            var curDist = 0.0f
            var collided = false
            while (curDist < maxDist && collided == false) {

                val result = rotation.drive(curDist)

                val x = startPose.x + result.deltaX
                val y = startPose.y + result.deltaY
                collided = checkObstacles(startPose, searchGrid, x, y, clearance)
                if (!collided) {
                    val cost = getCost(x, y, headingCost, desiredPath)
                    if (cost < minCost) {
                        bestRot = curRot
                        bestDist = curDist
                        bestX = x
                        bestY = y
                        minCost = cost
                    }
                }
                curDist += distStep
            }
            curRot += rotStep
        }

        if (minCost < Float.MAX_VALUE) {
            return LocalPlan(bestRot, bestDist, startPose.x, startPose.y, startPose.heading, bestX, bestY)
        }
        return LocalPlan(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
    }

    private fun withinFast(one: Float, two: Float, epsilon: Float): Boolean {
        return FloatMath.abs(two - one) < epsilon
    }

    private fun distToNearestObstacle(startPose: RobotPose, searchGrid: Array<Array<ArrayList<GridPoint>?>>): Float {
        val center = (halfGridSize / gridStep).toInt()
        var nearest = Float.MAX_VALUE
        searchGrid[center][center]?.forEach {
            nearest = Math.min(nearest, Math.max(FloatMath.abs(it.x - startPose.x), FloatMath.abs(it.y - startPose.y)))
        }
        return nearest
    }

    private fun checkObstacles(
        startPose: RobotPose,
        searchGrid: Array<Array<ArrayList<GridPoint>?>>,
        x: Float,
        y: Float,
        clearance: Float
    ): Boolean {
        val gridX = ((x + halfGridSize - startPose.x) / gridStep).toInt()
        val gridY = ((y + halfGridSize - startPose.y) / gridStep).toInt()

        val container = searchGrid[gridX][gridY] ?: return false
        var found = false
        var count = 0
        while (found == false && count < container.size) {
            if (withinFast(container[count].x, x, clearance) && withinFast(container[count].y, y, clearance)) {
                found = true
            }
            count++
        }
        return found
    }

    // TODO: Calculate cost using more of desired path, efficiently
    private fun getCost(x: Float, y: Float, headingCost: Float, desiredPath: List<RobotPose>): Float {
        val pose = desiredPath.firstOrNull()
        if (pose != null) {
            val deltaXpos = pose.x - x
            val deltaYpos = pose.y - y
            return (deltaXpos * deltaXpos) + (deltaYpos * deltaYpos) + headingCost
        }
        return Float.MAX_VALUE
    }

    private fun getHeadingCost(heading: Float, desiredPath: List<RobotPose>): Float {
        val pose = desiredPath.firstOrNull() ?: return 0f
        val deltaHeading = Math.IEEEremainder((pose.heading - heading).toDouble(), 2 * Math.PI).toFloat()
        return FloatMath.abs(deltaHeading)
    }
}