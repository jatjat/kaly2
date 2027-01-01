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
import org.junit.Assert.fail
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
    private val LAST_POSITIONS = 12
    private val ROBOT_AND_SENSOR = 2
    private val SECONDS_FOR_SEVERAL_STEPS = 1L
    private val MS_BETWEEN_LOOKS = 75L
    private val MAX_ANIMATION_MS = 1500L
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
            if (System.nanoTime() >= giveUp) fail("waited $seconds s for $what, but the screen shows: ${textsOnScreen()}")
            answerPairingQuestions()
            Thread.sleep(MS_BETWEEN_LOOKS) // until the next look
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
        // pressHome waits for the screen to change, which it doesn't if the phone already shows the home screen
        if (phone.currentPackageName != phone.launcherPackageName) phone.pressHome()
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

        // Waits for each of Android's animations to end. Otherwise the list of recent apps can still appear
        // after the app is opened again, and cover it
        phone.pressHome()
        phone.waitForIdle(MAX_ANIMATION_MS)
        phone.pressRecentApps()
        phone.waitForIdle(MAX_ANIMATION_MS)
        phone.pressBack()
        phone.waitForIdle(MAX_ANIMATION_MS)
        val context = InstrumentationRegistry.getInstrumentation().context
        context.startActivity(context.packageManager.getLaunchIntentForPackage(APP)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        stillFollowsTheRobot("after coming back to the app")

        waitUntil("the app to be connected to the robot and its sensor", 60) { connections() == ROBOT_AND_SENSOR }
        robot("off")
        waitUntil("the app to lose the robot and its sensor", 60) { connections() == 0 }
        waitUntil("the position to stop changing", 60) { !changesWithin(SECONDS_FOR_SEVERAL_STEPS) }
        robot("on")
        stillFollowsTheRobot("after the robot was switched off and on")

        // EmulatorTest replays this run afterwards, and needs at least 20 steps
        val positions = HashSet<String>()
        waitUntil("$LAST_POSITIONS more positions", 120) {
            val position = message()
            if (position.startsWith(POSITION)) positions.add(position)
            positions.size > LAST_POSITIONS
        }
    }

    /** How many Bluetooth connections the app has now. The app logs each one that it makes or loses. */
    private fun connections(): Int {
        val app = phone.executeShellCommand("pidof $APP").trim()
        val log = phone.executeShellCommand("logcat -d --pid=$app -s System.out").lines()
        return log.count { it.contains("Connected to ") } - log.count { it.contains("Lost the connection") }
    }

    private fun changesWithin(seconds: Long): Boolean {
        val before = message()
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (System.nanoTime() < giveUp) {
            val now = message()
            if (now.startsWith(POSITION) && now != before) return true
            Thread.sleep(MS_BETWEEN_LOOKS) // until the next look
        }
        return false
    }

    private fun stillFollowsTheRobot(afterWhat: String) = waitUntil("new positions $afterWhat", 90) { changesWithin(5) }
}
