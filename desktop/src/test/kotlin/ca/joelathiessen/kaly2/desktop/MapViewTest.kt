package ca.joelathiessen.kaly2.desktop

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.LocalPlan
import ca.joelathiessen.kaly2.core.subconscious.SimPilotPoses
import ca.joelathiessen.kaly2.core.subconscious.SubconsciousActedResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.awt.Point
import java.awt.image.BufferedImage

class MapViewTest {
    private val SIZE = 800
    private val WHITE = 0xFFFFFF

    private fun pose(x: Float, y: Float) = RobotPose(0, 0f, x, y, 0f)

    private fun step(x: Float) = RobotCoreActedResults(0, emptyList(), emptyList(), pose(x, 100f), emptyList(), emptyList(),
        SubconsciousActedResults(ArrayList(), SimPilotPoses(pose(x, 200f), pose(x, 300f)), LocalPlan(0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        emptyList(), 0)

    private fun map() = MapView().apply {
        setSize(SIZE, SIZE)
        fitRoom()
        show(MapView.Layer.ROOM, false)
    }

    private fun MapView.draw(): BufferedImage {
        val image = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        paint(graphics)
        graphics.dispose()
        return image
    }

    private fun BufferedImage.colorAt(map: MapView, x: Double, y: Double): Int {
        val zero = map.toWorld(Point(0, 0))
        val one = map.toWorld(Point(1, 1))
        return getRGB(((x - zero.x) / (one.x - zero.x)).toInt(), ((y - zero.y) / (one.y - zero.y)).toInt()) and WHITE
    }

    @Test
    fun drawsEachPathAsTheRobotDrives() {
        val map = map()
        map.addStep(step(100f))
        map.draw()
        map.addStep(step(150f))
        val image = map.draw()

        listOf(100.0, 200.0, 300.0).forEach { assertNotEquals("the path at $it", WHITE, image.colorAt(map, 125.0, it)) }
        assertEquals("beside the paths", WHITE, image.colorAt(map, 125.0, 150.0))
    }

    @Test
    fun hidesALayerAndShowsAllOfItAgain() {
        val map = map()
        map.addStep(step(100f))
        map.addStep(step(150f))

        map.show(MapView.Layer.TRUE_PATH, false)
        assertEquals(WHITE, map.draw().colorAt(map, 125.0, 200.0))
        map.show(MapView.Layer.TRUE_PATH, true)
        assertNotEquals(WHITE, map.draw().colorAt(map, 125.0, 200.0))
    }

    @Test
    fun resetClearsThePaths() {
        val map = map()
        map.addStep(step(100f))
        map.addStep(step(150f))
        map.draw()

        map.clear()

        assertEquals(WHITE, map.draw().colorAt(map, 125.0, 100.0))
    }

    @Test
    fun pathsMoveWithTheMapAndKeepGrowing() {
        val map = map()
        map.addStep(step(100f))
        map.addStep(step(150f))
        map.draw()

        map.pan(-60.0, 30.0)
        map.zoom(1.5, Point(300, 300))
        map.addStep(step(200f))
        val image = map.draw()

        listOf(125.0, 175.0).forEach { assertNotEquals("the path at $it", WHITE, image.colorAt(map, it, 200.0)) }
        assertEquals("beside the path", WHITE, image.colorAt(map, 125.0, 150.0))
    }

    @Test
    fun zoomingKeepsThePlaceUnderTheMouse() {
        val map = map()
        val mouse = Point(200, 300)
        val before = map.toWorld(mouse)

        map.zoom(3.0, mouse)
        map.pan(40.0, -20.0)

        val after = map.toWorld(Point(240, 280))
        assertEquals(before.x, after.x, 0.001)
        assertEquals(before.y, after.y, 0.001)
    }
}
