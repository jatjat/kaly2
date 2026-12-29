package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.dao.EntityID
import org.jetbrains.exposed.dao.LongEntity
import org.jetbrains.exposed.dao.LongEntityClass
import org.jetbrains.exposed.dao.LongIdTable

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