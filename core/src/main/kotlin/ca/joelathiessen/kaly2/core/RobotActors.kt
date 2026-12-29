package ca.joelathiessen.kaly2.core

import ca.joelathiessen.kaly2.core.planner.GlobalPathPlanner
import ca.joelathiessen.kaly2.core.planner.PlannerActor
import ca.joelathiessen.kaly2.core.subconscious.SubconsciousActed
import ca.joelathiessen.kaly2.core.subconscious.SubconsciousActor
import ca.joelathiessen.util.itractor.ItrActorChannel

/** A robot's actors, and the channels they send each other messages through. */
class RobotActors<Channel : ItrActorChannel>(
    subconsciousActed: SubconsciousActed,
    robotCoreActed: RobotCoreActed,
    globalPathPlanner: GlobalPathPlanner,
    makeChannel: (actorName: String) -> Channel
) {
    val subconscInput = makeChannel("Subconscious")
    val plannerInput = makeChannel("Planner")
    val robotCoreInput = makeChannel("RobotCore")
    val output = ItrActorChannel()

    val subconscious = SubconsciousActor(subconsciousActed, subconscInput, robotCoreInput)
    val planner = PlannerActor(globalPathPlanner, plannerInput, robotCoreInput)
    val robotCore = RobotCoreActor(robotCoreActed, robotCoreInput, output, plannerInput, subconscInput)

    fun takeResults() = (output.takeMsg() as RobotCoreRsltsMsg).results
}
