package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.dao.LongIdTable

object ActorTurnsTable : LongIdTable("actor_turns") {
    val sessionHistory = reference("sessionHistory", SessionHistoryTable)

    val actor = text("actor")
    val msgs = text("msgs")
    val times = integer("times")
}
