package ca.joelathiessen.kaly2.core.server.messages

class SlamSettingsResponse(
    val sessionID: Long,
    val numParticles: Int,
    val sensorDistVar: Float,
    val sensorAngVar: Float
) : RTRobotMsg
