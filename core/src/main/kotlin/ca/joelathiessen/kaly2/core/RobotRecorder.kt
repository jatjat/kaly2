package ca.joelathiessen.kaly2.core

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import java.util.concurrent.Future

/** Which messages an actor took on a turn, and how many turns in a row it took the same ones. */
data class ActorTurns(val msgs: List<String>, val times: Int)

data class MesSlamPair(val slamPose: RobotPose, val measurements: List<Measurement>, val itrNum: Long)

/** Saves what a robot does. */
interface RobotRecorder {
    fun saveTimeStep(results: RobotCoreActedResults): Future<*>

    fun saveSettings(itrNumIn: Long, settings: SlamSettings): Future<*>

    fun saveTurns(actorName: String, turns: ActorTurns): Future<*>

    fun getMeasurements(): List<MesSlamPair>
}
