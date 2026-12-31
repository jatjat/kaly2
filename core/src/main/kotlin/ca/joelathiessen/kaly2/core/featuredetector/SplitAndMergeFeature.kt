package ca.joelathiessen.kaly2.core.featuredetector

import ca.joelathiessen.kaly2.core.measurement.Measurement

class SplitAndMergeFeature(
    sensorX: Float,
    sensorY: Float,
    distance: Float,
    angle: Float,
    deltaX: Float,
    deltaY: Float,
    stdDev: Float = 0.0f,
    sensorHeading: Float = 0.0f
) : Feature(sensorX, sensorY, distance, angle, deltaX, deltaY, stdDev, sensorHeading) {

    constructor(measurement: Measurement) : this(measurement.probPose.x, measurement.probPose.y, measurement.distance,
        measurement.probAngle, measurement.deltaX, measurement.deltaY, sensorHeading = measurement.probPose.heading)

    var discardedPoints: Int = 0// the number of points along the line starting at this point that were discarded during the split and merge
        private set

    fun incrDiscardedPointsCount(inc: Int) {
        discardedPoints += Math.max(inc, 0)
    }
}
