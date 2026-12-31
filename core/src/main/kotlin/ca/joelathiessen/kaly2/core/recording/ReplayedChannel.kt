package ca.joelathiessen.kaly2.core.recording

import ca.joelathiessen.kaly2.core.ActorTurns
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg
import ca.joelathiessen.util.itractor.StopMsg

/** Gives its actor the same messages on each turn as it took in the saved run. */
class ReplayedChannel(savedTurns: List<ActorTurns>) : ItrActorChannel() {
    private val STOP = StopMsg::class.java.simpleName
    private val turns = savedTurns.asSequence().flatMap { turn -> generateSequence { turn.msgs }.take(turn.times) }.iterator()
    private val waiting = ArrayList<ItrActorMsg>()
    private var nextTurn = nextSavedTurn()

    private fun nextSavedTurn() = if (turns.hasNext()) turns.next() else null

    private fun ItrActorMsg.isA(name: String) = javaClass.simpleName == name

    /** Whether everything the actor took on its next turn has arrived. */
    fun isReady(): Boolean {
        val names = nextTurn ?: return false
        return names.distinct().all { name -> name == STOP || waiting.count { it.isA(name) } >= names.count { it == name } }
    }

    override fun addMsg(msg: ItrActorMsg) {
        waiting.add(msg)
    }

    override fun takeMsgs(waitForOne: Boolean): List<ItrActorMsg> {
        val msgs = nextTurn.orEmpty().map { name ->
            if (name == STOP) StopMsg() else waiting.removeAt(waiting.indexOfFirst { it.isA(name) })
        }
        nextTurn = nextSavedTurn()
        return msgs
    }
}
