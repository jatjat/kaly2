package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object FeatureTable : LongIdTable("features") {
    val iteration = reference("iteration", IterationTable)

    val sensorX = float("sensor_x")
    val sensorY = float("sensor_y")
    val distance = float("distance")
    val angle = float("angle")
    val stdDev = float("std_dev")
}

class FeaturesEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<FeaturesEntity>(FeatureTable)

    var sensorX by FeatureTable.sensorX
    var sensorY by FeatureTable.sensorY
    var distance by FeatureTable.distance
    var angle by FeatureTable.angle
    var stdDev by FeatureTable.stdDev
}
