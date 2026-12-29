package ca.joelathiessen.kaly2.core.planner

import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.planner.linear.LinearPathSegment
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.distance
import java.util.PriorityQueue

class AStarPathPlanner(
    private var obstacles: MapTree,
    private val obsSize: Float,
    private val searchDist: Float,
    private val cellSize: Float,
    private var start: RobotPose,
    private var end: RobotPose
) : GlobalPlanner {
    private val cellClearance = obsSize + (cellSize * FloatMath.sqrt(0.5f))
    private var path: List<LinearPathSegment> = ArrayList()

    private data class Cell(val column: Int, val row: Int)
    private class Node(val cell: Cell, val x: Float, val y: Float, val cost: Float, val parent: Node?)

    override fun planFrom(startPose: RobotPose, obstacles: MapTree) {
        start = startPose
        this.obstacles = obstacles
    }

    override fun planTo(endPose: RobotPose) {
        end = endPose
    }

    override fun iterate(): List<PathSegmentInfo> = path

    override fun getManeuvers(): List<RobotPose> {
        val clearance = Math.min(obsSize, distToNearestObstacle(start.x, start.y))
        val root = LinearPathSegment(start.x, start.y, null, 0f)
        val straight = root.makeChild(end.x, end.y, obstacles, clearance)
        path = if (straight != null) listOf(root, straight) else simplify(root, search(), clearance)

        var angle = start.heading
        return path.map {
            val parent = it.parent
            if (parent != null) {
                angle = FloatMath.atan2(it.y - parent.y, it.x - parent.x)
            }
            RobotPose(0, 0f, it.x, it.y, angle)
        }
    }

    private fun search(): List<Node> {
        val maxCells = (searchDist / cellSize).toInt()
        val visited = HashSet<Cell>()
        val open = PriorityQueue<Node>(compareBy { it.cost + distToEnd(it) })
        var closest = Node(Cell(0, 0), start.x, start.y, 0f, null)
        open.add(closest)

        while (open.isNotEmpty() && distToEnd(closest) > cellSize) {
            val node = open.remove()
            if (visited.add(node.cell) && (node.parent == null || distToNearestObstacle(node.x, node.y) >= cellClearance)) {
                if (distToEnd(node) < distToEnd(closest)) {
                    closest = node
                }
                for (column in node.cell.column - 1..node.cell.column + 1) {
                    for (row in node.cell.row - 1..node.cell.row + 1) {
                        val cell = Cell(column, row)
                        if (Math.abs(column) <= maxCells && Math.abs(row) <= maxCells && cell !in visited) {
                            val x = start.x + (column * cellSize)
                            val y = start.y + (row * cellSize)
                            open.add(Node(cell, x, y, node.cost + distance(node.x, x, node.y, y), node))
                        }
                    }
                }
            }
        }
        return generateSequence(closest) { it.parent }.toList().reversed()
    }

    private fun simplify(root: LinearPathSegment, nodes: List<Node>, clearance: Float): List<LinearPathSegment> {
        val segments = arrayListOf(root)
        var next = 1
        while (next < nodes.size) {
            val (index, segment) = (nodes.size - 1 downTo next).asSequence().mapNotNull { index ->
                segments.last().makeChild(nodes[index].x, nodes[index].y, obstacles, clearance)?.let { index to it }
            }.firstOrNull() ?: return segments
            segments.add(segment)
            next = index + 1
        }
        segments.last().makeChild(end.x, end.y, obstacles, clearance)?.let { segments.add(it) }
        return segments
    }

    private fun distToEnd(node: Node) = distance(node.x, end.x, node.y, end.y)

    private fun distToNearestObstacle(x: Float, y: Float): Float {
        val nearest = obstacles.getNearestObstacles(x, y)
        return if (nearest.hasNext()) nearest.next().let { distance(it.x, x, it.y, y) } else Float.MAX_VALUE
    }
}
