package ca.joelathiessen.kaly2.core.planner

import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.RobotPose

interface GlobalPlanner {
    fun planFrom(startPose: RobotPose, obstacles: MapTree)
    fun planTo(endPose: RobotPose)
    fun iterate(): List<PathSegmentInfo>
    fun getManeuvers(): List<RobotPose>
}
