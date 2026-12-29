package ca.joelathiessen.kaly2.core

import ca.joelathiessen.kaly2.core.recording.RecordedChannel
import ca.joelathiessen.kaly2.core.server.SlamSettings
import ca.joelathiessen.util.itractor.ItrActorChannel
import ca.joelathiessen.util.itractor.ItrActorThreadedHost

interface RobotRunner {
    fun start()
    fun step(): RobotCoreActedResults
    fun stop()
    fun applySettings(settings: SlamSettings)
}

/** Runs a real robot's actors at the same time, and saves what they do for replaying. */
class ThreadedRunner(private val actors: RobotActors<RecordedChannel>) : RobotRunner {
    private val hosts = listOf(ItrActorThreadedHost(actors.subconscious, "Subconscious"), ItrActorThreadedHost(actors.planner, "Planner"),
            ItrActorThreadedHost(actors.robotCore, "RobotCore"))

    override fun start() = hosts.forEach { it.start() }

    override fun step() = actors.takeResults()

    override fun stop() {
        hosts.forEach { it.stop() }
        listOf(actors.subconscInput, actors.plannerInput, actors.robotCoreInput).forEach { it.save() }
    }

    override fun applySettings(settings: SlamSettings) = actors.robotCoreInput.addMsg(settings)
}

/** Runs a simulated robot's actors one after the other, so that the same seed always gives the same run. */
class TurnsRunner(private val actors: RobotActors<ItrActorChannel>, private val minStepTime: Long) : RobotRunner {
    private var nextStepTime = 0L

    override fun start() {}

    override fun step(): RobotCoreActedResults {
        val timeToSleep = nextStepTime - System.currentTimeMillis()
        if (timeToSleep > 0) {
            Thread.sleep(timeToSleep)
        }
        nextStepTime = System.currentTimeMillis() + minStepTime

        actors.subconscious.turn()
        actors.robotCore.turn()
        actors.planner.turn()
        return actors.takeResults()
    }

    override fun stop() {}

    override fun applySettings(settings: SlamSettings) = actors.robotCoreInput.addMsg(settings)
}
