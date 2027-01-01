package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object ParticleTable : LongIdTable("particles") {
    val iteration = reference("iteration", IterationTable)

    val x = float("x")
    val y = float("y")
    val heading = float("heading")
}

class ParticlesEntity(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<ParticlesEntity>(ParticleTable)

    var x by ParticleTable.x
    var y by ParticleTable.y
    var heading by ParticleTable.heading
}