package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object RobotTable : LongIdTable("robots") {
    val NAME_LENGTH = 20
    val name = varchar("name", NAME_LENGTH)
    val physical = bool("physical")
}

class RobotEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<RobotEntity>(RobotTable)

    var name by RobotTable.name
    var physical by RobotTable.physical
}