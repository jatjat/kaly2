package ca.joelathiessen.kaly2.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsFormTest {
    @Test
    fun emptyFieldsUseTheWebsitesDefaults() {
        assertEquals(20, checkParticles("").value)
        assertEquals(0.5f, checkVariance("", 0.5f).value)
    }

    @Test
    fun acceptsWhatTheWebsiteAccepts() {
        assertEquals(1, checkParticles("1").value)
        assertEquals(100, checkParticles(" 100 ").value)
        assertNotNull(checkParticles("51").message)
        assertNull(checkParticles("50").message)
        assertEquals(0f, checkVariance("0", 0.5f).value)
    }

    @Test
    fun refusesWhatTheWebsiteRefuses() {
        listOf("0", "101", "-3", "2.5", "many").forEach { assertNull(it, checkParticles(it).value) }
        listOf("-0.1", "wide", "NaN", "Infinity").forEach { assertNull(it, checkVariance(it, 0.5f).value) }
    }

    @Test
    fun variancesReachTheRobotTheRightWayRound() {
        val sent = Settings(5, 0.5f, 0.01f).forSession(3)

        assertEquals(3, sent.sessionID)
        assertEquals(5, sent.numParticles)
        assertEquals(0.5f, sent.sensorDistVar)
        assertEquals(0.01f, sent.sensorAngVar)
    }
}
