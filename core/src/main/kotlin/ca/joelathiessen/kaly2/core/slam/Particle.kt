package ca.joelathiessen.kaly2.core.slam

import ca.joelathiessen.kaly2.core.slam.landmarks.LandmarksTree
import lejos.robotics.navigation.Pose

class Particle(pose: Pose, var weight: Float = 0.0f, val landmarks: LandmarksTree = LandmarksTree()) {
    var pose: Pose = pose
        private set

    fun copy(): Particle {
        return Particle(Pose(pose.x, pose.y, pose.heading), weight, landmarks.copy())
    }
}