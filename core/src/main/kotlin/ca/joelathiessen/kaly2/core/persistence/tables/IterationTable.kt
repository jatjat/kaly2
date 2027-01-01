package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object IterationTable : LongIdTable("iterations") {
    val sessionHistory = reference("session_history", SessionHistoryTable)

    val itrNum = long("itr_num")
    val itrTime = long("itr_time")

    val slamPoseX = float("slam_pose_x")
    val slamPoseY = float("slam_pose_y")
    val slamPoseHeading = float("slam_pose_heading")

    val realPoseX = float("real_pose_x").nullable()
    val realPoseY = float("real_pose_y").nullable()
    val realPoseHeading = float("real_pose_heading").nullable()

    val odoPoseX = float("odo_pose_x")
    val odoPoseY = float("odo_pose_y")
    val odoPoseHeading = float("odo_pose_heading")

    val planAngle = float("plan_angle")
    val planDistance = float("plan_distance")
}

class IterationEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<IterationEntity>(IterationTable)

    var sessionHistory by SessionHistoryEntity referencedOn IterationTable.sessionHistory

    var itrNum by IterationTable.itrNum
    var itrTime by IterationTable.itrTime

    var slamPoseX by IterationTable.slamPoseX
    var slamPoseY by IterationTable.slamPoseY
    var slamPoseHeading by IterationTable.slamPoseHeading

    var realPoseX by IterationTable.realPoseX
    var realPoseY by IterationTable.realPoseY
    var realPoseHeading by IterationTable.realPoseHeading

    var odoPoseX by IterationTable.odoPoseX
    var odoPoseY by IterationTable.odoPoseY
    var odoPoseHeading by IterationTable.odoPoseHeading
}