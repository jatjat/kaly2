package ca.joelathiessen.kaly2.android.e2e

import ca.joelathiessen.kaly2.proto.SessionServiceGrpc
import ca.joelathiessen.kaly2.proto.SubscribeNewRequest
import io.grpc.Grpc
import io.grpc.InsecureChannelCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Runs RobotAppTest on an emulator that's already on, replays on this computer what the robot did, and watches one
 * of the phone's simulated robots from here.
 */
class EmulatorTest {
    private val APP = "ca.joelathiessen.kaly2.android"
    private val adb = System.getProperty("adb")
    private val home = File(System.getenv("TEST_TMPDIR"))

    private val started = System.nanoTime()
    private fun log(message: String) {
        val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        println("${ms}ms $message")
    }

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
            start(adb, "uninstall", APP).waitFor()
            run(adb, "install", System.getProperty("app"))
            run(adb, "install", "-r", System.getProperty("app.test"))

            log("Installed both APKs")
            val robotSays = robot.inputStream.bufferedReader()
            generateSequence { robotSays.readLine() }.onEach { log(it) }.first { it == "ready" }
            thread(isDaemon = true) { robotSays.forEachLine { log(it) } }

            val result = run(adb, "shell", "am", "instrument", "-w", "--no-window-animation",
                "$APP.e2e/androidx.test.runner.AndroidJUnitRunner")
            if (!result.contains("OK (")) {
                throw AssertionError(result + run(adb, "logcat", "-b", "crash", "-d"))
            }
            log("Completed the on-device test")
        } finally {
            robot.destroy()
        }

        run(adb, "shell", "am", "force-stop", APP)
        ProcessBuilder(adb, "exec-out", "run-as", APP, "cat", "kaly2db3.mv.db")
            .redirectOutput(File(home, "kaly2db3.mv.db")).start().waitFor()
        // The replay reads this computer's copy of the database, so the app can run on the phone at the same time
        val replay = CompletableFuture.runAsync { checkReplay() }
        try {
            watchPhoneRobot()
            run(adb, "shell", "am", "force-stop", APP)
        } finally {
            replay.join()
        }
    }

    private fun checkReplay() {
        val replay = run(System.getProperty("replay"), "--jvm_flag=-Duser.home=$home", "1")
        val (replayed, saved) = Regex("Replayed (\\d+) of (\\d+) saved steps exactly").find(replay)!!.destructured
        log("Replayed $replayed of $saved steps")
        // The app can be closed while it's saving its last step
        assertTrue(replay, saved.toInt() >= 20 && replayed.toInt() >= saved.toInt() - 1)
    }

    private fun watchPhoneRobot() {
        run(adb, "shell", "am", "start", "-W", "-n", "$APP/$APP.ui.main.MainActivity")
        val port = run(adb, "forward", "tcp:0", "tcp:50051").trim().toInt()
        val phone = Grpc.newChannelBuilderForAddress("localhost", port, InsecureChannelCredentials.create()).build()
        try {
            val steps = SessionServiceGrpc.newBlockingStub(phone).withWaitForReady().withDeadlineAfter(2, TimeUnit.MINUTES)
                .subscribeNew(SubscribeNewRequest.getDefaultInstance())
            val start = steps.next().iteration.truePose
            var now = start
            while (now == start) now = steps.next().iteration.truePose
            log("The phone's robot drove from ${start.x}, ${start.y} to ${now.x}, ${now.y}")
        } finally {
            phone.shutdownNow()
        }
    }
}
