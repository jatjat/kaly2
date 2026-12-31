package ca.joelathiessen.kaly2.core.recording

import ca.joelathiessen.kaly2.core.RobotActors
import ca.joelathiessen.kaly2.core.RobotRunner
import ca.joelathiessen.kaly2.core.SlamSettings
import ca.joelathiessen.util.itractor.ItrActorThreadedHost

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
