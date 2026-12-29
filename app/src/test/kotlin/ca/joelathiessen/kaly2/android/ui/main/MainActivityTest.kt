package ca.joelathiessen.kaly2.android.ui.main

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ca.joelathiessen.kaly2.android.AndroidApp
import ca.joelathiessen.kaly2.android.R
import ca.joelathiessen.kaly2.android.adapter
import ca.joelathiessen.kaly2.android.allowBluetooth
import ca.joelathiessen.kaly2.android.fakeDevice
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBluetoothAdapter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class MainActivityTest {
    private val app = ApplicationProvider.getApplicationContext<AndroidApp>()
    private val permissions = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

    private fun <T> ActivityScenario<MainActivity>.get(read: (MainActivity) -> T): T {
        var result: T? = null
        onActivity { result = read(it) }
        return result!!
    }

    private fun ActivityScenario<MainActivity>.message() = get { it.findViewById<TextView>(R.id.message).text.toString() }

    private fun found(device: BluetoothDevice) {
        app.sendBroadcast(Intent(BluetoothDevice.ACTION_FOUND).putExtra(BluetoothDevice.EXTRA_DEVICE, device))
        shadowOf(app.mainLooper).idle()
    }

    @Test
    fun startsOnTheHomeTabAndSwitchesTabs() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals("Home", scenario.message())
            mapOf(R.id.navigation_dashboard to "Dashboard", R.id.navigation_notifications to "Notifications", R.id.navigation_home to "Home")
                .forEach { (tab, title) ->
                    scenario.onActivity { it.findViewById<BottomNavigationView>(R.id.navigation).selectedItemId = tab }
                    assertEquals(title, scenario.message())
                }
        }
    }

    @Test
    fun asksForBluetoothAndOnlyLooksForTheRobotOnceAllowed() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(permissions.toList(), scenario.get { shadowOf(it).lastRequestedPermission.requestedPermissions.toList() })
            allowBluetooth()

            scenario.onActivity { it.onRequestPermissionsResult(1, permissions, intArrayOf(PackageManager.PERMISSION_GRANTED, PackageManager.PERMISSION_DENIED)) }
            assertFalse("one of the two was refused", adapter.isDiscovering)
            scenario.onActivity { it.onRequestPermissionsResult(1, emptyArray(), IntArray(0)) }
            assertFalse("the question was dismissed", adapter.isDiscovering)

            scenario.onActivity { it.onRequestPermissionsResult(1, permissions, intArrayOf(PackageManager.PERMISSION_GRANTED, PackageManager.PERMISSION_GRANTED)) }
            assertTrue(adapter.isDiscovering)
        }
    }

    @Test
    fun worksOnAPhoneWithoutBluetooth() {
        ShadowBluetoothAdapter.setIsBluetoothSupported(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.onRequestPermissionsResult(1, permissions, intArrayOf(PackageManager.PERMISSION_GRANTED, PackageManager.PERMISSION_GRANTED)) }
            assertEquals("Home", scenario.message())
        }
    }

    @Test
    fun pairsWithTheRobotAndItsSensorButNothingElse() {
        allowBluetooth()
        val devices = listOf("EV3", "HC05", "Headphones", null).mapIndexed { index, name -> fakeDevice("00:16:53:00:00:1$index", name) }
        devices.forEach { shadowOf(it).setCreatedBond(true) }

        ActivityScenario.launch(MainActivity::class.java).use { devices.forEach { found(it) } }

        assertEquals(listOf("1234", "1234", null, null), devices.map { device -> shadowOf(device).pin?.let { String(it) } })
    }

    @Test
    fun looksForTheSensorOnceTheRobotIsPaired() {
        allowBluetooth()
        val robot = fakeDevice("00:16:53:00:00:10", "EV3")
        shadowOf(adapter).setBondedDevices(setOf(robot))
        fun bondBecomes(state: Int) {
            app.sendBroadcast(Intent(BluetoothDevice.ACTION_BOND_STATE_CHANGED).putExtra(BluetoothDevice.EXTRA_BOND_STATE, state))
            shadowOf(app.mainLooper).idle()
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            // Android stops searching when it starts pairing
            adapter.cancelDiscovery()
            bondBecomes(BluetoothDevice.BOND_BONDING)
            assertFalse("still pairing", adapter.isDiscovering)
            bondBecomes(BluetoothDevice.BOND_BONDED)
            assertTrue(adapter.isDiscovering)
        }
    }

    @Test
    fun stopsListeningForDevicesWhenClosed() {
        ActivityScenario.launch(MainActivity::class.java).close()

        val listening = shadowOf(app).registeredReceivers.filter { it.intentFilter.hasAction(BluetoothDevice.ACTION_FOUND) }
        assertEquals(0, listening.size)
    }
}
