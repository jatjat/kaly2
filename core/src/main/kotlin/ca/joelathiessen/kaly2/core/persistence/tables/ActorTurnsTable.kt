package ca.joelathiessen.kaly2.core.persistence.tables

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object ActorTurnsTable : LongIdTable("actor_turns") {
    val sessionHistory = reference("session_history", SessionHistoryTable)

    val actor = text("actor")
    val msgs = text("msgs")
    val times = integer("times")
}
