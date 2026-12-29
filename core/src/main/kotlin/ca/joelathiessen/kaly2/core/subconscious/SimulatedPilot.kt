package ca.joelathiessen.kaly2.core.subconscious

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.util.FloatRandom
import ca.joelathiessen.util.rotate

class SimulatedPilot(
    private val odoAngStdDev: Float,
    private val odoDistStdDev: Float,
    private val stepDist: Float,
    startPose: RobotPose,
    override val maxDesiredPlanRot: Float,
    override val maxDesiredPlanDist: Float,
    seed: Long = 1
) : RobotPilot {

    private val random = FloatRandom(seed)

    override var poses: SimPilotPoses = SimPilotPoses(startPose, startPose)
        private set

    override fun execLocalPlan(plan: LocalPlan) {
        val realDist = Math.min(stepDist, plan.distance)

        val realAng = if (plan.distance > stepDist) plan.angle * (stepDist / plan.distance) else plan.angle

        val realRot = rotate(realAng, realDist, poses.realPose.heading)
        val realPose = RobotPose(0, 0f, poses.realPose.x + realRot.deltaX, poses.realPose.y + realRot.deltaY,
            poses.realPose.heading + realAng)

        val odoAng = realAng + (odoAngStdDev * random.nextGaussian())
        val odoDistOffset = odoDistStdDev * random.nextGaussian()
        val odoRotRes = rotate(odoAng, realDist + odoDistOffset, poses.odoPose.heading)
        val odoPose = RobotPose(0, 0f, poses.odoPose.x + odoRotRes.deltaX, poses.odoPose.y + odoRotRes.deltaY,
            poses.odoPose.heading + odoAng)
        poses = SimPilotPoses(realPose, odoPose)
    }
}