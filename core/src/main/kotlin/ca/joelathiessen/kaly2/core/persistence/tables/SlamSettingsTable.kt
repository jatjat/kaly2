package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.dao.LongIdTable

object SlamSettingsTable : LongIdTable("slam_settings") {
    val sessionHistory = reference("sessionHistory", SessionHistoryTable)

    val itrNum = long("itr_num")
    val numParticles = integer("num_particles")
    val sensorAngVar = float("sensor_ang_var")
    val sensorDistVar = float("sensor_dist_var")
}
