package ca.joelathiessen.kaly2.core.subconscious

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.util.itractor.ItrActorMsg

/** Where SLAM thinks the robot was when its odometry said odoPose. */
class SlamPoseMsg(val slamPose: RobotPose, val odoPose: RobotPose) : ItrActorMsg()
