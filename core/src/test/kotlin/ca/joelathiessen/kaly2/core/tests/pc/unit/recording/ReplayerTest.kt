package ca.joelathiessen.kaly2.core.tests.pc.unit.recording

import ca.joelathiessen.kaly2.core.RobotActors
import ca.joelathiessen.kaly2.core.RobotCoreActed
import ca.joelathiessen.kaly2.core.ThreadedRunner
import ca.joelathiessen.kaly2.core.featuredetector.SplitAndMerge
import ca.joelathiessen.kaly2.core.map.GlobalMap
import ca.joelathiessen.kaly2.core.map.MapTree
import ca.joelathiessen.kaly2.core.odometry.AccurateSlamOdometry
import ca.joelathiessen.kaly2.core.odometry.CarModel
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.persistence.RobotStorage
import ca.joelathiessen.kaly2.core.planner.GlobalPathPlanner
import ca.joelathiessen.kaly2.core.planner.linear.LinearPathSegmentRootFactory
import ca.joelathiessen.kaly2.core.recording.ActorTurns
import ca.joelathiessen.kaly2.core.recording.RecordedChannel
import ca.joelathiessen.kaly2.core.recording.RecordedRobot
import ca.joelathiessen.kaly2.core.recording.ReplayedChannel
import ca.joelathiessen.kaly2.core.recording.Replayer
import ca.joelathiessen.kaly2.core.server.SlamSettings
import ca.joelathiessen.kaly2.core.slam.FastSLAM
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.slam.NNDataAssociator
import ca.joelathiessen.kaly2.core.subconscious.LocalPlanner
import ca.joelathiessen.kaly2.core.subconscious.RobotPilot
import ca.joelathiessen.kaly2.core.subconscious.SimulatedPilot
import ca.joelathiessen.kaly2.core.subconscious.SubconsciousActed
import ca.joelathiessen.kaly2.core.subconscious.sensor.Kaly2Sensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.SimSensor
import ca.joelathiessen.kaly2.core.subconscious.sensor.SimSpinner
import ca.joelathiessen.kaly2.core.subconscious.sensor.Spinnable
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.itractor.ItrActorChannel
import lejos.robotics.geometry.Point
import org.joda.time.DateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ReplayerTest {
    private val SEED = 7L
    private val STEPS = 30
    private val ORDERS = 1L..10L
    private val STEPS_IN_ORDER = 60
    private val ROOM = 200
    private val MAX_ROT = 1f
    private val MAX_DIST = 20f
    private val start = RobotPose(0, 0f, ROOM / 2f, ROOM / 2f, 0f)

    companion object {
        private var recorded: RobotStorage? = null
        private val recordedInOrder = HashMap<Long, RobotStorage>()
    }

    private val storage: RobotStorage
        get() = recorded ?: recordARunOnThreeThreads().also { recorded = it }

    private fun storage(order: Long) = recordedInOrder.getOrPut(order) { recordARunInOrder(order) }

    private fun <Channel : ItrActorChannel> actors(
        seed: Long,
        pilot: RobotPilot,
        sensor: Kaly2Sensor,
        spinner: Spinnable,
        savesTo: RobotStorage?,
        makeChannel: (String) -> Channel
    ): RobotActors<Channel> {
        val localPlanner = LocalPlanner(0f, 0.017f, 1f, 5f, 1000f, 2f)
        val slam = FastSLAM(start, CarModel(seed), NNDataAssociator(10f), FastUnbiasedResampler(seed), 20, 1f, 0.01f, 0.2f)
        val planner = GlobalPathPlanner(LinearPathSegmentRootFactory(), MapTree(), 2f, 400f, 20f, start, start, 20, seed)
        return RobotActors(
            SubconsciousActed(pilot, AccurateSlamOdometry(start), localPlanner, sensor, spinner, ArrayList(), 0, 0),
            RobotCoreActed(start, slam, SplitAndMerge(10f, 0.3f, 1f), GlobalMap(2f, 2f, 10), savesTo),
            planner,
            makeChannel
        )
    }

    private fun makeStorage() = PersistentStorage("localhost", dbInit = PersistentStorage.DbInitTypes.IN_MEMORY_DB)
        .makeRobotStorage("robot", true, "map", DateTime(), SEED)

    private fun recordedActors(storage: RobotStorage): RobotActors<RecordedChannel> {
        val room = Array(ROOM) { x -> Array(ROOM) { y ->
            if (x == 0 || y == 0 || x == ROOM - 1 || y == ROOM - 1) Point(x.toFloat(), y.toFloat()) else null
        } }
        val pilot = SimulatedPilot(0.01f, 0.01f, 2f, start, MAX_ROT, MAX_DIST)
        val spinner = SimSpinner(0f, 2 * FloatMath.PI, 0.0174533f)
        val sensor = SimSensor(room, ROOM, ROOM, 500f, 0.01f, 0.001f, spinner, pilot)
        return actors(SEED, pilot, sensor, spinner, storage) { RecordedChannel(it, storage) }
    }

    private fun recordARunOnThreeThreads(): RobotStorage {
        val storage = makeStorage()
        val runner = ThreadedRunner(recordedActors(storage))

        runner.start()
        repeat(STEPS / 3) { runner.step() }
        runner.applySettings(SlamSettings(30, 0.02f, 0.5f))
        repeat(STEPS / 3) { runner.step() }
        runner.stop()
        runner.start()
        repeat(STEPS / 3) { runner.step() }
        runner.stop()
        storage.releaseSessionHistory()
        return storage
    }

    /**
     * On threads, how busy the computer is decides which actor goes next. Here a seed decides, so even an unlikely order
     * is the same every time.
     */
    private fun recordARunInOrder(order: Long): RobotStorage {
        val storage = makeStorage()
        val actors = recordedActors(storage)
        val random = Random(order)
        var steps = 0
        while (steps < STEPS_IN_ORDER) {
            val ready = listOfNotNull(
                actors.subconscious,
                actors.planner.takeUnless { actors.plannerInput.isEmpty() },
                actors.robotCore.takeUnless { actors.robotCoreInput.isEmpty() }
            )
            ready[random.nextInt(ready.size)].turn()
            while (!actors.output.isEmpty()) {
                actors.takeResults()
                steps++
            }
        }
        listOf(actors.subconscInput, actors.plannerInput, actors.robotCoreInput).forEach { it.save() }
        storage.releaseSessionHistory()
        return storage
    }

    private fun replayer(
        seed: Long,
        storage: RobotStorage = this.storage,
        maxSteps: Int = Int.MAX_VALUE,
        turns: (String) -> List<ActorTurns> = { storage.getTurns(it) }
    ): Replayer {
        val steps = storage.getIterations(0, Long.MAX_VALUE).sortedBy { it.itrNum }.take(maxSteps)
        val robot = RecordedRobot(steps, MAX_ROT, MAX_DIST)
        val actors = actors(seed, robot, robot, robot, null) { ReplayedChannel(turns(it)) }
        storage.getSettings().forEach { actors.robotCoreInput.addMsg(it) }
        return Replayer(actors, robot, steps)
    }

    @Test
    fun replaysEveryStepExactly() {
        val replayer = replayer(SEED)

        assertNull(replayer.firstDifference())
        assertEquals("every saved step", storage.getIterations(0, Long.MAX_VALUE).size, replayer.stepsReplayed)
        assertTrue(replayer.stepsReplayed >= STEPS)
    }

    @Test
    fun replaysAnyOrderOfTurnsExactly() = ORDERS.forEach { order ->
        val replayer = replayer(SEED, storage(order))

        assertNull("order $order", replayer.firstDifference())
        assertTrue("order $order replayed ${replayer.stepsReplayed} steps", replayer.stepsReplayed >= STEPS_IN_ORDER)
    }

    @Test
    fun stopsAtTheEndOfARunThatWasCutOff() = ORDERS.forEach { order ->
        var stepsFinished = 0
        val replayer = replayer(SEED, storage(order), maxSteps = 30) { actor ->
            val turns = storage(order).getTurns(actor).flatMap { turn -> List(turn.times) { ActorTurns(turn.msgs, 1) } }
            when (actor) {
                // The sensor had started step 31
                "Subconscious" -> turns.take(30) + ActorTurns(emptyList(), 1)
                // SLAM hadn't finished step 30
                "RobotCore" -> turns.takeWhile { turn ->
                    val more = turn.msgs.count { it == "SubconscRsltsMsg" }
                    (stepsFinished + more < 30).also { if (it) stepsFinished += more }
                }
                else -> turns
            }
        }

        assertNull("order $order", replayer.firstDifference())
        assertTrue("order $order", stepsFinished > 0)
        assertEquals("order $order", stepsFinished, replayer.stepsReplayed)
    }

    @Test
    fun recordsAllTheMessagesARobotUses() {
        val taken = listOf("Subconscious", "Planner", "RobotCore").associateWith { actor -> storage.getTurns(actor).flatMap { it.msgs }.toSet() }

        assertEquals(setOf("PlannerManeuversMsg", "SlamPoseMsg", "StopMsg"), taken["Subconscious"])
        assertEquals(setOf("ReqPlannerManeuvers", "PlanFromMsg", "PlanToMsg", "StopMsg"), taken["Planner"])
        assertEquals(setOf("PlannerManeuversMsg", "PlannerPathsMsg", "SubconscRsltsMsg", "SlamSettings", "StopMsg"), taken["RobotCore"])
    }

    @Test
    fun noticesARunThatIsNotTheSame() {
        assertNotNull(replayer(SEED + 1).firstDifference())
    }
}
