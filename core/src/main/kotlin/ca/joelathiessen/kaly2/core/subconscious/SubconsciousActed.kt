package ca.joelathiessen.kaly2.core.subconscious

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.odometry.AccurateSlamOdometry
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.subconscious.sensor.Kaly2Sensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.Spinnable
import java.util.ArrayList

class SubconsciousActedResults(val measurements: ArrayList<Measurement>, val pilotPoses: PilotPoses, val plan: LocalPlan)
class SubconsciousActed(
    private val robotPilot: RobotPilot,
    private val accurateOdo: AccurateSlamOdometry,
    private val localPlanner: LocalPlanner,
    private val sensor: Kaly2Sensor,
    private val spinner: Spinnable,
    private var globalManeuvers: List<RobotPose>,
    private val minMeasTime: Long,
    private val sampleWaitTime: Long,
    private val lookahead: Float? = null
) {
    private val ASK_AGAIN_NS = 1_000_000_000L

    fun onSlamPose(slamPose: RobotPose, odoPose: RobotPose) {
        accurateOdo.setInputPoses(slamPose, odoPose)
    }

    fun iterate(newGlobalManeuvers: List<RobotPose> = globalManeuvers): SubconsciousActedResults {
        val startTime = System.currentTimeMillis()
        var nextManeuvers = newGlobalManeuvers
        if (lookahead == null && globalManeuvers != nextManeuvers) {
            // TODO: make this unnecessary by improving LocalPlanner:
            if (nextManeuvers.isNotEmpty()) {
                nextManeuvers = nextManeuvers.subList(1, nextManeuvers.size)
            }
        }
        globalManeuvers = nextManeuvers

        val measurements = ArrayList<Measurement>()

        spinner.spin()
        var asked = System.nanoTime()
        while (spinner.spinning == false) {
            // temporary sleep:
            Thread.sleep(10)
            // Ask again, in case the EV3 wasn't connected yet
            if (System.nanoTime() - asked > ASK_AGAIN_NS) {
                spinner.spin()
                asked = System.nanoTime()
            }
        }

        val pilotPoses = robotPilot.poses
        val mesPose = accurateOdo.getOutputPose(pilotPoses.odoPose)
        val headingFix = mesPose.heading - pilotPoses.odoPose.heading
        while (spinner.spinning) {
            val sample = FloatArray(2)
            sensor.fetchSample(sample, 0)
            measurements.add(Measurement(sample[0], sample[1], mesPose, robotPilot.poses.odoPose,
                System.currentTimeMillis(), sample[1] + headingFix))
            // temporary sleep:
            // Thread.sleep(10)
            Thread.sleep(sampleWaitTime)
        }

        val path = if (lookahead != null) {
            listOfNotNull(pointAhead(globalManeuvers, mesPose, lookahead))
        } else {
            globalManeuvers
        }
        val plan = localPlanner.makePlan(measurements, mesPose, robotPilot.maxDesiredPlanRot, robotPilot.maxDesiredPlanDist,
            path)

        robotPilot.execLocalPlan(plan)

        val endTime = System.currentTimeMillis()
        val timeToSleep = minMeasTime - (endTime - startTime)
        if (timeToSleep > 0) {
            Thread.sleep(timeToSleep)
        }

        return SubconsciousActedResults(measurements, pilotPoses, plan)
    }
}