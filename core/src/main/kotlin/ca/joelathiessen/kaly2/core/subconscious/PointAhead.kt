package ca.joelathiessen.kaly2.core.subconscious

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.distance

fun pointAhead(path: List<RobotPose>, pose: RobotPose, lookahead: Float): RobotPose? {
    if (path.size < 2) {
        return path.firstOrNull()
    }

    var nearestDist = Float.MAX_VALUE
    var segment = 0
    var along = 0f
    for (i in 0 until path.size - 1) {
        val deltaX = path[i + 1].x - path[i].x
        val deltaY = path[i + 1].y - path[i].y
        val lengthSq = (deltaX * deltaX) + (deltaY * deltaY)
        val projected = ((pose.x - path[i].x) * deltaX) + ((pose.y - path[i].y) * deltaY)
        val part = if (lengthSq > 0f) Math.max(0f, Math.min(1f, projected / lengthSq)) else 0f
        val dist = distance(path[i].x + part * deltaX, pose.x, path[i].y + part * deltaY, pose.y)
        if (dist < nearestDist) {
            nearestDist = dist
            segment = i
            along = part * FloatMath.sqrt(lengthSq)
        }
    }

    var remaining = along + lookahead
    for (i in segment until path.size - 1) {
        val from = path[i]
        val to = path[i + 1]
        val length = distance(from.x, to.x, from.y, to.y)
        if (remaining <= length && length > 0f) {
            val part = remaining / length
            return RobotPose(to.time, to.rotRate, from.x + part * (to.x - from.x), from.y + part * (to.y - from.y), to.heading)
        }
        remaining -= length
    }
    return path.last()
}
