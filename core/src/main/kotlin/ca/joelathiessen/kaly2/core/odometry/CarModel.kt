package ca.joelathiessen.kaly2.core.odometry

import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.Matrix2
import ca.joelathiessen.util.Vector2
import lejos.robotics.navigation.Pose

class CarModel : MotionModel {
    private val ANGLE_ERROR = 0.01f
    private val DIST_ERROR = 0.5f

    override fun noiseCovariance(startReadPose: RobotPose, endReadPose: RobotPose): Matrix2 {
        val moved = startReadPose.location != endReadPose.location || startReadPose.heading != endReadPose.heading
        return if (moved) Matrix2.diagonal(ANGLE_ERROR * ANGLE_ERROR, DIST_ERROR * DIST_ERROR) else Matrix2.ZERO
    }

    private fun moveAngle(inputPose: Pose, startReadPose: RobotPose, endReadPose: RobotPose, noise: Vector2): Float {
        val robotMoveAngle = FloatMath.toRadians(startReadPose.angleTo(endReadPose.location))
        val dMoveAngStartPoseHead = robotMoveAngle - startReadPose.heading

        return (inputPose.heading + dMoveAngStartPoseHead) + noise.x
    }

    override fun move(inputPose: Pose, startReadPose: RobotPose, endReadPose: RobotPose, noise: Vector2): Pose {
        val moveAngle = moveAngle(inputPose, startReadPose, endReadPose, noise)
        val moveDist = startReadPose.distanceTo(endReadPose.location) + noise.y

        val deltaX = FloatMath.cos(moveAngle) * moveDist
        val deltaY = FloatMath.sin(moveAngle) * moveDist
        val dHeading = endReadPose.heading - startReadPose.heading + noise.x

        return Pose((inputPose.x + deltaX), (inputPose.y + deltaY), (inputPose.heading + dHeading))
    }

    override fun makeJacobian(inputPose: Pose, startReadPose: RobotPose, endReadPose: RobotPose, noise: Vector2): Matrix2 {
        val moveAngle = moveAngle(inputPose, startReadPose, endReadPose, noise)
        val moveDist = startReadPose.distanceTo(endReadPose.location) + noise.y

        val cos = FloatMath.cos(moveAngle)
        val sin = FloatMath.sin(moveAngle)
        return Matrix2(-sin * moveDist, cos, cos * moveDist, sin)
    }
}
