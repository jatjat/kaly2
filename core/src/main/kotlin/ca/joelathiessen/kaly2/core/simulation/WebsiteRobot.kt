package ca.joelathiessen.kaly2.core.simulation

import ca.joelathiessen.kaly2.core.odometry.RobotPose
import ca.joelathiessen.util.FloatMath
import ca.joelathiessen.util.image.AndroidJVMImage
import ca.joelathiessen.util.image.jvm.JVMImage

/** The simulated robot that the website shows */
fun configureSimRobotFactory(mapImage: AndroidJVMImage? = null, minSimStepTime: Long = 0): SimRobotFactory {
    val IMAGE_LOC = "/images/squareFIlled.png"
    val image: AndroidJVMImage = mapImage ?: JVMImage(IMAGE_LOC)

    val LINE_THRESHOLD = 10.0f
    val CHECK_WITHIN_ANGLE = 0.3f
    val MAX_RATIO = 1.0f

    val MAX_SENSOR_RANGE = 500.0f
    val SENSOR_DIST_STDEV = 0.01f
    val SENSOR_ANG_STDEV = 0.001f
    val SENSOR_START_ANG = 0.0f
    val SENSOR_END_ANG = 2 * FloatMath.PI
    val SENSOR_ANG_INCR = 0.0174533f

    val DEFAULT_NUM_PARTICLES = 20
    val DEFAULT_DIST_VARIANCE = 1.0f
    val DEFAULT_ANG_VARIANCE = 0.01f

    val ODO_ANG_STD_DEV = 0.01f
    val ODO_DIST_STD_DEV = 0.01f
    val STEP_DIST = 2f

    val MAX_ROT = 1.0f
    // Up to March 2019 (as PILOT_MAX_DIST) the simulation could plan moves of up to 20 units.
    // At 1 the local planner only tries standing still, so the simulated robot never drives.
    // val MAX_SPEED = 1.0f
    val MAX_SPEED = 20f

    val MIN_WIDTH = 400.0f

    val OBS_SIZE = 2f
    val SEARCH_DIST = MIN_WIDTH
    val GBL_PTH_PLN_CELL_SIZE = 10f

    val LCL_PLN_ROT_STEP = 0.017f
    val LCL_PLN_DIST_STEP = 1f
    val LCL_PLN_GRID_STEP = 5f
    val LCL_PLN_GRID_SIZE = 2 * MAX_SENSOR_RANGE

    // The simulated robot drives laps of a circle filling the middle of its room, clear of the walls
    // and boxes, so its odometry drifts off in spirals while its SLAM path stays on the circle. It
    // starts on the circle facing along it, not at the map image's red start point, so it doesn't
    // first drive out to the circle. The EV3 explores with random goals.
    val LAP_CENTER_X = 178f
    val LAP_CENTER_Y = 249f
    val LAP_RADIUS = 95f
    val LAP_START_ANGLE = Math.PI
    val LAP_POINTS = (1..16).map {
        val angle = LAP_START_ANGLE + 2 * Math.PI * it / 16
        RobotPose(0, 0f, LAP_CENTER_X + LAP_RADIUS * StrictMath.cos(angle).toFloat(),
                LAP_CENTER_Y + LAP_RADIUS * StrictMath.sin(angle).toFloat(), 0f)
    }
    val AIM_AHEAD = false
    val PATH_LOOKAHEAD = if (AIM_AHEAD) 20f else null
    val LAP_REACHED_DIST = if (AIM_AHEAD) 30f else 15f
    // val START_POSE: RobotPose? = null
    val START_POSE = RobotPose(0, 0f, LAP_CENTER_X + LAP_RADIUS * StrictMath.cos(LAP_START_ANGLE).toFloat(),
            LAP_CENTER_Y + LAP_RADIUS * StrictMath.sin(LAP_START_ANGLE).toFloat(), (LAP_START_ANGLE + Math.PI / 2).toFloat())

    val MAP_REMOVE_INVALID_OBS_INTERVAL = 10

    // The simulated sensor needn't wait between readings like the EV3's, so a step takes
    // about minSimStepTime instead of 4 s
    // val SAMPLE_WAIT_TIME = 10L
    val SAMPLE_WAIT_TIME = 0L

    return SimRobotFactory(ODO_ANG_STD_DEV, ODO_DIST_STD_DEV, STEP_DIST,
            MAX_ROT, MAX_SPEED, SENSOR_START_ANG, SENSOR_END_ANG, SENSOR_ANG_INCR, DEFAULT_NUM_PARTICLES, DEFAULT_DIST_VARIANCE,
            DEFAULT_ANG_VARIANCE, image, MAX_SENSOR_RANGE, SENSOR_DIST_STDEV,
            SENSOR_ANG_STDEV, LINE_THRESHOLD, CHECK_WITHIN_ANGLE, MAX_RATIO, LCL_PLN_ROT_STEP, LCL_PLN_DIST_STEP,
            LCL_PLN_GRID_STEP, LCL_PLN_GRID_SIZE, OBS_SIZE, SEARCH_DIST, GBL_PTH_PLN_CELL_SIZE,
            MAP_REMOVE_INVALID_OBS_INTERVAL, minSimStepTime, SAMPLE_WAIT_TIME,
            LAP_POINTS, LAP_REACHED_DIST, PATH_LOOKAHEAD, START_POSE)
}
