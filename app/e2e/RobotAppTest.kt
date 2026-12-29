package ca.joelathiessen.kaly2.android.e2e

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** Taps through the installed app like a person. pretend_robot.py plays the robot. */
@RunWith(AndroidJUnit4::class)
class RobotAppTest {
    private val APP = "ca.joelathiessen.kaly2.android"
    private val POSITION = "Current best position estimate: ("
    private val phone = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /** Sends a word to the pretend robot. 10.0.2.2 is the computer the emulator runs on. */
    private fun robot(word: String) = Socket("10.0.2.2", 8123).use {
        it.getOutputStream().write("$word\n".toByteArray())
        it.getInputStream().bufferedReader().readLine()
    }

    private fun textOf(selector: BySelector): String? = try {
        phone.findObject(selector)?.text
    } catch (redrawn: StaleObjectException) {
        null
    }

    private fun tap(selector: BySelector): Boolean = try {
        phone.findObject(selector)?.click() != null
    } catch (redrawn: StaleObjectException) {
        false
    }

    // Looks at the tab itself, because the robot's position replaces the title at the top
    private fun isOnTab(tab: String) = phone.hasObject(By.res(APP, "navigation_$tab").selected(true))

    private fun message() = textOf(By.res(APP, "message")).orEmpty()

    private fun textsOnScreen() = try {
        phone.findObjects(By.text(Pattern.compile(".+"))).map { it.text }
    } catch (redrawn: StaleObjectException) {
        emptyList()
    }

    private fun waitUntil(what: String, seconds: Long, isTrue: () -> Boolean) {
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!isTrue()) {
            assertTrue("waited $seconds s for $what, but the screen shows: ${textsOnScreen()}", System.nanoTime() < giveUp)
            answerPairingQuestions()
            Thread.sleep(200)
        }
    }

    /** Android asks for a PIN when it pairs with the robot, and again for its sensor. */
    private fun answerPairingQuestions() {
        val pin = phone.findObject(By.pkg("com.android.settings").clazz("android.widget.EditText")) ?: return
        try {
            pin.text = "1234"
        } catch (redrawn: StaleObjectException) {
            return
        }
        tap(By.res("android", "button1"))
    }

    @Before
    fun startTheApp() {
        // Don't wait for the screen to stop changing, because the robot's position never does
        Configurator.getInstance().waitForIdleTimeout = 0
        phone.setOrientationNatural()
        phone.pressHome()
        val context = InstrumentationRegistry.getInstrumentation().context
        context.startActivity(context.packageManager.getLaunchIntentForPackage(APP)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    @Test
    fun findsThePairsWithAndFollowsTheRobot() {
        val allow = By.res(Pattern.compile("com[.].*permissioncontroller:id/permission_allow_button"))
        waitUntil("the question about nearby devices", 60) { phone.hasObject(allow) }
        val packages = InstrumentationRegistry.getInstrumentation().context.packageManager
        waitUntil("the app to be allowed to use Bluetooth", 60) {
            tap(allow)
            packages.checkPermission(Manifest.permission.BLUETOOTH_SCAN, APP) == PackageManager.PERMISSION_GRANTED
        }
        waitUntil("the Home tab", 60) { isOnTab("home") }
        val topBar = phone.findObject(By.res(APP, "action_bar")).visibleBounds
        val text = phone.findObject(By.res(APP, "message")).visibleBounds
        assertTrue("the text at $text is below the top bar at $topBar", text.top >= topBar.bottom)
        for (tab in listOf("dashboard", "notifications", "home")) {
            waitUntil("the $tab tab", 60) {
                tap(By.res(APP, "navigation_$tab"))
                isOnTab(tab)
            }
        }

        waitUntil("the robot's position", 180) { message().startsWith(POSITION) }
        assertEquals("RobotPilot RobotSpinner", robot("sent"))
        val first = message()
        waitUntil("the robot to drive away from $first", 60) { message().startsWith(POSITION) && message() != first }

        phone.setOrientationLandscape()
        stillFollowsTheRobot("after turning the phone")

        phone.pressHome()
        phone.pressRecentApps()
        phone.pressBack()
        val context = InstrumentationRegistry.getInstrumentation().context
        context.startActivity(context.packageManager.getLaunchIntentForPackage(APP)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        stillFollowsTheRobot("after coming back to the app")

        robot("off")
        waitUntil("the position to stop changing", 60) { !changesWithin(5) }
        robot("on")
        stillFollowsTheRobot("after the robot was switched off and on")

        // EmulatorTest replays this run afterwards, and needs at least 20 steps
        val positions = HashSet<String>()
        waitUntil("25 more positions", 120) {
            positions.add(message())
            positions.size > 25
        }
    }

    private fun changesWithin(seconds: Long): Boolean {
        val before = message()
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (System.nanoTime() < giveUp) {
            val now = message()
            if (now.startsWith(POSITION) && now != before) return true
            Thread.sleep(200)
        }
        return false
    }

    private fun stillFollowsTheRobot(afterWhat: String) = waitUntil("new positions $afterWhat", 90) { changesWithin(5) }
}
