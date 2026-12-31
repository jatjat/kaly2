package ca.joelathiessen.kaly2.core.measurement

import ca.joelathiessen.util.FloatMath
import lejos.robotics.navigation.Pose

class Measurement(
    val distance: Float,
    val odoAngle: Float,
    val probPose: Pose,
    val odoPose: Pose,
    val time: Long,
    val probAngle: Float = odoAngle
) {
    val deltaX = FloatMath.cos(probAngle) * distance
    val deltaY = FloatMath.sin(probAngle) * distance
    val x = probPose.x + deltaX
    val y = probPose.y + deltaY
}
