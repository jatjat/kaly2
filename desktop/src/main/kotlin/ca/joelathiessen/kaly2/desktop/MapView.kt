package ca.joelathiessen.kaly2.desktop

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.subconscious.SimPilotPoses
import lejos.robotics.navigation.Pose
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.RenderingHints
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.util.EnumSet
import javax.imageio.ImageIO
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.Timer

class MapView : JComponent() {
    enum class Layer(val label: String) {
        FASTSLAM_PATH("FastSLAM Path"),
        ODOMETRIC_PATH("Odometric Path"),
        TRUE_PATH("True Path"),
        PARTICLES("Particles"),
        FEATURES("Features"),
        OBSTACLES("Obstacles Seen"),
        PLANNED_PATH("Planned Path"),
        ROOM("Room")
    }

    private class Trail(val layer: Layer, val color: Color, val poseOf: (RobotCoreActedResults) -> Pose?) {
        val poses = ArrayList<Pose>()
    }

    private val room = ImageIO.read(MapView::class.java.getResource("/images/squareFIlled.png"))
    private val walls = wallBounds()
    private val shown = EnumSet.allOf(Layer::class.java)
    private val trails = listOf(
        Trail(Layer.FASTSLAM_PATH, Color(0, 0, 255, 77)) { it.slamPose },
        Trail(Layer.ODOMETRIC_PATH, Color(255, 0, 0, 77)) { it.subconcResults.pilotPoses.odoPose },
        Trail(Layer.TRUE_PATH, Color(0, 128, 0, 77)) { (it.subconcResults.pilotPoses as? SimPilotPoses)?.realPose }
    )
    private var latest: RobotCoreActedResults? = null

    private data class Position(val scale: Double, val x: Double, val y: Double) {
        fun transform() = AffineTransform(scale, 0.0, 0.0, scale, x, y)
    }

    private var position = Position(1.0, 0.0, 0.0)
    private var movedByUser = false

    // Redrawing long paths is slow, so moving the map moves this picture of them until it stops
    private var trailImage: BufferedImage? = null
    private var trailPosition = position
    private var drawnPoses = 0
    private val redrawOnceStill = Timer(150) { redraw() }.apply { isRepeats = false }

