package ca.joelathiessen.kaly2.core.tests.pc.unit.util.itractor

import ca.joelathiessen.util.itractor.ItrActor
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorMsg

class ItrActorSampleImpl(channel: ItrActorChannel) : ItrActor(channel, waitsForMsgs = true) {
    override fun onMsg(msg: ItrActorMsg) {}
}
