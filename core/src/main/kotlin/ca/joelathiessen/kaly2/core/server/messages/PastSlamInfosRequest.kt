package ca.joelathiessen.kaly2.core.server.messages

class PastSlamInfosRequest(
    val sessionID: Long,
    val firstItr: Long,
    val lastItr: Long
) : RTRobotMsg
