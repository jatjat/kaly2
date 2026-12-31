package ca.joelathiessen.kaly2.core.persistence

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.featuredetector.Feature
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.persistence.tables.ActorTurnsTable
import ca.joelathiessen.kaly2.core.persistence.tables.FeatureTable
import ca.joelathiessen.kaly2.core.persistence.tables.SessionHistoryEntity
import ca.joelathiessen.kaly2.core.persistence.tables.SessionHistoryTable
import ca.joelathiessen.kaly2.core.persistence.tables.IterationTable
import ca.joelathiessen.kaly2.core.persistence.tables.MeasurementTable
import ca.joelathiessen.kaly2.core.persistence.tables.ParticleTable
import ca.joelathiessen.kaly2.core.persistence.tables.SlamSettingsTable
import ca.joelathiessen.kaly2.core.ActorTurns
import ca.joelathiessen.kaly2.core.MesSlamPair
import ca.joelathiessen.kaly2.core.RobotRecorder
import ca.joelathiessen.kaly2.core.SlamSettings
import ca.joelathiessen.kaly2.core.slam.Particle
import ca.joelathiessen.kaly2.core.subconscious.SimPilotPoses
import lejos.robotics.navigation.Pose
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.Types
import java.util.Properties
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future

class RobotStorage(
    val sid: Long,
    private val serverName: String,
    dbUser: String,
    dbPassword: String,
    dbUrl: String
) : RobotRecorder {
    private val MAX_INSERTS = 2000
    private val dbPool = Executors.newSingleThreadExecutor()!!
    private val jdbcConnection: Connection

    var released = false
        private set

    fun makeInsertSeq(tableName: String, columnNames: List<String>): Sequence<String> {
        val seq = sequence {
            val insertStr = "insert into $tableName(${columnNames.joinToString()}) values"
            val questionMarks = (0 until columnNames.size).map { "?" }
            val valStr = "(${questionMarks.joinToString()})"
            var insertQuery = insertStr + valStr
            yield(insertQuery + ";")
            while (true) {
                insertQuery = insertQuery + ", " + valStr
                yield(insertQuery + ";")
            }
        }
        return seq
    }

    open class BatchPSInsertableValue
    class LongInsertable(val value: Long) : BatchPSInsertableValue()
    class FloatInsertable(val value: Float) : BatchPSInsertableValue()

    class BatchPreparedStatement(val size: Int, val preparedStatement: PreparedStatement, var used: Boolean = false) {
        fun addBatch(valuesToInsert: List<BatchPSInsertableValue>) {
            valuesToInsert.forEachIndexed { index, ele ->
                when (ele) {
                    is LongInsertable -> {
                        preparedStatement.setLong(index + 1, ele.value)
                    }
                    is FloatInsertable -> {
                        preparedStatement.setDouble(index + 1, ele.value.toDouble())
                    }
                }
            }
            preparedStatement.addBatch()
            used = true
        }

        fun executeBatch() {
            preparedStatement.executeBatch()
        }
    }

    // expects batchPreparedStatement to be sorted by size descending:
    fun insertIntoTable(valuesToInsert: List<BatchPSInsertableValue>, batchPreparedStatement: List<BatchPreparedStatement>) {
        var remaining = valuesToInsert.size
        while (remaining > 0) {
            for (stmt in batchPreparedStatement) {
                while (remaining >= stmt.size) {
                    val prevRemaining = remaining
                    remaining -= stmt.size
                    val start = valuesToInsert.size - prevRemaining
                    val end = valuesToInsert.size - remaining
                    val valuesToInsertWithBatch = valuesToInsert.subList(start, end)
                    stmt.addBatch(valuesToInsertWithBatch)
                }
            }
        }

        batchPreparedStatement.forEach {
            if (it.used) {
                it.executeBatch()
            }
        }
    }

    private val itrStr = "insert into iterations(session_history, itr_num, itr_time, " +
            "slam_pose_x, slam_pose_y, slam_pose_heading, " +
            "real_pose_x, real_pose_y, real_pose_heading, " +
            "odo_pose_x, odo_pose_y, odo_pose_heading, " +
            "plan_angle, plan_distance) " +
            "values(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
    private val itrStmt: PreparedStatement

    private val measurementStatements: List<BatchPreparedStatement>
    private val particleStatements: List<BatchPreparedStatement>
    private val featureStatements: List<BatchPreparedStatement>

    init {
        transaction {
            SessionHistoryEntity.findById(sid)
                    ?: throw IllegalArgumentException("RobotStorage requires a sessionHistory row to already exist")
        }

        val props = Properties()
        props.put("user", dbUser)
        props.put("password", dbPassword)
        jdbcConnection = DriverManager.getConnection(dbUrl, props)
        jdbcConnection.autoCommit = false

        measurementStatements = addPreparedStatements(jdbcConnection, "measurements",
                arrayListOf("iteration", "mes_num", "mes_time", "distance", "angle",
                        "guessed_pose_x", "guessed_pose_y", "guessed_pose_heading",
                        "odo_pose_x", "odo_pose_y", "odo_pose_heading"
                ))

        particleStatements = addPreparedStatements(jdbcConnection, "particles",
                arrayListOf("iteration", "x", "y", "heading"))

        featureStatements = addPreparedStatements(jdbcConnection, "features",
                arrayListOf("iteration", "sensor_x", "sensor_y", "distance", "angle", "std_dev"))

        itrStmt = jdbcConnection.prepareStatement(itrStr, PreparedStatement.RETURN_GENERATED_KEYS)
    }

    private fun addPreparedStatements(connection: Connection, tableName: String, columnNames: List<String>): List<BatchPreparedStatement> {
        val statementSql = makeInsertSeq(tableName, columnNames)
        val statements = ArrayList<BatchPreparedStatement>()
        var numInserts = 1
        while (numInserts < MAX_INSERTS) {
            val stmt = statementSql.take(numInserts).last()

            val prepStmt = connection.prepareStatement(stmt)
            statements.add(BatchPreparedStatement(numInserts * columnNames.size, prepStmt))

            numInserts *= 2
        }
        return statements.reversed()
    }

    private fun <T> doIfNotReleased(toDo: () -> T): Future<T> {
        return dbPool.submit(Callable {
            if (released) {
                throw IllegalStateException("RobotStorage can only save to a sessionHistory that it has not released")
            }
            toDo()
        }) as Future<T>
    }

    override fun saveTimeStep(results: RobotCoreActedResults): Future<*> {
        val measurements = results.subconcResults.measurements
        val odoPose = results.subconcResults.pilotPoses.odoPose
        val realPose = (results.subconcResults.pilotPoses as? SimPilotPoses)?.realPose

        return doIfNotReleased {
            transaction {
                itrStmt.setLong(1, sid)
                itrStmt.setLong(2, results.numItrs)
                itrStmt.setLong(3, results.timestamp)

                val plan = results.subconcResults.plan
                listOf(results.slamPose.x, results.slamPose.y, results.slamPose.heading,
                        realPose?.x, realPose?.y, realPose?.heading,
                        odoPose.x, odoPose.y, odoPose.heading,
                        plan.angle, plan.distance).forEachIndexed { index, value ->
                    itrStmt.setObject(4 + index, value?.toDouble(), Types.DOUBLE)
                }

                itrStmt.executeUpdate()
                val rs = itrStmt.generatedKeys
                rs.next()
                val iteration = LongInsertable(rs.getLong(1))
                connection.commit()

                var idx = 0L
                val mesValsToInsert = measurements.flatMap { mes ->
                    val mesNum = LongInsertable(idx)
                    val mesTime = LongInsertable(mes.time)
                    val distance = FloatInsertable(mes.distance)
                    val angle = FloatInsertable(mes.odoAngle)
                    val guessedPoseX = FloatInsertable(mes.probPose.x)
                    val guessedPoseY = FloatInsertable(mes.probPose.y)
                    val guessedPoseHeading = FloatInsertable(mes.probPose.heading)
                    val odoPoseX = FloatInsertable(mes.odoPose.x)
                    val odoPoseY = FloatInsertable(mes.odoPose.y)
                    val odoPoseHeading = FloatInsertable(mes.odoPose.heading)

                    idx++

                    arrayListOf(iteration, mesNum, mesTime, distance, angle,
                            guessedPoseX, guessedPoseY, guessedPoseHeading, odoPoseX, odoPoseY, odoPoseHeading)
                }
                insertIntoTable(mesValsToInsert, measurementStatements)

                val particleValsToInsert = results.particlePoses.flatMap { partPose ->
                    val particlePoseX = FloatInsertable(partPose.x)
                    val particlePoseY = FloatInsertable(partPose.y)
                    val particlePoseHeading = FloatInsertable(partPose.heading)

                    arrayListOf(iteration, particlePoseX, particlePoseY, particlePoseHeading)
                }
                insertIntoTable(particleValsToInsert, particleStatements)

                val featureValsToInsert = results.features.flatMap { feat ->
                    val featureSensorX = FloatInsertable(feat.sensorX)
                    val featureSensorY = FloatInsertable(feat.sensorY)
                    val featureSensorDist = FloatInsertable(feat.distance)
                    val featureSensorAng = FloatInsertable(feat.angle)
                    val featureSensorStdDev = FloatInsertable(feat.stdDev)

                    arrayListOf(iteration, featureSensorX, featureSensorY, featureSensorDist, featureSensorAng, featureSensorStdDev)
                }
                insertIntoTable(featureValsToInsert, featureStatements)

                jdbcConnection.commit()
            }
        }
    }

    override fun saveSettings(itrNumIn: Long, settings: SlamSettings): Future<*> = doIfNotReleased {
        transaction {
            SlamSettingsTable.insert {
                it[sessionHistory] = EntityID(sid, SessionHistoryTable)
                it[itrNum] = itrNumIn
                it[numParticles] = settings.numParticles
                it[sensorAngVar] = settings.sensorAngVar
                it[sensorDistVar] = settings.sensorDistVar
            }
        }
    }

    fun getSettings(): List<SlamSettings> = transaction {
        SlamSettingsTable.selectAll()
            .where { SlamSettingsTable.sessionHistory eq EntityID(sid, SessionHistoryTable) }
            .orderBy(SlamSettingsTable.id to SortOrder.ASC)
            .map { SlamSettings(it[SlamSettingsTable.numParticles], it[SlamSettingsTable.sensorAngVar], it[SlamSettingsTable.sensorDistVar]) }
    }

    override fun saveTurns(actorName: String, turns: ActorTurns): Future<*> = doIfNotReleased {
        transaction {
            ActorTurnsTable.insert {
                it[sessionHistory] = EntityID(sid, SessionHistoryTable)
                it[actor] = actorName
                it[msgs] = turns.msgs.joinToString(",")
                it[times] = turns.times
            }
        }
    }

    fun getTurns(actorName: String): List<ActorTurns> = transaction {
        ActorTurnsTable.selectAll()
            .where { ActorTurnsTable.sessionHistory eq EntityID(sid, SessionHistoryTable) }
            .orderBy(ActorTurnsTable.id to SortOrder.ASC)
            .filter { it[ActorTurnsTable.actor] == actorName }
            .map { ActorTurns(it[ActorTurnsTable.msgs].split(",").filter { name -> name.isNotEmpty() }, it[ActorTurnsTable.times]) }
    }

    fun getSessionHistory(): SessionHistoryEntity {
        val ans = doIfNotReleased {
            transaction { SessionHistoryEntity.findById(sid)!! }
        }
        return ans.get()
    }

    override fun getMeasurements(): List<MesSlamPair> {
        val pairs = ArrayList<MesSlamPair>()

        transaction {
            val sessionHistory = SessionHistoryEntity.findById(sid)!!

            val allItrs = IterationTable
                .innerJoin(SessionHistoryTable)
                .selectAll()
                .where { IterationTable.sessionHistory eq sessionHistory.id }
                .orderBy(IterationTable.itrNum to SortOrder.DESC)
                .toList()

            allItrs.forEach {
                val foundNMeasurements = MeasurementTable
                    .innerJoin(IterationTable)
                    .selectAll()
                    .where { MeasurementTable.iteration eq it[IterationTable.id] }
                    .orderBy(MeasurementTable.mesNum to SortOrder.ASC)
                    .toList()

                val itrOdoHeading = it[IterationTable.odoPoseHeading]
                val measurements = foundNMeasurements.map {
                    val probPose = RobotPose(it[MeasurementTable.mesTime], 0f,
                        it[MeasurementTable.guessedPoseX], it[MeasurementTable.guessedPoseY],
                        it[MeasurementTable.guessedPoseHeading])
                    val odoPose = RobotPose(it[MeasurementTable.mesTime], 0f,
                        it[MeasurementTable.odoPoseX], it[MeasurementTable.odoPoseY],
                        it[MeasurementTable.odoPoseHeading])

                    Measurement(it[MeasurementTable.distance], it[MeasurementTable.angle],
                        probPose, odoPose, it[MeasurementTable.mesTime],
                        it[MeasurementTable.angle] + (probPose.heading - itrOdoHeading))
                }
                val slamPose = RobotPose(it[IterationTable.itrTime], 0f, it[IterationTable.slamPoseX],
                    it[IterationTable.slamPoseY], it[IterationTable.slamPoseHeading])

                pairs.add(MesSlamPair(slamPose, measurements, it[IterationTable.itrNum]))
            }
        }

        return pairs
    }

    fun saveHeartbeat(): Boolean {
        var success = false
        doIfNotReleased {
            transaction {
                val sessionHistory = SessionHistoryEntity.findById(sid)!!
                if (sessionHistory.ownerServer == serverName) {
                    sessionHistory.lastHeartbeat = System.currentTimeMillis()
                    success = true
                }
            }
        }.get()
        return success
    }

    fun releaseSessionHistory() {
        doIfNotReleased {
            transaction {
                val sessionHistory = SessionHistoryEntity.findById(sid)!!
                if (sessionHistory.ownerServer != serverName) {
                    throw IllegalStateException(
                        "RobotStorage can only release a sessionHistory that its server already owns"
                    )
                }
                sessionHistory.lastHeartbeat = System.currentTimeMillis()
                sessionHistory.owned = false
            }
            released = true
        }.get()
    }

    class Iteration(
        val itrNum: Long,
        val timestamp: Long,
        val slamPose: RobotPose,
        val odoPose: RobotPose,
        val measurements: List<Measurement>,
        val features: List<Feature>,
        val realPose: RobotPose?,
        val particles: List<Particle>,
        val planAngle: Float,
        val planDistance: Float
    )
    fun getIterations(firstItr: Long?, lastItr: Long?): List<Iteration> {
        val itrs = ArrayList<Iteration>()

        transaction {
            val sessionHistory = SessionHistoryEntity.findById(sid)!!
            val robot = sessionHistory.robot

            val fromItr = firstItr
            val toItr = lastItr
            val allItrs = IterationTable
                    .innerJoin(SessionHistoryTable)
                    .selectAll()
                    .where {
                        var matches = IterationTable.sessionHistory eq sessionHistory.id
                        if (fromItr != null) {
                            matches = matches and (IterationTable.itrNum greaterEq fromItr)
                        }
                        if (toItr != null) {
                            matches = matches and (IterationTable.itrNum lessEq toItr)
                        }
                        matches
                    }
                    .orderBy(IterationTable.itrNum to SortOrder.DESC)
                    .toList()

            allItrs.forEach {
                val foundNMeasurements = MeasurementTable
                        .innerJoin(IterationTable)
                        .selectAll()
                        .where { MeasurementTable.iteration eq it[IterationTable.id] }
                        .orderBy(MeasurementTable.mesNum to SortOrder.ASC)
                        .toList()

                val itrOdoHeading = it[IterationTable.odoPoseHeading]
                val measurements = foundNMeasurements.map {
                    val probPose = RobotPose(it[MeasurementTable.mesTime], 0f,
                            it[MeasurementTable.guessedPoseX], it[MeasurementTable.guessedPoseY],
                            it[MeasurementTable.guessedPoseHeading])
                    val odoPose = RobotPose(it[MeasurementTable.mesTime], 0f,
                            it[MeasurementTable.odoPoseX], it[MeasurementTable.odoPoseY],
                            it[MeasurementTable.odoPoseHeading])

                    Measurement(it[MeasurementTable.distance], it[MeasurementTable.angle],
                            probPose, odoPose, it[MeasurementTable.mesTime],
                        it[MeasurementTable.angle] + (probPose.heading - itrOdoHeading))
                }
                val slamPose = RobotPose(it[IterationTable.itrTime], 0f, it[IterationTable.slamPoseX],
                        it[IterationTable.slamPoseY], it[IterationTable.slamPoseHeading])

                var realPose: RobotPose? = null
                if (robot.physical == false) {
                    val realPoseX = it[IterationTable.realPoseX]
                    val realPoseY = it[IterationTable.realPoseY]
                    val realPoseHeading = it[IterationTable.realPoseHeading]

                    if (realPoseX != null && realPoseY != null && realPoseHeading != null) {
                        realPose = RobotPose(it[IterationTable.itrTime], 0f, realPoseX,
                                realPoseY, realPoseHeading)
                    }
                }

                val odoPose = RobotPose(it[IterationTable.itrTime], 0f, it[IterationTable.odoPoseX],
                        it[IterationTable.odoPoseY], it[IterationTable.odoPoseHeading])

                val timestamp = it[IterationTable.itrTime]

                val foundParticles = ParticleTable
                        .innerJoin(IterationTable)
                        .selectAll()
                        .where { ParticleTable.iteration eq it[IterationTable.id] }
                        .toList()
                val particles = foundParticles.map {
                    val x = it[ParticleTable.x]
                    val y = it[ParticleTable.y]
                    val heading = it[ParticleTable.heading]

                    Particle(Pose(x, y, heading))
                }

                val foundFeatures = FeatureTable
                        .innerJoin(IterationTable)
                        .selectAll()
                        .where { FeatureTable.iteration eq it[IterationTable.id] }
                        .toList()
                val features = foundFeatures.map {
                    val sensorX = it[FeatureTable.sensorX]
                    val sensorY = it[FeatureTable.sensorY]
                    val distance = it[FeatureTable.distance]
                    val angle = it[FeatureTable.angle]
                    val stdDev = it[FeatureTable.stdDev]

                    Feature(sensorX, sensorY, distance, angle, stdDev = stdDev)
                }

                itrs.add(Iteration(it[IterationTable.itrNum], timestamp, slamPose, odoPose, measurements, features, realPose, particles,
                        it[IterationTable.planAngle], it[IterationTable.planDistance]))
            }
        }

        return itrs
    }
}
