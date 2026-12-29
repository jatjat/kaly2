package ca.joelathiessen.kaly2.core.subconscious

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.planner.PlannerManeuversMsg
import ca.joelathiessen.util.itractor.ItrActor
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg

class SubconsciousActor(
    private val subconscious: SubconsciousActed,
    inputChannel: ItrActorChannel,
    private val outputChannel: ItrActorChannel
) : ItrActor(inputChannel, waitsForMsgs = false) {
    private var newManeuvers: List<RobotPose>? = null

    override fun onMsg(msg: ItrActorMsg) {
        when (msg) {
            is PlannerManeuversMsg -> newManeuvers = msg.maneuvers
            is SlamPoseMsg -> subconscious.onSlamPose(msg.slamPose, msg.odoPose)
        }
    }

    override fun work() {
        val maneuvers = newManeuvers
        newManeuvers = null
        val results = if (maneuvers != null) subconscious.iterate(maneuvers) else subconscious.iterate()
        outputChannel.addMsg(SubconscRsltsMsg(results))
    }
}
