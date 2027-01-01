package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object ObstacleTable : LongIdTable("obstacles") {
    val iteration = reference("iteration", IterationTable)
    val x = float("x")
    val y = float("y")
}

class ObstacleEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<ObstacleEntity>(ObstacleTable)

    var x by ObstacleTable.x
    var y by ObstacleTable.y
}