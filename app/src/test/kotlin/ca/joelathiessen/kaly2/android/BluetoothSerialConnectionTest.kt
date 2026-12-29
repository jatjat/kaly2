package ca.joelathiessen.kaly2.android

import android.Manifest
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBluetoothAdapter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], shadows = [FakeBluetoothDevice::class])
class BluetoothSerialConnectionTest {
    private val creator = BluetoothSerialConnectionCreator().apply { connectionName = "EV3" }

    @Before
    fun turnOnBluetooth() {
        allowBluetooth()
        shadowOf(adapter).setEnabled(true)
    }

    @Test
    fun talksToThePairedDeviceWithTheRightName() {
        val ev3 = fakeDevice("00:16:53:00:00:01", "EV3")
        shadowOf(adapter).setBondedDevices(setOf(fakeDevice("00:16:53:00:00:02", "Headphones"), ev3))

        val connection = creator.createConnection()!!
        val socket = ev3.fake.sockets.single()
        shadowOf(socket).inputStreamFeeder.write("hello from the robot\n".toByteArray())
        shadowOf(socket).inputStreamFeeder.flush()
        assertEquals("hello from the robot", connection.inputReader.readLine())

        connection.outputWriter.write("drive\n")
        connection.outputWriter.flush()
        assertEquals("drive\n", String(ByteArray(6).also { shadowOf(socket).outputStreamSink.read(it) }))

        assertTrue(socket.isConnected)
        connection.close()
        assertFalse(socket.isConnected)
    }

    @Test
    fun hasNoConnectionWhenTheRobotIsNotPaired() {
        shadowOf(adapter).setBondedDevices(setOf(fakeDevice("00:16:53:00:00:02", "Headphones")))
        assertNull(creator.createConnection())
    }

    @Test
    fun hasNoConnectionOnAPhoneWithoutBluetooth() {
        ShadowBluetoothAdapter.setIsBluetoothSupported(false)
        assertNull(creator.createConnection())
    }

    @Test
    fun hasNoConnectionWhileBluetoothIsOff() {
        shadowOf(adapter).setBondedDevices(setOf(fakeDevice("00:16:53:00:00:01", "EV3")))
        shadowOf(adapter).setEnabled(false)
        assertNull(creator.createConnection())

        shadowOf(adapter).setEnabled(true)
        assertNotNull(creator.createConnection())
    }

    @Test
    fun hasNoConnectionUntilTheRobotAnswers() {
        val ev3 = fakeDevice("00:16:53:00:00:01", "EV3")
        shadowOf(adapter).setBondedDevices(setOf(ev3))
        ev3.fake.answers = false
        assertNull(creator.createConnection())

        ev3.fake.answers = true
        assertNotNull(creator.createConnection())
    }

    @Test
    fun hasNoConnectionUntilBluetoothIsAllowed() {
        val ev3 = fakeDevice("00:16:53:00:00:01", "EV3")
        shadowOf(ev3).setShouldThrowSecurityExceptions(true)
        shadowOf(adapter).setBondedDevices(setOf(ev3))
        val app = shadowOf(ApplicationProvider.getApplicationContext<AndroidApp>())
        app.denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertNull(creator.createConnection())

        allowBluetooth()
        assertNotNull(creator.createConnection())
    }
}
