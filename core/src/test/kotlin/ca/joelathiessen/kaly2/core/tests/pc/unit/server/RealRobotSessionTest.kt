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

    private val TRIES_BEFORE_CONNECTING = 3
    // kaly2 looks every 10 ms if the sensor is turning
    private val SENSOR_TURN_NS = TimeUnit.MILLISECONDS.toNanos(50)

    /** Sends its lines as fast as kaly2 reads them. */
    private class FakeBluetooth(
        private val toRobot: StringWriter = StringWriter(),
        private val failedTries: Int = 0,
        nextLine: (Int) -> String
    ) : SerialConnectionCreator {
        private var tries = 0
        private val fromRobot = PipedWriter()
        private val reader = BufferedReader(PipedReader(fromRobot))

        init {
            thread(isDaemon = true) {
                var count = 0
                while (true) {
                    fromRobot.write(nextLine(count++) + "\n")
                    fromRobot.flush()
                }
            }
        }

        override fun createConnection() = if (tries++ < failedTries) null else object : SerialConnection {
            override val outputWriter = BufferedWriter(toRobot)
            override val inputReader = reader
            override fun close() {}
        }
    }

    @Test
    fun aRealRobotRunsAndItsSavedRunReplays() {
        // The fake EV3 turns its sensor only when told to
        val toRobot = StringWriter()
        var charactersSeen = 0
        var turningUntil = System.nanoTime()
        val robot = FakeBluetooth(toRobot, TRIES_BEFORE_CONNECTING) {
            val newCommands = toRobot.buffer.substring(charactersSeen)
            charactersSeen += newCommands.length
            if (newCommands.contains("RobotSpinner")) turningUntil = System.nanoTime() + SENSOR_TURN_NS
            """{"steerAngle":0.0,"sensorAngle":0.0,"sensorSpinning":${System.nanoTime() < turningUntil},"travelAngle":0.01,"travelSpeed":0.0}"""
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
