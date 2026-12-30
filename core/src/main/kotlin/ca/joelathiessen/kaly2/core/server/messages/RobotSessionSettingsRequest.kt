package ca.joelathiessen.kaly2.core.server.messages

class RobotSessionSettingsRequest(
    val sessionID: Long,
    val shouldRun: Boolean,
    val shouldReset: Boolean = false
) : RTRobotMsg
