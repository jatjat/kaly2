package ca.joelathiessen.kaly2.core.slam.landmarks

import ca.joelathiessen.util.Matrix2

class Landmark(val x: Float, val y: Float, val covariance: Matrix2, val evidence: Float = 0f)
