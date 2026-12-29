package ca.joelathiessen.kaly2.core.recording

import ca.joelathiessen.kaly2.core.RobotActors
import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.persistence.RobotStorage
import lejos.robotics.navigation.Pose

/** Runs a robot's actors one turn at a time, with the readings and messages they had in the saved run. */
class Replayer(
    private val actors: RobotActors<ReplayedChannel>,
    private val robot: RecordedRobot,
    private val steps: List<RobotStorage.Iteration>
) {
    val stepsSaved = steps.size
    var stepsReplayed = 0
        private set

    /** The first step that comes out differently from the saved run, if there is one. */
    fun firstDifference(onStep: (RobotCoreActedResults) -> Unit = {}): Long? {
        steps.forEach { saved ->
            val results = nextStep() ?: return null
            onStep(results)
            val plan = results.subconcResults.plan
            val samePlan = plan.angle == saved.planAngle && plan.distance == saved.planDistance
            if (!samePlan || !samePlace(results.slamPose, saved.slamPose)) {
                return saved.itrNum
            }
            stepsReplayed++
        }
        return null
    }

    private fun nextStep(): RobotCoreActedResults? {
        while (actors.output.isEmpty()) {
            val actor = when {
                actors.robotCoreInput.isReady() -> actors.robotCore
                actors.plannerInput.isReady() -> actors.planner
                actors.subconscInput.isReady() && robot.hasNextStep -> actors.subconscious
                else -> return null
            }
            actor.turn()
        }
        return actors.takeResults()
    }

    private fun samePlace(one: Pose, two: Pose) = one.x == two.x && one.y == two.y && one.heading == two.heading
}
