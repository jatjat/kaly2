package ca.joelathiessen.kaly2.android.ui.main

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import ca.joelathiessen.kaly2.android.R
import ca.joelathiessen.kaly2.core.server.messages.RTSlamInfoMsg
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView
import dagger.android.AndroidInjection
import javax.inject.Inject

interface MainActivityView {
    fun showIterations(itrs: List<RTSlamInfoMsg>?)
    fun createBTBond(address: String, pin: String)
}

class MainActivity : AppCompatActivity(), MainActivityView {
    @Inject lateinit var presenter: MainActivityPresenter

    private val devices = HashMap<String, BluetoothDevice>()
    private val PERMISSIONS_REQUEST_BLUETOOTH = 1

    private val message by lazy { findViewById<TextView>(R.id.message) }

    private val onItemSelectedListener = NavigationBarView.OnItemSelectedListener { item ->
        when (item.itemId) {
            R.id.navigation_home -> {
                message.setText(R.string.title_home)
                return@OnItemSelectedListener true
            }
            R.id.navigation_dashboard -> {
                message.setText(R.string.title_dashboard)
                return@OnItemSelectedListener true
            }
            R.id.navigation_notifications -> {
                message.setText(R.string.title_notifications)
                return@OnItemSelectedListener true
            }
        }
        false
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    val name = device?.name
                    if (name != null) {
                        devices[device.address] = device
                        presenter.onBluetoothDeviceFound(device.address, name)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<BottomNavigationView>(R.id.navigation).setOnItemSelectedListener(onItemSelectedListener)

        ContextCompat.registerReceiver(this, receiver, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_EXPORTED)
        ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT),
                PERMISSIONS_REQUEST_BLUETOOTH)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            BluetoothAdapter.getDefaultAdapter()?.startDiscovery()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(receiver)
    }

    override fun onStart() {
        super.onStart()
        presenter.onViewAttached(this)
    }

    override fun onStop() {
        super.onStop()
        presenter.onViewDetached()
    }

    override fun showIterations(itrs: List<RTSlamInfoMsg>?) {
        // TODO: for now...
        val pose = itrs?.lastOrNull()?.bestPose
        if (pose != null) {
            message.setText(resources.getString(R.string.title_real_position, pose.x, pose.y, pose.theta))
        }
    }

    override fun createBTBond(address: String, pin: String) {
        val device = devices.get(address)
        device?.setPin(pin.toByteArray(charset("UTF-8")))
        device?.createBond()
    }
}
