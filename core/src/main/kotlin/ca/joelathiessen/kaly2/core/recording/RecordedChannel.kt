package ca.joelathiessen.kaly2.core.recording

import ca.joelathiessen.kaly2.core.persistence.RobotStorage
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg

/** Which messages an actor took on a turn, and how many turns in a row it took the same ones. */
data class ActorTurns(val msgs: List<String>, val times: Int)

/** Saves which messages its actor takes on each turn, at least every 100 ms. */
class RecordedChannel(private val actorName: String, private val robotStorage: RobotStorage) : ItrActorChannel() {
    private val MAX_NS_BETWEEN_SAVES = 100_000_000L
    private var lastSave = System.nanoTime()
    private var msgs = emptyList<String>()
    private var times = 0

    override fun takeMsgs(waitForOne: Boolean): List<ItrActorMsg> {
        val taken = super.takeMsgs(waitForOne)
        val names = taken.map { it.javaClass.simpleName }
        if (names != msgs || System.nanoTime() - lastSave > MAX_NS_BETWEEN_SAVES) {
            save()
            msgs = names
        }
        times++
        return taken
    }

    fun save() {
        if (times > 0) {
            robotStorage.saveTurns(actorName, ActorTurns(msgs, times))
        }
        times = 0
        lastSave = System.nanoTime()
    }
}
