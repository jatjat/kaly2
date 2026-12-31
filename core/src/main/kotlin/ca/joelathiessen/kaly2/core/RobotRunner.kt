package ca.joelathiessen.kaly2.core

import ca.joelathiessen.util.itractor.ItrActorChannel

interface RobotRunner {
    fun start()
    fun step(): RobotCoreActedResults
    fun stop()
    fun applySettings(settings: SlamSettings)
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
