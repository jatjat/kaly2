package ca.joelathiessen.kaly2.core.tests.pc.unit.slam

import ca.joelathiessen.kaly2.core.featuredetector.Feature
import ca.joelathiessen.kaly2.core.odometry.CarModel
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.slam.DataAssociator
import ca.joelathiessen.kaly2.core.slam.FastSLAM
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.slam.NNDataAssociator
import ca.joelathiessen.kaly2.core.slam.landmarks.AssociatableLandmarks
import ca.joelathiessen.kaly2.core.slam.landmarks.Landmark
import com.nhaarman.mockito_kotlin.any
import com.nhaarman.mockito_kotlin.mock
import com.nhaarman.mockito_kotlin.whenever
import lejos.robotics.geometry.Point
import lejos.robotics.navigation.Pose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FastSLAMTest {
    private val robot = RobotPose(0, 0f, 10f, 20f, 0f)

    private class WatchingAssociator : DataAssociator {
        private val associator = NNDataAssociator(10f)
        var landmark: Landmark? = null

        override fun associate(pose: Pose, features: List<Feature>, landmarks: AssociatableLandmarks): Map<Feature, Landmark?> {
            landmark = landmarks.getNearestNeighbor(Point(0f, 0f))
            return associator.associate(pose, features, landmarks)
        }
    }

    private fun landmarkSeenAt(places: List<Pair<Float, Float>>): Landmark {
        val standingStill = mock<CarModel>()
        whenever(standingStill.moveRandom(any(), any(), any())).thenAnswer { it.arguments[0] }
        val associator = WatchingAssociator()
        val slam = FastSLAM(robot, standingStill, associator, FastUnbiasedResampler(), 1, 1f, 0.01f, 0.2f)
        for ((x, y) in places) {
            val deltaX = (x - robot.x).toDouble()
            val deltaY = (y - robot.y).toDouble()
            val feature = Feature(robot.x, robot.y, Math.hypot(deltaX, deltaY).toFloat(),
                    Math.atan2(deltaY, deltaX).toFloat(), stdDev = 0.1f)
            slam.addTimeStep(listOf(feature), robot)
        }
        slam.addTimeStep(emptyList(), robot)
        return associator.landmark!!
    }

    private fun error(landmark: Landmark, x: Float, y: Float) = Math.hypot((landmark.x - x).toDouble(), (landmark.y - y).toDouble())

    private val around = (0 until 12).map {
        val angle = 0.1 + it * Math.PI / 6
        Pair(robot.x + (100 * Math.cos(angle)).toFloat(), robot.y + (100 * Math.sin(angle)).toFloat())
    }

    @Test
    fun movesALandmarkTowardWhereItIsSeen() {
        for ((x, y) in around) {
            for ((offX, offY) in listOf(4f to 0f, 0f to 4f, -3f to 3f)) {
                val before = Math.hypot(offX.toDouble(), offY.toDouble())

                val after = error(landmarkSeenAt(listOf(x + offX to y + offY, x to y)), x, y)

                assertTrue("At $x, $y the landmark went from $before off to $after", after < before)
            }
        }
    }

    @Test
    fun settlesWhereALandmarkKeepsBeingSeen() {
        for ((x, y) in around) {
            val landmark = landmarkSeenAt(listOf(x + 3f to y - 4f) + List(50) { x to y })

            assertEquals(0.0, error(landmark, x, y), 0.5)
        }
    }

    @Test
    fun matchesALandmarkSeenAcrossHalfATurn() {
        val landmark = landmarkSeenAt(listOf(-90f to 20.5f, -90f to 19.5f))

        assertEquals(0.0, error(landmark, -90f, 20f), 0.6)
    }
}
