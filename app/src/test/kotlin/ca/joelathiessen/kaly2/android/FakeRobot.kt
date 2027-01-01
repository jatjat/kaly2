package ca.joelathiessen.kaly2.android

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothDevice
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

val adapter: BluetoothAdapter get() = BluetoothAdapter.getDefaultAdapter()

fun allowBluetooth() = shadowOf(ApplicationProvider.getApplicationContext<AndroidApp>())
    .grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

/** A fake Bluetooth device that makes a new connection each time, like a real one. */
@Implements(BluetoothDevice::class)
class FakeBluetoothDevice : ShadowBluetoothDevice() {
    val sockets = CopyOnWriteArrayList<BluetoothSocket>()
    @Volatile var answers = true

    @Implementation
    public override fun createRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket {
        super.createRfcommSocketToServiceRecord(uuid)
        val socket = Shadow.newInstanceOf(BluetoothSocket::class.java)
        if (!answers) socket.close()
        sockets.add(socket)
        return socket
    }
}

fun fakeDevice(address: String, name: String?): BluetoothDevice =
    adapter.getRemoteDevice(address).also { shadowOf(it).setName(name) }

val BluetoothDevice.fake: FakeBluetoothDevice get() = Shadow.extract(this)

/** Waits until something is true, while the app keeps working. */
fun waitUntil(what: String, isTrue: () -> Boolean) {
    val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
    while (!isTrue()) {
        if (System.nanoTime() > giveUp) throw AssertionError("waited too long for $what")
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(10) // until the next look
    }
}

/** An EV3 and its distance sensor, already paired, that send their readings as fast as the app reads them. */
class FakeRobot {
    // The app looks every 10 ms if the sensor is turning
    private val SENSOR_TURN_NS = TimeUnit.MILLISECONDS.toNanos(50)

    private val ev3 = fakeDevice("00:16:53:00:00:01", "EV3")
    private val sensor = fakeDevice("00:16:53:00:00:02", "HC05")
    private var sending = emptyList<Thread>()
    @Volatile var commands = ""
        private set
    @Volatile private var isOn = false
    private var turningUntil = System.nanoTime()

    init {
        shadowOf(adapter).setEnabled(true)
        shadowOf(adapter).setBondedDevices(setOf(ev3, sensor))
        switchOn()
    }

    fun switchOn() {
        isOn = true
        listOf(ev3, sensor).forEach { it.fake.answers = true }
        sending = listOf(
            keepSending(ev3) { """{"steerAngle":0.0,"sensorAngle":0.0,"sensorSpinning":${System.nanoTime() < turningUntil},"travelAngle":0.0,"travelSpeed":0.0}""" },
            // The first line can arrive cut off, like on a real connection
            keepSending(sensor) { if (it == 0) "" else "${50 + it % 7}.0" }
        )
    }

    /** Breaks the connections, so the app gets an error when it reads from them. */
    fun switchOff() {
        listOf(ev3, sensor).forEach { it.fake.answers = false }
        isOn = false
        sending.forEach { it.join() }
    }

    /** Waits until the app has tried this often to connect to the EV3, and to its sensor. */
    fun waitForConnectionTries(tries: Int) {
        val devices = listOf(ev3, sensor)
        val before = devices.map { it.fake.sockets.size }
        waitUntil("$tries tries to connect") { devices.indices.all { devices[it].fake.sockets.size >= before[it] + tries } }
    }

    private fun keepSending(device: BluetoothDevice, line: (Int) -> String) = thread(isDaemon = true) {
        var count = 0
        while (isOn) {
            val socket = device.fake.sockets.lastOrNull()?.takeIf { it.isConnected }
            if (socket == null) {
                Thread.yield()
                continue
            }
            try {
                shadowOf(socket).inputStreamFeeder.apply {
                    write((line(count++) + "\n").toByteArray())
                    flush()
                }
                val received = shadowOf(socket).outputStreamSink
                if (received.available() > 0) onCommands(String(received.readNBytes(received.available())))
            } catch (hungUp: IOException) {
                count = 0
            }
        }
    }

    private fun onCommands(text: String) {
        commands += text
        if (text.contains("RobotSpinner")) turningUntil = System.nanoTime() + SENSOR_TURN_NS
    }
}
