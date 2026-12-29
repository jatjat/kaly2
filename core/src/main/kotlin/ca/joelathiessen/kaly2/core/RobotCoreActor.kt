package ca.joelathiessen.kaly2.core

import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.planner.PlanFromMsg
import ca.joelathiessen.kaly2.core.planner.PlanToMsg
import ca.joelathiessen.kaly2.core.planner.PlannerManeuversMsg
import ca.joelathiessen.kaly2.core.planner.PlannerPathsMsg
import ca.joelathiessen.kaly2.core.planner.ReqPlannerManeuvers
import ca.joelathiessen.kaly2.core.server.SlamSettings
import ca.joelathiessen.kaly2.core.subconscious.SlamPoseMsg
import ca.joelathiessen.kaly2.core.subconscious.SubconscRsltsMsg
import ca.joelathiessen.util.itractor.ItrActor
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg

class RobotCoreActor(
    private val robotCore: RobotCoreActed,
    inputChannel: ItrActorChannel,
    private val outputChannel: ItrActorChannel,
    private val plannerInputChannel: ItrActorChannel,
    private val subconscInputChannel: ItrActorChannel
) : ItrActor(inputChannel, waitsForMsgs = true) {

    init {
        robotCore.reqPlannerManeuvers = { plannerInputChannel.addMsg(ReqPlannerManeuvers()) }
        robotCore.sendPlannerManeuversToLocalPlanner = { maneuvers: List<RobotPose> ->
            subconscInputChannel.addMsg(PlannerManeuversMsg(maneuvers))
        }
        robotCore.sendSlamPose = { slamPose: RobotPose, odoPose: RobotPose ->
            subconscInputChannel.addMsg(SlamPoseMsg(slamPose, odoPose))
        }
        robotCore.planFrom = { startPose: RobotPose, obstacles: MapTree -> plannerInputChannel.addMsg(PlanFromMsg(startPose, obstacles)) }
        robotCore.planTo = { endPose: RobotPose -> plannerInputChannel.addMsg(PlanToMsg(endPose)) }
    }

    override fun onMsg(msg: ItrActorMsg) {
        when (msg) {
            is PlannerManeuversMsg -> robotCore.onManeuverResults(msg.maneuvers)
            is PlannerPathsMsg -> robotCore.onPaths(msg.paths)
            is SubconscRsltsMsg -> outputChannel.addMsg(RobotCoreRsltsMsg(robotCore.iterate(msg.results)))
            is SlamSettings -> robotCore.onSettings(msg)
        }
    }
}
