package ca.joelathiessen.kaly2.desktop

import ca.joelathiessen.kaly2.core.server.KalyServer
import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.WindowConstants

object Main {
    @JvmStatic
    fun main(args: Array<String>) {
        // Draw with the graphics card on Linux. Macs do anyway, with Metal
        if (System.getProperty("os.name") == "Linux") System.setProperty("sun.java2d.opengl", "true")
        val api = KalyServer().inprocessAPI
        SwingUtilities.invokeLater {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            JFrame("kaly2").apply {
                add(RobotPanel(api), BorderLayout.CENTER)
                defaultCloseOperation = WindowConstants.EXIT_ON_CLOSE
                minimumSize = Dimension(700, 560)
                size = Dimension(1100, 760)
                setLocationRelativeTo(null)
                isVisible = true
            }
        }
    }
}
