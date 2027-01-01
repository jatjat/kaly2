package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object MeasurementTable : LongIdTable("measurements") {
    val iteration = reference("iteration", IterationTable)

    val mesNum = long("mes_num")
    val mesTime = long("mes_time")
    val distance = float("distance")
    val angle = float("angle")

    // to allow using a single measurements insert per iteration, don't store robot poses in a separate table:
    val guessedPoseX = float("guessed_pose_x")
    val guessedPoseY = float("guessed_pose_y")
    val guessedPoseHeading = float("guessed_pose_heading")
    val odoPoseX = float("odo_pose_x")
    val odoPoseY = float("odo_pose_y")
    val odoPoseHeading = float("odo_pose_heading")
}

class MeasurementEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<MeasurementEntity>(MeasurementTable)

    var iteration by IterationEntity referencedOn MeasurementTable.iteration

    var mesNum by MeasurementTable.mesNum
    var mesTime by MeasurementTable.mesTime
    var distance by MeasurementTable.distance
    var angle by MeasurementTable.angle

    var guessedPoseX by MeasurementTable.guessedPoseX
    var guessedPoseY by MeasurementTable.guessedPoseY
    var guessedPoseHeading by MeasurementTable.guessedPoseHeading
    var odoPoseX by MeasurementTable.odoPoseX
    var odoPoseY by MeasurementTable.odoPoseY
    var odoPoseHeading by MeasurementTable.odoPoseHeading
}