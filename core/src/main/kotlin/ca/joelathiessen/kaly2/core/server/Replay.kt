package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.ev3.SerialConnection
import ca.joelathiessen.kaly2.core.ev3.SerialConnectionCreator
import kotlin.system.exitProcess

object Replay {
    private val noConnection = object : SerialConnectionCreator {
        override fun createConnection(): SerialConnection? = null
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val replayer = KalyServer(dropTablesFirst = false)
            .configureRealFactory(noConnection, noConnection)
            .makeReplayer(args[0].toLong())
        val difference = replayer.firstDifference { println("step ${it.numItrs}: ${it.slamPose.x}, ${it.slamPose.y}, ${it.slamPose.heading}") }

        if (difference == null) {
            println("Replayed ${replayer.stepsReplayed} steps exactly")
            exitProcess(0)
        } else {
            println("Step $difference came out differently from the saved run")
            exitProcess(1)
        }
    }
}
