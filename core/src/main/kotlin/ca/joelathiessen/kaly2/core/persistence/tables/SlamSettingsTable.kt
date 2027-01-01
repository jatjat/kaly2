package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object SlamSettingsTable : LongIdTable("slam_settings") {
    val sessionHistory = reference("session_history", SessionHistoryTable)

    val itrNum = long("itr_num")
    val numParticles = integer("num_particles")
    val sensorAngVar = float("sensor_ang_var")
    val sensorDistVar = float("sensor_dist_var")
}
