package ca.joelathiessen.kaly2.core.tests.pc.unit.slam

import ca.joelathiessen.kaly2.core.slam.landmarks.Landmark
import ca.joelathiessen.kaly2.core.slam.landmarks.LandmarksTree
import ca.joelathiessen.util.Matrix2
import lejos.robotics.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class LandmarksTreeTest {

    @Test
    fun findsEveryLandmarkNearby() {
        val random = Random(1)
        val landmarks = List(500) { Landmark(random.nextFloat() * 1000, random.nextFloat() * 1000, Matrix2.ZERO) }
        val tree = LandmarksTree().apply { landmarks.forEach { markForInsertOnCopy(it) } }.copy()

        for (maxDist in listOf(0f, 50f, 300f, 2000f)) {
            val point = Point(random.nextFloat() * 1000, random.nextFloat() * 1000)

            val expected = landmarks.filter { point.distance(Point(it.x, it.y)) <= maxDist }.toSet()
            assertEquals(expected, tree.getNearby(point, maxDist).toSet())
        }
    }
}
