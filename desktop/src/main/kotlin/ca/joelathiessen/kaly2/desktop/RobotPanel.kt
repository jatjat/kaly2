package ca.joelathiessen.kaly2.desktop

import ca.joelathiessen.kaly2.core.RobotCoreActedResults
import ca.joelathiessen.kaly2.core.server.ApplicationAPI
import ca.joelathiessen.kaly2.core.server.RobotSession
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import ca.joelathiessen.kaly2.core.server.messages.RobotSessionSettingsRequest
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.ScrollPaneConstants
import javax.swing.SwingUtilities

class RobotPanel(private val api: ApplicationAPI) : JPanel(BorderLayout()) {
    private val map = MapView()
    private val runButton = JButton()
    private var running = true
    private lateinit var session: RobotSession
    private lateinit var handler: (Any, RTMsg) -> Unit

    init {
        val settings = SettingsForm { session.applySlamSettings(it.forSession(session.sid)) }
        val resetButton = JButton("Reset Simulation")
        resetButton.addActionListener { reset() }
        runButton.addActionListener { setRunning(!running) }

        val controls = Box.createVerticalBox()
        controls.add(section("FastSLAM Settings", settings))
        controls.add(section("Simulation Settings", row(resetButton, runButton)))
        controls.add(section("Map", Box.createVerticalBox().apply {
            MapView.Layer.values().forEach { layer ->
                add(JCheckBox(layer.label, map.isShown(layer)).apply {
                    addActionListener { map.show(layer, isSelected) }
                })
            }
        }))
        controls.add(Box.createVerticalGlue())

        add(JScrollPane(controls, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER).apply { border = null }, BorderLayout.WEST)
        add(map, BorderLayout.CENTER)
        useNewRobot()
    }

    private fun useNewRobot() {
        val newSession = api.getRobotSession()!!
        session = newSession
        handler = { _, message ->
            val results = message.msg
            if (results is RobotCoreActedResults) {
                SwingUtilities.invokeLater { if (session === newSession) map.addStep(results) }
            }
        }
        newSession.subscribeToRTEvents(handler)
        setRunning(running)
    }

    private fun reset() {
        session.unsubscribeFromRTEvents(handler)
        map.clear()
        useNewRobot()
    }

    private fun setRunning(shouldRun: Boolean) {
        running = session.applyRobotSessionSettings(RobotSessionSettingsRequest(session.sid, shouldRun))
        runButton.text = if (running) "Pause" else "Start"
    }

    private fun section(title: String, content: JComponent) = object : JPanel(BorderLayout()) {
        override fun getMaximumSize() = Dimension(Int.MAX_VALUE, preferredSize.height)
    }.apply {
        border = BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder(title),
                BorderFactory.createEmptyBorder(4, 8, 8, 8))
        add(content)
        alignmentX = Component.LEFT_ALIGNMENT
    }
}

internal fun row(vararg components: JComponent) = JPanel().apply {
    layout = BoxLayout(this, BoxLayout.X_AXIS)
    alignmentX = Component.LEFT_ALIGNMENT
    components.forEach {
        add(it)
        add(Box.createHorizontalStrut(8))
    }
}
