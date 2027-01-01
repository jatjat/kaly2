package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass
import org.jetbrains.exposed.v1.jodatime.date

object SessionHistoryTable : LongIdTable("session_histories") {
    val map = reference("map", MapTable)
    val robot = reference("robot", RobotTable)

    val startDate = date("start_date")
    val owned = bool("owned")
    val ownerServer = text("owner_server")
    val lastHeartbeat = long("last_heartbeat")
    val seed = long("seed")
}

class SessionHistoryEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<SessionHistoryEntity>(SessionHistoryTable)

    var map by MapEntity referencedOn SessionHistoryTable.map
    var robot by RobotEntity referencedOn SessionHistoryTable.robot

    var startDate by SessionHistoryTable.startDate
    var owned by SessionHistoryTable.owned
    var ownerServer by SessionHistoryTable.ownerServer
    var lastHeartbeat by SessionHistoryTable.lastHeartbeat
    var seed by SessionHistoryTable.seed
}