package ca.joelathiessen.kaly2.android.e2e

import ca.joelathiessen.kaly2.proto.SessionServiceGrpc
import ca.joelathiessen.kaly2.proto.SubscribeNewRequest
import io.grpc.Grpc
import io.grpc.InsecureChannelCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Runs RobotAppTest on an emulator that's already on, replays on this computer what the robot did, then watches one
 * of the phone's simulated robots from here.
 */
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
    fun theAppFollowsTheRobotItsRunReplaysAndOthersCanWatch() {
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
        ProcessBuilder(adb, "exec-out", "run-as", APP, "cat", "kaly2db3.mv.db")
            .redirectOutput(File(home, "kaly2db3.mv.db")).start().waitFor()
        val replay = run(System.getProperty("replay"), "--jvm_flag=-Duser.home=$home", "1")
        val (replayed, saved) = Regex("Replayed (\\d+) of (\\d+) saved steps exactly").find(replay)!!.destructured
        println("Replayed $replayed of $saved steps")
        // The app can be closed while it's saving its last step
        assertTrue(replay, saved.toInt() >= 20 && replayed.toInt() >= saved.toInt() - 1)

        run(adb, "shell", "am", "start", "-W", "-n", "$APP/$APP.ui.main.MainActivity")
        val port = run(adb, "forward", "tcp:0", "tcp:50051").trim().toInt()
        val phone = Grpc.newChannelBuilderForAddress("localhost", port, InsecureChannelCredentials.create()).build()
        try {
            val steps = SessionServiceGrpc.newBlockingStub(phone).withWaitForReady().withDeadlineAfter(2, TimeUnit.MINUTES)
                .subscribeNew(SubscribeNewRequest.getDefaultInstance())
            val start = steps.next().iteration.truePose
            var now = start
            while (now == start) now = steps.next().iteration.truePose
            println("The phone's robot drove from ${start.x}, ${start.y} to ${now.x}, ${now.y}")
        } finally {
            phone.shutdownNow()
        }
    }
}
