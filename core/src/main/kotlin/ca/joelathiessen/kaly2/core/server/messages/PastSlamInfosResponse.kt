package ca.joelathiessen.kaly2.core.server.messages

class PastSlamInfosResponse(
    val slamInfos: List<RTSlamInfoMsg>
) : RTRobotMsg