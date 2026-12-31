package ca.joelathiessen.kaly2.core.slam

import ca.joelathiessen.kaly2.core.measurement.Measurement
import ca.joelathiessen.kaly2.core.featuredetector.Feature
import ca.joelathiessen.kaly2.core.odometry.MotionModel
import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.kaly2.core.slam.landmarks.Landmark
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.FloatRandom
import ca.joelathiessen.util.Matrix2
import ca.joelathiessen.util.Vector2
import lejos.robotics.navigation.Pose
import java.util.ArrayList
import java.util.Random

/**
 * FastSLAM 2.0. The equation numbers in this file are those of its paper, by Montemerlo, Thrun, Koller and Wegbreit:
 * http://robots.stanford.edu/papers/Montemerlo03a.pdf
 */
class FastSLAM(
    val startPose: RobotPose,
    private val motionModel: MotionModel,
    private val partResamp: ParticleResampler,
    val defaultNumParticles: Int,
    val defaultDistVariance: Float,
    val defaultAngVariance: Float,
    maxSensorRange: Float,
    seed: Long = 0
) : Slam {
    private val ADD_REMOVE_SEED = 1L
    private val MIN_VARIANCE = 1e-6f

    private val SENSOR_MARGIN = 5f
    private val LANDMARK_SEARCH_DIST = 2 * maxSensorRange

    // Section 4.5. The paper gives no number.
    private val MIN_MATCH_LIKELIHOOD = 0.01f

    // Equation 22
    private val SEEN_EVIDENCE = FloatMath.log(0.7f / 0.3f)
    private val MISSED_EVIDENCE = FloatMath.log(0.4f / 0.6f)

    var numParticles = defaultNumParticles
        get() = particles.size
        private set

    var distVariance = defaultDistVariance
        private set

    var angleVariance = defaultAngVariance
        private set

    private var R = createR(distVariance, angleVariance)

    private val random = FloatRandom(seed)
    private var lastKnownPose = startPose

    private var particles = ArrayList<Particle>(defaultNumParticles)

    init {
        for (i in 1..defaultNumParticles) {
            particles.add(Particle(startPose, 1.0f / defaultNumParticles))
        }
    }

    fun changeNumParticles(number: Int = defaultNumParticles) {
        val random = Random(ADD_REMOVE_SEED)
        var remCnt = 0
        for (i in number..particles.size - 1) {
            particles.removeAt(random.nextInt(particles.size))
            remCnt++
        }
        var addCnt = 0
        val newParticles = ArrayList<Particle>()
        for (i in particles.size..number - 1) {
            newParticles += particles[random.nextInt(particles.size)].copy()
            addCnt++
        }
        particles.addAll(newParticles)

        particles.forEach { it.weight = 1.0f / numParticles }
        println("Removed: $remCnt, added: $addCnt, total num particles: $numParticles")
    }

    fun changeDistanceVariance(variance: Float = defaultDistVariance) {
        distVariance = variance
        R = createR(distVariance, angleVariance)
    }

    fun changeAngleVariance(variance: Float = defaultAngVariance) {
        angleVariance = variance
        R = createR(distVariance, angleVariance)
    }

    private fun createR(distVar: Float, angVar: Float) =
        Matrix2.diagonal(FloatMath.max(distVar, MIN_VARIANCE), FloatMath.max(angVar, MIN_VARIANCE))

    override fun resetTimeSteps() {
        throw UnsupportedOperationException()
    }

    override fun addTimeStep(features: List<Feature>, robotPose: RobotPose, measurements: List<Measurement>) {
        val curPose = robotPose
        val newParticles = ArrayList<Particle>(particles.size)
        val logWeights = ArrayList<Float>(particles.size)

        val newLandmarkLikelihood = FloatMath.log(MIN_MATCH_LIKELIHOOD) + logLikelihood(Vector2(0f, 0f), R + R)

        val sensorDistances = FloatArray(360)
        measurements.forEach { sensorDistances[toDegrees(it.probAngle - it.probPose.heading)] = it.distance }

        for (particle in particles) {
            val unseenLandmarks = particle.landmarks.getNearby(particle.pose.location, LANDMARK_SEARCH_DIST).toMutableList()
            val featuresToLandmarks = LinkedHashMap<Feature, Landmark?>()
            var logWeight = 0f

            var noise = Vector2(0f, 0f)
            var P = motionModel.noiseCovariance(lastKnownPose, curPose)

            for (feat in features) {
                val pose = motionModel.move(particle.pose, lastKnownPose, curPose, noise)
                val poseJacobian = motionModel.makeJacobian(particle.pose, lastKnownPose, curPose, noise)

                var bestLand: Landmark? = null
                var bestLikelihood = newLandmarkLikelihood
                var bestWeight = newLandmarkLikelihood
                var bestNoise = noise
                var bestP = P

                for (land in unseenLandmarks) {
                    val seen = Sighting(feat, land, pose)

                    // Equation 12
                    val Gs = Matrix2(0f, 0f, -1f, 0f) - (seen.G * poseJacobian)

                    // Equation 19
                    val weightCovar = (Gs * P * Gs.transpose()) + seen.Q

                    // Equations 13 and 14
                    val K = P * Gs.transpose() * weightCovar.inverse()
                    val landNoise = noise + (K * seen.residual)
                    val landP = (Matrix2.IDENTITY - (K * Gs)) * P

                    // Equations 20 and 21
                    val sampledPose = motionModel.move(particle.pose, lastKnownPose, curPose, sample(landNoise, landP))
                    val sampled = Sighting(feat, land, sampledPose)
                    val likelihood = logLikelihood(sampled.residual, sampled.Q)

                    if (likelihood > bestLikelihood) {
                        bestLand = land
                        bestLikelihood = likelihood
                        bestWeight = logLikelihood(seen.residual, weightCovar)
                        bestNoise = landNoise
                        bestP = landP
                    }
                }

                featuresToLandmarks[feat] = bestLand
                bestLand?.let { unseenLandmarks.remove(it) }

                //Update particle's weight:
                logWeight += bestWeight

                noise = bestNoise
                P = bestP
            }

            // Equation 9
            val newPose = motionModel.move(particle.pose, lastKnownPose, curPose, sample(noise, P))
            val newParticle = Particle(newPose, particle.weight, particle.landmarks)

            for ((feat, land) in featuresToLandmarks) {
                if (land != null) {
                    val seen = Sighting(feat, land, newPose)

                    //Find the Kalman gain (equation 16):
                    val K = land.covariance * seen.G.transpose() * seen.Q.inverse()

                    //Mix the ideal and real sensor measurements to update landmark's position (equation 17):
                    val dPos = K * seen.residual

                    //Update the landmark's covariance (equation 18):
                    val updatedCovar = (Matrix2.IDENTITY - (K * seen.G)) * land.covariance

                    val updatedLand = Landmark(land.x + dPos.x, land.y + dPos.y, updatedCovar, land.evidence + SEEN_EVIDENCE)
                    newParticle.landmarks.markForUpdateOnCopy(updatedLand, land)
                } else {
                    //we have a new landmark!
                    val angle = newPose.heading + feat.bearing
                    val x = newPose.x + (FloatMath.cos(angle) * feat.distance)
                    val y = newPose.y + (FloatMath.sin(angle) * feat.distance)
                    val GInv = Sighting(feat, Landmark(x, y, Matrix2.ZERO), newPose).G.inverse()
                    newParticle.landmarks.markForInsertOnCopy(Landmark(x, y, GInv * R * GInv.transpose(), SEEN_EVIDENCE))
                }
            }

            // Equation 22
            for (land in unseenLandmarks) {
                val deltaX = land.x - newPose.x
                val deltaY = land.y - newPose.y
                val direction = toDegrees(FloatMath.atan2(deltaY, deltaX) - newPose.heading)
                if (sensorDistances[direction] > FloatMath.sqrt((deltaX * deltaX) + (deltaY * deltaY)) - SENSOR_MARGIN) {
                    val evidence = land.evidence + MISSED_EVIDENCE
                    if (evidence < 0) {
                        newParticle.landmarks.markForDeleteOnCopy(land)
                    } else {
                        newParticle.landmarks.markForUpdateOnCopy(Landmark(land.x, land.y, land.covariance, evidence), land)
                    }
                }
            }

            newParticles += newParticle
            logWeights += logWeight
        }

        val maxLogWeight = logWeights.maxOrNull()!!
        newParticles.forEachIndexed { index, particle -> particle.weight = FloatMath.exp(logWeights[index] - maxLogWeight) }

        lastKnownPose = curPose
        particles = partResamp.resample(newParticles)
    }

    private inner class Sighting(feat: Feature, land: Landmark, pose: Pose) {
        //Using the distance and angle from the particle to the landmark...
        private val deltaX = land.x - pose.x
        private val deltaY = land.y - pose.y
        private val distSq = (deltaX * deltaX) + (deltaY * deltaY)
        private val particleDist = FloatMath.sqrt(distSq)
        private val particleAngle = FloatMath.atan2(deltaY, deltaX) - pose.heading

        //...and the distance and angle from the sensor to the feature, find the residual:
        val residual = Vector2(feat.distance - particleDist, Math.IEEEremainder((feat.bearing - particleAngle).toDouble(), 2 * Math.PI).toFloat())

        // Equation 11
        val G = Matrix2(deltaX / particleDist, deltaY / particleDist, -deltaY / distSq, deltaX / distSq)

        // Equation 15
        val Q = (G * land.covariance * G.transpose()) + R
    }

    private fun logLikelihood(residual: Vector2, covariance: Matrix2) =
        (-0.5f * (residual * (covariance.inverse() * residual))) - FloatMath.log(2 * FloatMath.PI) - (0.5f * FloatMath.log(covariance.determinant))

    private fun sample(mean: Vector2, covariance: Matrix2): Vector2 {
        val rootA = FloatMath.sqrt(FloatMath.max(covariance.a, 0f))
        val rootC = if (rootA > 0) covariance.c / rootA else 0f
        val rootD = FloatMath.sqrt(FloatMath.max(covariance.d - (rootC * rootC), 0f))
        return mean + (Matrix2(rootA, 0f, rootC, rootD) * Vector2(random.nextGaussian(), random.nextGaussian()))
    }

    private fun toDegrees(angle: Float) = Math.floorMod(Math.round(Math.toDegrees(angle.toDouble())).toInt(), 360)

    override var particlePoses: List<Pose> = ArrayList()
        get() {
            return particles.map { Pose(it.pose.x, it.pose.y, it.pose.heading) }
        }
        private set

    override var avgPose: RobotPose = RobotPose(0, 0f, 0f, 0f, 0f)
        get() {
            val xAvg = particles.map { it.pose.x }.sum() / particles.size
            val yAvg = particles.map { it.pose.y }.sum() / particles.size
            val thetaAvg = particles.map { it.pose.heading }.sum() / particles.size
            return RobotPose(lastKnownPose.time, 0f, xAvg, yAvg, thetaAvg)
        }
        private set
}
