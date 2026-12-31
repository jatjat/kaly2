package ca.joelathiessen.kaly2.core.tests.pc.unit.slam

import Jama.Matrix
import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.featuredetector.Feature
import ca.joelathiessen.kaly2.core.odometry.CarModel
import ca.joelathiessen.kaly2.core.odometry.MotionModel
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.slam.FastSLAM
import ca.joelathiessen.kaly2.core.slam.FastUnbiasedResampler
import ca.joelathiessen.kaly2.core.slam.Particle
import ca.joelathiessen.kaly2.core.slam.ParticleResampler
import ca.joelathiessen.kaly2.core.slam.landmarks.Landmark
import ca.joelathiessen.util.Matrix2
import ca.joelathiessen.util.Vector2
import lejos.robotics.geometry.Point
import lejos.robotics.navigation.Pose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class FastSLAMTest {
    private val DIST_VARIANCE = 1f
    private val ANG_VARIANCE = 0.001f
    private val SENSOR_RANGE = 500f
    private val NO_NOISE = Matrix2.ZERO
    private val robot = RobotPose(0, 0f, 10f, 20f, 0f)

    private class TestMotionModel(var noise: Matrix2) : MotionModel by CarModel() {
        override fun noiseCovariance(odoStart: RobotPose, odoEnd: RobotPose) = noise
    }

    private inner class WatchingResampler : ParticleResampler {
        private val resampler = FastUnbiasedResampler(1)
        var landmarks = emptyList<Landmark>()

        override fun resample(particles: ArrayList<Particle>) = resampler.resample(particles).also {
            landmarks = it.first().landmarks.getNearby(Point(0f, 0f), 2 * SENSOR_RANGE)
        }
    }

    private fun makeSlam(
        motionModel: MotionModel,
        numParticles: Int = 1,
        start: RobotPose = robot,
        resampler: ParticleResampler = FastUnbiasedResampler(1),
        seed: Long = 1
    ) = FastSLAM(start, motionModel, resampler, numParticles, DIST_VARIANCE, ANG_VARIANCE, SENSOR_RANGE, seed)

    /** What a robot at [pose] without a compass measures of a landmark at [x], [y] */
    private fun see(pose: Pose, x: Float, y: Float, distError: Double = 0.0, angError: Double = 0.0): Feature {
        val deltaX = (x - pose.x).toDouble()
        val deltaY = (y - pose.y).toDouble()
        return Feature(0f, 0f, (Math.hypot(deltaX, deltaY) + distError).toFloat(),
            (Math.atan2(deltaY, deltaX) - pose.heading + angError).toFloat(), stdDev = 0f)
    }

    private fun landmarkSeenAt(places: List<Pair<Float, Float>>): Landmark {
        val resampler = WatchingResampler()
        val slam = makeSlam(TestMotionModel(NO_NOISE), resampler = resampler)
        for ((x, y) in places) {
            slam.addTimeStep(listOf(see(robot, x, y)), robot)
        }
        return resampler.landmarks.single()
    }

    private fun error(landmark: Landmark, x: Float, y: Float) = Math.hypot((landmark.x - x).toDouble(), (landmark.y - y).toDouble())

    private val around = (0 until 12).map {
        val angle = 0.1 + it * Math.PI / 6
        Pair(robot.x + (100 * Math.cos(angle)).toFloat(), robot.y + (100 * Math.sin(angle)).toFloat())
    }

    @Test
    fun movesALandmarkTowardWhereItIsSeen() {
        for ((x, y) in around) {
            for ((offX, offY) in listOf(2f to 0f, 0f to 2f, -1.5f to 1.5f)) {
                val before = Math.hypot(offX.toDouble(), offY.toDouble())

                val after = error(landmarkSeenAt(listOf(x + offX to y + offY, x to y)), x, y)

                assertTrue("At $x, $y the landmark went from $before off to $after", after < before)
            }
        }
    }

    @Test
    fun settlesWhereALandmarkKeepsBeingSeen() {
        for ((x, y) in around) {
            val landmark = landmarkSeenAt(listOf(x + 2f to y - 1f) + List(50) { x to y })

            assertEquals(0.0, error(landmark, x, y), 0.2)
        }
    }

    @Test
    fun matchesALandmarkSeenAcrossHalfATurn() {
        val landmark = landmarkSeenAt(listOf(-90f to 20.5f, -90f to 19.5f))

        assertEquals(0.0, error(landmark, -90f, 20f), 0.3)
    }

    @Test
    fun drawsPosesFromThePapersDistribution() {
        val noise = Matrix(arrayOf(doubleArrayOf(0.01, 0.0), doubleArrayOf(0.0, 4.0)))
        val motionModel = TestMotionModel(NO_NOISE)
        val slam = makeSlam(motionModel, numParticles = 20000)
        val landmarkX = 60f
        val landmarkY = 50f
        slam.addTimeStep(listOf(see(robot, landmarkX, landmarkY)), robot)

        motionModel.noise = Matrix2.diagonal(noise[0, 0].toFloat(), noise[1, 1].toFloat())
        val moved = RobotPose(0, 0f, robot.x + 20f, robot.y, 0f)
        val feature = see(moved, landmarkX, landmarkY, distError = -1.0, angError = 0.05)
        slam.addTimeStep(listOf(feature), moved)

        // Equations 11 to 15 as they are in the paper, for the landmark that was seen once from where the robot started
        val R = Matrix(arrayOf(doubleArrayOf(DIST_VARIANCE.toDouble(), 0.0), doubleArrayOf(0.0, ANG_VARIANCE.toDouble())))
        val firstJacobian = landmarkJacobian(landmarkX - robot.x, landmarkY - robot.y)
        val landmarkCovariance = firstJacobian.inverse().times(R).times(firstJacobian.inverse().transpose())
        val deltaX = (landmarkX - moved.x).toDouble()
        val deltaY = (landmarkY - moved.y).toDouble()
        val distSq = (deltaX * deltaX) + (deltaY * deltaY)
        val dist = Math.sqrt(distSq)
        val Gtheta = landmarkJacobian(deltaX.toFloat(), deltaY.toFloat())
        val Gs = Matrix(arrayOf(
            doubleArrayOf(-deltaX / dist, -deltaY / dist, 0.0),
            doubleArrayOf(deltaY / distSq, -deltaX / distSq, -1.0)
        ))
        val Q = R.plus(Gtheta.times(landmarkCovariance).times(Gtheta.transpose()))
        val moveJacobian = motionModel.makeJacobian(robot, robot, moved, Vector2(0f, 0f))
        val motionJacobian = Matrix(arrayOf(
            doubleArrayOf(moveJacobian.a.toDouble(), moveJacobian.b.toDouble()),
            doubleArrayOf(moveJacobian.c.toDouble(), moveJacobian.d.toDouble()),
            doubleArrayOf(1.0, 0.0)
        ))
        // A bit of extra noise, because the paper's form needs an inverse
        val P = motionJacobian.times(noise).times(motionJacobian.transpose()).plus(Matrix.identity(3, 3).times(1e-7))
        val poseCovariance = Gs.transpose().times(Q.inverse()).times(Gs).plus(P.inverse()).inverse()
        val residual = Matrix(arrayOf(doubleArrayOf(-1.0), doubleArrayOf(0.05)))
        val poseMean = poseCovariance.times(Gs.transpose()).times(Q.inverse()).times(residual)
            .plus(Matrix(arrayOf(doubleArrayOf(moved.x.toDouble()), doubleArrayOf(moved.y.toDouble()), doubleArrayOf(0.0))))

        val drawn = slam.particlePoses.map { listOf(it.x.toDouble(), it.y.toDouble(), it.heading.toDouble()) }
        for (i in 0..2) {
            val stdDev = Math.sqrt(poseCovariance[i, i])
            val mean = drawn.map { it[i] }.average()
            assertEquals("mean of value $i", poseMean[i, 0], mean, stdDev / 10)
            assertEquals("spread of value $i", stdDev, Math.sqrt(drawn.map { (it[i] - mean) * (it[i] - mean) }.average()), stdDev / 10)
        }
    }

    private fun landmarkJacobian(deltaX: Float, deltaY: Float): Matrix {
        val distSq = ((deltaX * deltaX) + (deltaY * deltaY)).toDouble()
        val dist = Math.sqrt(distSq)
        return Matrix(arrayOf(doubleArrayOf(deltaX / dist, deltaY / dist), doubleArrayOf(-deltaY / distSq, deltaX / distSq)))
    }

    private val STEPS_A_LAP = 300

    private class Lap(val slamError: Double, val headingError: Double, val odoError: Double)

    /** Drives laps past ten landmarks, with wheels and a sensor that are as bad as SLAM thinks, and no compass */
    private fun driveLaps(numParticles: Int, seed: Long, numLaps: Int): List<Lap> {
        val random = Random(seed)
        val landmarks = List(10) { random.nextFloat() * 300f to random.nextFloat() * 300f }
        val start = RobotPose(0, 0f, 150f, 50f, 0f)
        val slam = makeSlam(CarModel(), numParticles, start, seed = seed)
        var real = start
        var odo = start
        val errors = ArrayList<Triple<Double, Double, Double>>()
        // Like the real robot, it looks around before it drives
        slam.addTimeStep(landmarks.map { (x, y) -> see(start, x, y) }, start)
        for (step in 1..numLaps * STEPS_A_LAP) {
            val turn = (2 * Math.PI / STEPS_A_LAP).toFloat()
            real = drive(real, turn, 2f)
            odo = drive(odo, turn + (0.01 * random.nextGaussian()).toFloat(), 2f + (0.5 * random.nextGaussian()).toFloat())
            val seen = landmarks.map { (x, y) ->
                see(real, x, y, random.nextGaussian() * Math.sqrt(DIST_VARIANCE.toDouble()), random.nextGaussian() * Math.sqrt(ANG_VARIANCE.toDouble()))
            }
            slam.addTimeStep(seen, odo, nothingUpTo(500f))
            errors.add(Triple(slam.avgPose.distanceTo(real.location).toDouble(),
                Math.abs(Math.IEEEremainder((slam.avgPose.heading - real.heading).toDouble(), 2 * Math.PI)),
                odo.distanceTo(real.location).toDouble()))
        }
        return errors.chunked(STEPS_A_LAP).map { lap ->
            Lap(lap.map { it.first }.average(), lap.map { it.second }.average(), lap.map { it.third }.average())
        }
    }

    private fun drive(pose: RobotPose, turn: Float, dist: Float): RobotPose {
        val heading = pose.heading + turn
        return RobotPose(0, 0f, pose.x + (Math.cos(heading.toDouble()) * dist).toFloat(),
            pose.y + (Math.sin(heading.toDouble()) * dist).toFloat(), heading)
    }

    @Test
    fun oneParticleKeepsItsPlaceForThreeLaps() {
        for (seed in 1L..5L) {
            staysInPlace("seed $seed", driveLaps(1, seed, numLaps = 3))
        }
    }

    private fun staysInPlace(name: String, laps: List<Lap>) {
        val last = laps.last()
        val all = laps.joinToString { "%.1f".format(it.slamError) }
        assertTrue("$name: SLAM was off by $all, lap by lap", last.slamError < 4)
        assertTrue("$name: SLAM's heading was off by ${Math.toDegrees(last.headingError)} degrees", last.headingError < Math.toRadians(3.0))
        assertTrue("$name: the odometry was only off by ${last.odoError}", last.odoError > 4 * last.slamError)
    }

    @Test
    fun doesNotDriftOnALongDrive() = staysInPlace("20 laps", driveLaps(20, seed = 1, numLaps = 20))

    @Test
    fun addedParticlesAreInDifferentPlaces() {
        val slam = makeSlam(CarModel(), numParticles = 20)
        for (step in 1..30) {
            slam.addTimeStep(emptyList(), RobotPose(0, 0f, robot.x + step * 2f, robot.y, 0f))
        }

        slam.changeNumParticles(100)

        val added = slam.particlePoses.drop(20)
        assertEquals(80, added.size)
        assertTrue("they are only in ${added.map { it.x to it.y }.toSet().size} places", added.map { it.x to it.y }.toSet().size > 10)
    }

    /** What the sensor measures if there's nothing nearer than this in any direction */
    private fun nothingUpTo(distance: Float) = List(360) { Measurement(distance, Math.toRadians(it.toDouble()).toFloat(), robot, robot, 0) }

    private fun numLandmarksAfterNotSeeing(sensorDistance: Float): Int {
        val resampler = WatchingResampler()
        val slam = makeSlam(TestMotionModel(NO_NOISE), resampler = resampler)
        slam.addTimeStep(listOf(see(robot, robot.x + 100f, robot.y)), robot)
        repeat(10) { slam.addTimeStep(emptyList(), robot, nothingUpTo(sensorDistance)) }
        return resampler.landmarks.size
    }

    @Test
    fun forgetsALandmarkThatIsNotThere() = assertEquals(0, numLandmarksAfterNotSeeing(sensorDistance = 200f))

    @Test
    fun keepsALandmarkThatIsHidden() = assertEquals(1, numLandmarksAfterNotSeeing(sensorDistance = 50f))
}
