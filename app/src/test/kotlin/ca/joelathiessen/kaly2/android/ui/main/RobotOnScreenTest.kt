package ca.joelathiessen.kaly2.android.ui.main

import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ca.joelathiessen.kaly2.android.AndroidApp
import ca.joelathiessen.kaly2.android.FakeBluetoothDevice
import ca.joelathiessen.kaly2.android.FakeRobot
import ca.joelathiessen.kaly2.android.R
import ca.joelathiessen.kaly2.android.allowBluetooth
import ca.joelathiessen.kaly2.android.waitUntil
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** This is one long test, because two would run in the same process and share a robot. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], shadows = [FakeBluetoothDevice::class])
class RobotOnScreenTest {
    private val POSITIONS_AFTER_ROTATING = 5

    private val app = ApplicationProvider.getApplicationContext<AndroidApp>()

    private fun ActivityScenario<MainActivity>.message(): String {
        var text = ""
        onActivity { text = it.findViewById<TextView>(R.id.message).text.toString() }
        return text
    }

    private fun ActivityScenario<MainActivity>.clear() = onActivity { it.findViewById<TextView>(R.id.message).text = "waiting" }

    private fun ActivityScenario<MainActivity>.waitForPosition(what: String) =
        waitUntil(what) { message().startsWith("Current best position estimate: (") }

    private fun letTheAppCatchUp() {
        Thread.sleep(1000)
        shadowOf(app.mainLooper).idle()
    }

    @Test
    fun showsWhereTheRobotIsEvenAfterRotatingThePhoneOrLosingTheRobot() {
        allowBluetooth()
        val robot = FakeRobot()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.waitForPosition("the robot's position")
            waitUntil("the robot to be told to look around and drive") {
                robot.commands.contains("RobotSpinner") && robot.commands.contains("RobotPilot")
            }

            scenario.recreate()
            // The screen has to keep following the robot, so one position isn't enough
            repeat(POSITIONS_AFTER_ROTATING) { seen ->
                scenario.clear()
                scenario.waitForPosition("its position after rotating the phone, after $seen others")
            }

            robot.switchOff()
            letTheAppCatchUp()
            scenario.clear()
            letTheAppCatchUp()
            assertEquals("the robot is off", "waiting", scenario.message())

            robot.switchOn()
            scenario.waitForPosition("its position after it's back on")
        }
        robot.switchOff()
    }
}
