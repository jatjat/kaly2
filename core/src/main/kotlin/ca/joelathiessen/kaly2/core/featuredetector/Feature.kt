package ca.joelathiessen.kaly2.core.featuredetector

import ca.joelathiessen.util.FloatMath

open class Feature(
    val sensorX: Float,
    val sensorY: Float,
    val distance: Float,
    val angle: Float,
    val deltaX: Float = FloatMath.cos(angle) * distance,
    val deltaY: Float = FloatMath.sin(angle) * distance,
    val stdDev: Float,
    sensorHeading: Float = 0f
) {
    val bearing = angle - sensorHeading

    val x = deltaX + sensorX
    val y = deltaY + sensorY
}