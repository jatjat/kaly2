package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.ev3.SerialConnection
import ca.joelathiessen.kaly2.core.ev3.SerialConnectionCreator
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.server.KalyServer
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.PipedReader
import java.io.PipedWriter
import java.io.StringWriter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class RealRobotSessionTest {
    private val STEPS = 8L

    private class FakeBluetooth(
        private val toRobot: StringWriter = StringWriter(),
        private val connectsAfterMs: Long = 0,
        nextLine: (Int) -> String
    ) : SerialConnectionCreator {
        private val firstTry by lazy { System.nanoTime() }
        private val fromRobot = PipedWriter()
        private val reader = BufferedReader(PipedReader(fromRobot))

        init {
            thread(isDaemon = true) {
                var count = 0
                while (true) {
                    fromRobot.write(nextLine(count++) + "\n")
                    fromRobot.flush()
                    Thread.sleep(5) // a real robot takes time between its readings, too
                }
            }
        }

        override fun createConnection() = if (firstTry + connectsAfterMs * 1_000_000 > System.nanoTime()) null else object : SerialConnection {
            override val outputWriter = BufferedWriter(toRobot)
            override val inputReader = reader
            override fun close() {}
        }
    }

    @Test
    fun aRealRobotRunsAndItsSavedRunReplays() {
        // The pretend EV3 turns its sensor only when told to
        val toRobot = StringWriter()
        var timesAsked = 0
        var linesSpinning = 0
        val robot = FakeBluetooth(toRobot, connectsAfterMs = 300) {
            val asked = toRobot.toString().split("RobotSpinner").size - 1
            if (asked > timesAsked) {
                timesAsked = asked
                linesSpinning = 10
            }
            """{"steerAngle":0.0,"sensorAngle":0.0,"sensorSpinning":${linesSpinning-- > 0},"travelAngle":0.01,"travelSpeed":0.0}"""
        }
        val sensor = FakeBluetooth { "${50 + it % 7}.0" }
        val server = KalyServer(null, robot, sensor, PersistentStorage.DbInitTypes.IN_MEMORY_DB, minRealStepTime = 0)

        val session = server.inprocessAPI.getRobotSession(isReal = true)!!
        val steps = CountDownLatch(STEPS.toInt())
        val handler = { _: Any, msg: RTMsg -> if (msg.msg is RobotCoreActedResults) steps.countDown() }
        session.subscribeToRTEvents(handler)
        session.startRobot()
        assertTrue("the robot takes steps", steps.await(30, TimeUnit.SECONDS))
        session.unsubscribeFromRTEvents(handler)

        assertTrue("the robot is told to spin its sensor", toRobot.toString().contains("RobotSpinner"))
        assertTrue("the robot is told to drive", toRobot.toString().contains("RobotPilot"))

        var replayed = 0
        val replayer = KalyServer(dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB, dropTablesFirst = false)
            .configureRealFactory(robot, sensor).makeReplayer(session.sid)
        assertNull(replayer.firstDifference { if (it.subconcResults.measurements.isNotEmpty()) replayed++ })
        assertTrue("the replay had the robot's readings", replayed > 0)
    }
}
