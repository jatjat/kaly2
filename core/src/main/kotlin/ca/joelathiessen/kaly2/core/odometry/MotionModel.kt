package ca.joelathiessen.kaly2.core.odometry

import ca.joelathiessen.util.Matrix2
import ca.joelathiessen.util.Vector2
import lejos.robotics.navigation.Pose

interface MotionModel {

    fun noiseCovariance(startReadPose: RobotPose, endReadPose: RobotPose): Matrix2

    /**
     * Obtain, perturb, and then apply, a transformation that
     * describes the difference between two poses, to an input pose
     * @param inputPose
     * @param startReadPose
     * @param endReadPose
     * @param noise the perturbation's angle and distance
     * @return the transformed position
     */
    fun move(inputPose: Pose, startReadPose: RobotPose, endReadPose: RobotPose, noise: Vector2): Pose

    /**
     * The derivative of the transformed position with respect to the noise
     */
    fun makeJacobian(inputPose: Pose, startReadPose: RobotPose, endReadPose: RobotPose, noise: Vector2): Matrix2
}
