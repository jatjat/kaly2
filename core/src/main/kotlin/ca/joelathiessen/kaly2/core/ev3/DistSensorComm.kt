package ca.joelathiessen.kaly2.core.ev3

class DistSensorComm(val messenger: TextMessenger) {

    fun subscribeToDistSensorInfo(onDist: (dist: Float) -> Unit) {
        messenger.setTextSubscriber { text ->
            text.toFloatOrNull()?.let(onDist)
        }
    }

    fun unsubscribeFromDistSensorInfo() {
        messenger.unsubscribeFromText()
    }

    fun stopCommunication() {
        messenger.stopCommunication()
    }
}