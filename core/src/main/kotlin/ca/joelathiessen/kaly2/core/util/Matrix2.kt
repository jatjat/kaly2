package ca.joelathiessen.util

/** A column of two numbers */
class Vector2(val x: Float, val y: Float) {
    operator fun plus(other: Vector2) = Vector2(x + other.x, y + other.y)
    operator fun times(other: Vector2) = (x * other.x) + (y * other.y)
}

/** A matrix with two rows, [a] [b] and [c] [d] */
class Matrix2(val a: Float, val b: Float, val c: Float, val d: Float) {
    val determinant: Float
        get() = (a * d) - (b * c)

    operator fun plus(other: Matrix2) = Matrix2(a + other.a, b + other.b, c + other.c, d + other.d)

    operator fun minus(other: Matrix2) = Matrix2(a - other.a, b - other.b, c - other.c, d - other.d)

    operator fun times(other: Matrix2) = Matrix2(
        (a * other.a) + (b * other.c), (a * other.b) + (b * other.d),
        (c * other.a) + (d * other.c), (c * other.b) + (d * other.d)
    )

    operator fun times(vector: Vector2) = Vector2((a * vector.x) + (b * vector.y), (c * vector.x) + (d * vector.y))

    fun transpose() = Matrix2(a, c, b, d)

    fun inverse(): Matrix2 {
        val scale = 1 / determinant
        return Matrix2(d * scale, -b * scale, -c * scale, a * scale)
    }

    companion object {
        val IDENTITY = diagonal(1f, 1f)
        val ZERO = diagonal(0f, 0f)

        fun diagonal(first: Float, second: Float) = Matrix2(first, 0f, 0f, second)
    }
}
