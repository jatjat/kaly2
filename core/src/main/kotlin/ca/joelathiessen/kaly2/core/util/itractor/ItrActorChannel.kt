package ca.joelathiessen.util.itractor

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.BlockingQueue
import java.util.concurrent.LinkedBlockingQueue

open class ItrActorChannel(bufferSize: Int = 0) : ItrActorChannelAdder {
    private val mailbox: BlockingQueue<ItrActorMsg>

    init {
        if (bufferSize <= 0) {
            mailbox = LinkedBlockingQueue<ItrActorMsg>()
        } else {
            mailbox = ArrayBlockingQueue<ItrActorMsg>(bufferSize)
        }
    }

    override fun addMsg(msg: ItrActorMsg) {
        mailbox.put(msg)
    }

    fun takeMsg(): ItrActorMsg {
        return mailbox.take()
    }

    /** Takes all the messages that are there, up to a StopMsg. */
    open fun takeMsgs(waitForOne: Boolean): List<ItrActorMsg> {
        val msgs = ArrayList<ItrActorMsg>()
        var msg = if (waitForOne) mailbox.take() else mailbox.poll()
        while (msg != null) {
            msgs.add(msg)
            msg = if (msg is StopMsg) null else mailbox.poll()
        }
        return msgs
    }

    fun size(): Int {
        return mailbox.size
    }

    fun isEmpty(): Boolean {
        return mailbox.isEmpty()
    }
}
