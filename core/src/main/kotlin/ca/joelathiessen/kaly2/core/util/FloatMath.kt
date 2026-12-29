package ca.joelathiessen.util

// Kotlin does not support static extension functions on Java classes at this point
object FloatMath {
    val PI = Math.PI.toFloat()

    fun sin(value: Float): Float = StrictMath.sin(value.toDouble()).toFloat()

    fun cos(value: Float): Float = StrictMath.cos(value.toDouble()).toFloat()

    fun tan(value: Float): Float = StrictMath.tan(value.toDouble()).toFloat()

    fun atan2(y: Float, x: Float): Float = StrictMath.atan2(y.toDouble(), x.toDouble()).toFloat()

    fun sqrt(value: Float): Float = Math.sqrt(value.toDouble()).toFloat()

    fun pow(a: Float, b: Float): Float = StrictMath.pow(a.toDouble(), b.toDouble()).toFloat()

    fun toRadians(value: Float): Float = Math.toRadians(value.toDouble()).toFloat()
    fun toRadians(value: Int): Float = Math.toRadians(value.toDouble()).toFloat()

    fun abs(value: Float): Float = Math.abs(value)

    fun max(a: Float, b: Float): Float = Math.max(a, b)

    fun log(value: Float): Float = StrictMath.log(value.toDouble()).toFloat()

    fun exp(value: Float): Float = StrictMath.exp(value.toDouble()).toFloat()
}
