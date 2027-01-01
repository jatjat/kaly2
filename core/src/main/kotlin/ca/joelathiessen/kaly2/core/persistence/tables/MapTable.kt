package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object MapTable : LongIdTable("maps") {
    val NAME_LENGTH = 20
    val name = varchar("name", NAME_LENGTH)
}

class MapEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<MapEntity>(MapTable)

    var name by MapTable.name
}