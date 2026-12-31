package ca.joelathiessen.kaly2.core.recording

import ca.joelathiessen.kaly2.core.ActorTurns
import ca.joelathiessen.kaly2.core.RobotRecorder
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg

/** Saves which messages its actor takes on each turn, at least every 100 ms. */
class RecordedChannel(private val actorName: String, private val recorder: RobotRecorder) : ItrActorChannel() {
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
            recorder.saveTurns(actorName, ActorTurns(msgs, times))
        }
        times = 0
        lastSave = System.nanoTime()
    }
}
