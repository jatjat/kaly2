package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.simulation.SimRobotFactory
import org.joda.time.DateTime
import java.util.Random

class SimRobotSessionFactory(
    private val simRobotFactory: SimRobotFactory,
    private val persistentStorage: PersistentStorage,
    private val seed: Long? = null
) : RobotSessionFactory {
    private val ROBOT_NAME = "simRobot"
    private val MAP_NAME = "defaultMap"

    override fun makeRobotSession(sid: Long?, sessionStoppedWithNoSubscribersHandler: (stopSid: Long) -> Unit): RobotSessionFactoryResult {
        val currentDate = DateTime()
        val sessionSeed = seed ?: Random().nextLong()

        val robotStorage = persistentStorage.getOrMakeRobotStorage(sid, ROBOT_NAME, false, MAP_NAME, currentDate, sessionSeed)

        if (robotStorage == null) {
            if (sid != null) {
                val serverAddress = persistentStorage.getServerAddress(sid)
                if (serverAddress != null) {
                    return RobotSessionFactoryResult.RemoteRobotSessionAddress(serverAddress)
                }
            }
            return RobotSessionFactoryResult.RobotSessionCreationError()
        } else {
            println("Robot ${robotStorage.sid} has seed $sessionSeed")
            val robot = simRobotFactory.makeRobot(sessionSeed, robotStorage)

            return RobotSessionFactoryResult.LocalRobotSession(RobotSession(robotStorage.sid,
                    sessionStoppedWithNoSubscribersHandler, robot.start, robotStorage, robot.runner))
        }
    }
}
