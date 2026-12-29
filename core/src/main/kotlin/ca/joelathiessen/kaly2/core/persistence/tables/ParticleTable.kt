package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.dao.EntityID
import org.jetbrains.exposed.dao.LongEntity
import org.jetbrains.exposed.dao.LongEntityClass
import org.jetbrains.exposed.dao.LongIdTable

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