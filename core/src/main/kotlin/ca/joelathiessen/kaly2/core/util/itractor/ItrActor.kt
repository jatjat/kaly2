package ca.joelathiessen.util.itractor

/**
 * On each turn an actor handles the messages it was sent since its last one, then does its own work. An actor that
 * waits for messages has nothing to do until it's sent one.
 */
abstract class ItrActor(val inputChannel: ItrActorChannel, private val waitsForMsgs: Boolean) {

    protected abstract fun onMsg(msg: ItrActorMsg)

    protected open fun work() {}

    /** Returns false if the actor was told to stop. */
    fun turn(): Boolean {
        inputChannel.takeMsgs(waitsForMsgs).forEach { msg ->
            if (msg is StopMsg) return false
            onMsg(msg)
        }
        work()
        return true
    }

    fun act() {
        while (turn()) {}
    }
}
