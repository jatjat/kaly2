package ca.joelathiessen.kaly2.core

import ca.joelathiessen.util.itractor.ItrActorMsg

class SlamSettings(val numParticles: Int, val sensorAngVar: Float, val sensorDistVar: Float) : ItrActorMsg() {
    init {
        // FastSLAM never finishes a step with a variance that's infinite or not a number
        listOf(sensorAngVar, sensorDistVar).forEach {
            require(it >= 0 && it <= Float.MAX_VALUE) { "Variances have to be positive numbers, not $it" }
        }
        require(numParticles in 1..MAX_PARTICLES) { "There can be 1 to $MAX_PARTICLES particles, not $numParticles" }
    }

    private companion object {
        const val MAX_PARTICLES = 100
    }
}
