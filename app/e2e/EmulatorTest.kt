package ca.joelathiessen.kaly2.android.e2e

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.concurrent.thread

/** Runs RobotAppTest on an emulator that's already on, then replays on this computer what the robot did. */
class EmulatorTest {
    private val APP = "ca.joelathiessen.kaly2.android"
    private val adb = System.getProperty("adb")
    private val home = File(System.getenv("TEST_TMPDIR"))

    private fun start(vararg command: String) = ProcessBuilder(*command).redirectErrorStream(true).start()

    private fun run(vararg command: String): String {
        val process = start(*command)
        val output = process.inputStream.bufferedReader().readText()
        assertEquals("${command.joinToString(" ")}\n$output", 0, process.waitFor())
        return output
    }

    @Test
    fun theAppFollowsTheRobotAndItsRunReplays() {
        val robot = start(System.getProperty("robot"))
        try {
            val robotSays = robot.inputStream.bufferedReader()
            generateSequence { robotSays.readLine() }.onEach { println(it) }.first { it == "ready" }
            thread(isDaemon = true) { robotSays.forEachLine { println(it) } }

            start(adb, "uninstall", APP).waitFor()
            run(adb, "install", System.getProperty("app"))
            run(adb, "install", "-r", System.getProperty("app.test"))
            val result = run(adb, "shell", "am", "instrument", "-w", "--no-window-animation",
                "$APP.e2e/androidx.test.runner.AndroidJUnitRunner")
            assertTrue(result + run(adb, "logcat", "-b", "crash", "-d"), result.contains("OK ("))
        } finally {
            robot.destroy()
        }

        run(adb, "shell", "am", "force-stop", APP)
        ProcessBuilder(adb, "exec-out", "run-as", APP, "cat", "kaly2db.mv.db")
            .redirectOutput(File(home, "kaly2db2.mv.db")).start().waitFor()
        val replay = run(System.getProperty("replay"), "--jvm_flag=-Duser.home=$home", "1")
        val (replayed, saved) = Regex("Replayed (\\d+) of (\\d+) saved steps exactly").find(replay)!!.destructured
        println("Replayed $replayed of $saved steps")
        // The app can be closed while it's saving its last step
        assertTrue(replay, saved.toInt() >= 20 && replayed.toInt() >= saved.toInt() - 1)
    }
}