    init {
        background = Color.WHITE
        preferredSize = Dimension(600, 600)
        zoomButton("+", 10, 2.0)
        zoomButton("\u2212", 44, 0.5)

        addComponentListener(object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) {
                if (!movedByUser) fitRoom()
            }
        })
        val mouse = object : MouseAdapter() {
            private var last = Point()

            override fun mousePressed(e: MouseEvent) {
                last = e.point
            }

            override fun mouseDragged(e: MouseEvent) {
                pan((e.x - last.x).toDouble(), (e.y - last.y).toDouble())
                last = e.point
            }

            override fun mouseWheelMoved(e: MouseWheelEvent) = zoom(Math.pow(1.1, -e.preciseWheelRotation), e.point)
        }
        addMouseListener(mouse)
        addMouseMotionListener(mouse)
        addMouseWheelListener(mouse)
    }

    fun isShown(layer: Layer) = layer in shown

    fun show(layer: Layer, isShown: Boolean) {
        if (isShown) shown.add(layer) else shown.remove(layer)
        redraw()
    }

    fun addStep(results: RobotCoreActedResults) {
        latest = results
        trails.forEach { trail -> trail.poseOf(results)?.let { trail.poses.add(it) } }
        repaint()
    }

    fun clear() {
        latest = null
        trails.forEach { it.poses.clear() }
        redraw()
    }

    fun fitRoom() {
        val scale = 0.95 * Math.min(width / walls.width, height / walls.height)
        position = Position(scale, width / 2 - walls.centerX * scale, height / 2 - walls.centerY * scale)
        redraw()
    }

    private fun wallBounds(): Rectangle2D.Double {
        val black = (0 until room.width).flatMap { x -> (0 until room.height).map { y -> Point(x, y) } }
            .filter { room.getRGB(it.x, it.y) == Color.BLACK.rgb }
        val left = black.map { it.x }.minOrNull()!!.toDouble()
        val top = black.map { it.y }.minOrNull()!!.toDouble()
        return Rectangle2D.Double(left, top, black.map { it.x }.maxOrNull()!! - left, black.map { it.y }.maxOrNull()!! - top)
    }

    fun pan(x: Double, y: Double) {
        moveTo(Position(position.scale, position.x + x, position.y + y))
    }

    fun zoom(factor: Double, around: Point) {
        val scale = (position.scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val change = scale / position.scale
        moveTo(Position(scale, around.x - (around.x - position.x) * change, around.y - (around.y - position.y) * change))
    }

    private fun moveTo(newPosition: Position) {
        movedByUser = true
        position = newPosition
        redrawOnceStill.restart()
        repaint()
    }

    fun toWorld(point: Point): Point2D = position.transform().inverseTransform(point, null)

    private fun zoomButton(label: String, top: Int, factor: Double) {
        add(JButton(label).apply {
            setBounds(10, top, 44, 32)
            isFocusable = false
            addActionListener { zoom(factor, Point(this@MapView.width / 2, this@MapView.height / 2)) }
        })
    }

    private fun redraw() {
        trailPosition = position
        drawnPoses = 0
        repaint()
    }

    override fun paintComponent(graphics: Graphics) {
        val view = graphics.create() as Graphics2D
        view.color = background
        view.fillRect(0, 0, width, height)
        view.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        val world = view.create() as Graphics2D
        world.transform(position.transform())
        if (Layer.ROOM in shown) world.drawImage(room, 0, 0, null)
        latest?.let { drawBelow(world, it) }
        drawTrails(view)
        latest?.let { drawAbove(world, it) }
        world.dispose()
        view.dispose()
    }

    private fun drawBelow(world: Graphics2D, results: RobotCoreActedResults) {
        if (Layer.OBSTACLES in shown) {
            world.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
            world.color = Color.ORANGE
            results.obstacles.forEach { world.fill(Rectangle2D.Float(it.x - 0.75f, it.y - 0.75f, 1.5f, 1.5f)) }
            world.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        }
        if (Layer.PLANNED_PATH in shown) {
            world.stroke = BasicStroke((1 / position.scale).toFloat())
            world.color = Color.LIGHT_GRAY
            results.globalPlannerPaths.forEach { path ->
                path.getLines().forEach { world.draw(Line2D.Float(it.x1, it.y1, it.x2, it.y2)) }
            }
            world.color = Color.MAGENTA
            results.maneuvers.zipWithNext().forEach { (from, to) -> world.draw(Line2D.Float(from.x, from.y, to.x, to.y)) }
            world.fill(dot(results.subconcResults.plan.endX, results.subconcResults.plan.endY, 3.0))
        }
    }

    private fun drawAbove(world: Graphics2D, results: RobotCoreActedResults) {
        if (Layer.FEATURES in shown) {
            world.color = Color.RED
            results.features.forEach { world.fill(dot(it.x, it.y, 3.0)) }
        }
        if (Layer.PARTICLES in shown) {
            world.color = Color(0x3388FF)
            results.particlePoses.forEach { world.fill(dot(it.x, it.y, 2.0)) }
        }
    }

    private fun dot(x: Float, y: Float, pixels: Double): Ellipse2D {
        val radius = pixels / position.scale
        return Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius)
    }

    private fun drawTrails(view: Graphics2D) {
        val pixelScale = view.transform.scaleX
        val imageWidth = Math.ceil(width * pixelScale).toInt()
        val imageHeight = Math.ceil(height * pixelScale).toInt()
        var image = trailImage
        if (image == null || image.width != imageWidth || image.height != imageHeight) {
            image = view.deviceConfiguration.createCompatibleImage(imageWidth, imageHeight, BufferedImage.TRANSLUCENT)
            trailImage = image
            trailPosition = position
            drawnPoses = 0
        }

        val trail = image!!.createGraphics()
        if (drawnPoses == 0) {
            trail.background = Color(0, 0, 0, 0)
            trail.clearRect(0, 0, imageWidth, imageHeight)
        }
        trail.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        trail.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        trail.scale(pixelScale, pixelScale)
        trail.transform(trailPosition.transform())
        trail.stroke = BasicStroke((4 / trailPosition.scale).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        trails.filter { it.layer in shown }.forEach {
            trail.color = it.color
            for (i in Math.max(1, drawnPoses) until it.poses.size) {
                val from = it.poses[i - 1]
                val to = it.poses[i]
                trail.draw(Line2D.Float(from.x, from.y, to.x, to.y))
            }
        }
        trail.dispose()
        drawnPoses = trails.first().poses.size

        val pixels = view.create() as Graphics2D
        pixels.transform(position.transform())
        pixels.transform(trailPosition.transform().createInverse())
        pixels.scale(1 / pixelScale, 1 / pixelScale)
        pixels.drawImage(image, 0, 0, null)
        pixels.dispose()
    }

    companion object {
        const val MIN_SCALE = 0.25
        const val MAX_SCALE = 40.0
    }
}
