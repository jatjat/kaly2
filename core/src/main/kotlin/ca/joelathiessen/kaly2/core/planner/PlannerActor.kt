package ca.joelathiessen.kaly2.core.planner

import ca.joelathiessen.util.itractor.ItrActor
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg

class PlannerActor(
    private val planner: GlobalPathPlanner,
    inputChannel: ItrActorChannel,
    private val outputChannel: ItrActorChannel
) : ItrActor(inputChannel, waitsForMsgs = false) {

    override fun onMsg(msg: ItrActorMsg) {
        when (msg) {
            is ReqPlannerManeuvers -> outputChannel.addMsg(PlannerManeuversMsg(planner.getManeuvers()))
            is PlanFromMsg -> planner.planFrom(msg.startPose, msg.obstacles)
            is PlanToMsg -> planner.planTo(msg.endPose)
        }
    }

    override fun work() {
        outputChannel.addMsg(PlannerPathsMsg(planner.iterate()))
    }
}
