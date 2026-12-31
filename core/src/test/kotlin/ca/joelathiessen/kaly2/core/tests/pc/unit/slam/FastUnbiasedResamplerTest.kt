package ca.joelathiessen.kaly2.core.tests.pc.unit.slam

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.slam.Particle
import org.junit.Assert.assertEquals
import org.junit.Test

class FastUnbiasedResamplerTest {
    private val start = RobotPose(0, 0f, 0f, 0f, 0f)

    @Test
    fun picksAsManyParticlesWhenRoundingMakesTheWeightsAddUpToLessThanOne() {
        for (size in listOf(10_000, 20_000, 30_000)) {
            val particles = ArrayList(List(size) { Particle(start, 1f) })

            assertEquals(size, FastUnbiasedResampler(1).resample(particles).size)
        }
    }
}
