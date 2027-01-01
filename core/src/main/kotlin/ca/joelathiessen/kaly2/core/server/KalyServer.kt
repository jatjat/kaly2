package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.persistence.PersistentStorage
import ca.joelathiessen.kaly2.core.ev3.SerialConnectionCreator
import ca.joelathiessen.kaly2.core.simulation.configureSimRobotFactory
import ca.joelathiessen.util.image.AndroidJVMImage
import ca.joelathiessen.util.isAndroid
import io.grpc.Grpc
import io.grpc.InsecureServerCredentials
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class KalyServer(
    mapImage: AndroidJVMImage? = null,
    robotSerialConnectionCreator: SerialConnectionCreator? = null,
    sensorSerialConnectionCreator: SerialConnectionCreator? = null,
    private val dbInit: PersistentStorage.DbInitTypes = if (isAndroid()) PersistentStorage.DbInitTypes.ANDROID_FILE_DB
        else PersistentStorage.DbInitTypes.FILE_DB,
    private val seed: Long = DEFAULT_SEED,
    private val dropTablesFirst: Boolean = true,
    // At most one simulated step per 25 ms (up to 40 a second, faster than the old demo's 30)
    // instead of one per 160 ms like the EV3's sensor, so the web demo moves smoothly
    private val minSimStepTime: Long = DEFAULT_MIN_SIM_STEP_TIME,
    private val minRealStepTime: Long = DEFAULT_MIN_REAL_STEP_TIME
) {

    val robotSessionManager: RobotSessionManager

    val inprocessAPI: ApplicationAPI

    val PORT = 50051
    val MIN_PING_SECONDS = 10L
    val ERR_SLEEP = 5000L

    companion object {
        private const val DEFAULT_MIN_SIM_STEP_TIME = 25L
        private const val DEFAULT_MIN_REAL_STEP_TIME = 160L
        private const val DEFAULT_SEED = 1L

        @JvmStatic
        fun main(args: Array<String>) {
            KalyServer(
                seed = System.getProperty("kaly2.seed")?.toLong() ?: DEFAULT_SEED,
                minSimStepTime = System.getProperty("kaly2.minStepTime")?.toLong() ?: DEFAULT_MIN_SIM_STEP_TIME
            ).serve()
        }
    }

    init {
        var realRobotSessionFactory: RealRobotSessionFactory? = null
        if (robotSerialConnectionCreator != null && sensorSerialConnectionCreator != null) {
            realRobotSessionFactory = configureRealFactory(robotSerialConnectionCreator, sensorSerialConnectionCreator)
        }
        robotSessionManager = RobotSessionManager(realRobotSessionFactory, configureSimFactory(mapImage))
        inprocessAPI = ApplicationAPI(robotSessionManager)
    }

    fun serve() {
        thread(name = "KalyServerWrapper") {
            while (true) {
                try {
                    val server = Grpc.newServerBuilderForPort(PORT, InsecureServerCredentials.create())
                        .addService(KalySessionService(robotSessionManager))
                        // The website checks every 15 seconds that kaly2 is still there
                        .permitKeepAliveTime(MIN_PING_SECONDS, TimeUnit.SECONDS)
                        .build()
                        .start()
                    println("Serving gRPC on port ${server.port}")
                    server.awaitTermination()
                } catch (e: Throwable) {
                    e.printStackTrace(System.err)
                    Thread.sleep(ERR_SLEEP)
                }
            }
        }
    }

    fun configureSimFactory(mapImage: AndroidJVMImage?): SimRobotSessionFactory {
        val uniqueServerName = if (isAndroid()) "Android" else ({
            val ipAddress = byteArrayOf(127, 0, 0, 1)
            val address = InetAddress.getByAddress(ipAddress)

            address.canonicalHostName
        }())

        val persistentStorage = PersistentStorage(uniqueServerName, dbInit = dbInit, dropTablesFirst = dropTablesFirst)
        return SimRobotSessionFactory(configureSimRobotFactory(mapImage, minSimStepTime), persistentStorage, seed)
    }

    fun configureRealFactory(robotConnectionCreator: SerialConnectionCreator, sensorConnectionCreator: SerialConnectionCreator): RealRobotSessionFactory {
        val WHEEL_RADIUS = 10.0f
        val WHEEL_BASE = 20.0f
        val MAX_DRIVE_ANGLE = 1f
        val MAX_SPEED_RADS_PER_SECOND = 2.0f
        val MAX_ROT = 1.0f
        val DIST_TO_SPEED_CONV = 10.0f
        val ROBOT_SIZE = 5.0f

        val LINE_THRESHOLD = 10.0f
        val CHECK_WITHIN_ANGLE = 0.3f
        val MAX_RATIO = 1.0f

        val MAX_SENSOR_RANGE = 500.0f

        val DEFAULT_NUM_PARTICLES = 20
        val DEFAULT_DIST_VARIANCE = 1.0f
        val DEFAULT_ANG_VARIANCE = 0.01f

        val MIN_WIDTH = 400.0f

        val OBS_SIZE = 2f
        val SEARCH_DIST = MIN_WIDTH
        val GBL_PTH_PLN_STEP_DIST = 20f
        val GBL_PTH_PLN_ITRS = 100

        val LCL_PLN_ROT_STEP = 0.017f
        val LCL_PLN_DIST_STEP = 1f
        val LCL_PLN_GRID_STEP = 5f
        val LCL_PLN_GRID_SIZE = 2 * MAX_SENSOR_RANGE

        val MAP_REMOVE_INVALID_OBS_INTERVAL = 10

        // The EV3's wait between sensor readings
        val SAMPLE_WAIT_TIME = 10L

        val uniqueServerName = if (isAndroid()) "Android" else ({
            val ipAddress = byteArrayOf(127, 0, 0, 1)
            val address = InetAddress.getByAddress(ipAddress)

            address.canonicalHostName
        }())

        val persistentStorage = PersistentStorage(uniqueServerName, dbInit = dbInit, dropTablesFirst = dropTablesFirst)
        return RealRobotSessionFactory(WHEEL_RADIUS, WHEEL_BASE, MAX_DRIVE_ANGLE, MAX_SPEED_RADS_PER_SECOND, ROBOT_SIZE,
                MAX_ROT, DIST_TO_SPEED_CONV, DEFAULT_NUM_PARTICLES, DEFAULT_DIST_VARIANCE, DEFAULT_ANG_VARIANCE,
                MAX_SENSOR_RANGE, LINE_THRESHOLD, CHECK_WITHIN_ANGLE, MAX_RATIO, LCL_PLN_ROT_STEP, LCL_PLN_DIST_STEP,
                LCL_PLN_GRID_STEP, LCL_PLN_GRID_SIZE, OBS_SIZE, SEARCH_DIST, GBL_PTH_PLN_STEP_DIST, GBL_PTH_PLN_ITRS,
                MAP_REMOVE_INVALID_OBS_INTERVAL, minRealStepTime, SAMPLE_WAIT_TIME, persistentStorage,
                robotConnectionCreator, sensorConnectionCreator, seed)
    }
}
