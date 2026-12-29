package ca.joelathiessen.kaly2.desktop

import ca.joelathiessen.kaly2.core.server.messages.SlamSettingsResponse
import java.awt.Color
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

const val MAX_PARTICLES = 100

data class Settings(val numParticles: Int, val sensorDistVar: Float, val sensorAngVar: Float) {
    fun forSession(sid: Long) = SlamSettingsResponse(sid, numParticles, sensorDistVar, sensorAngVar)
}

class Checked<T>(val value: T?, val message: String? = null)

fun checkParticles(text: String): Checked<Int> {
    if (text.isBlank()) return Checked(20)
    val number = text.trim().toIntOrNull()
    return when {
        number == null -> Checked(null, "A valid integer is required")
        number !in 1..MAX_PARTICLES -> Checked(null, "An integer between 1 and $MAX_PARTICLES is required")
        number > MAX_PARTICLES / 2 -> Checked(number, "This many particles may not help much")
        else -> Checked(number)
    }
}

fun checkVariance(text: String, default: Float): Checked<Float> {
    if (text.isBlank()) return Checked(default)
    val number = text.trim().toFloatOrNull()
    return if (number != null && number >= 0f && number.isFinite()) Checked(number) else Checked(null, "A positive number is required")
}

class SettingsForm(private val onApply: (Settings) -> Unit) : JPanel() {
    private val particles = Field("Number of Particles", "1-$MAX_PARTICLES, default: 20")
    private val distVar = Field("Hypothetical sensor distance variance", "default: 0.5 units")
    private val angVar = Field("Hypothetical sensor angle variance", "default: 0.01 radians")
    private val applyButton = JButton("Apply")

    init {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        val helpButton = JButton("What do these settings do?")
        helpButton.addActionListener {
            JOptionPane.showMessageDialog(this, HELP, "What do these settings do? And what is FastSLAM?", JOptionPane.PLAIN_MESSAGE)
        }
        applyButton.addActionListener { check()?.let(onApply) }
        listOf(particles, distVar, angVar).forEach { field ->
            field.addTo(this)
            field.input.addActionListener { applyButton.doClick() }
            field.input.document.addDocumentListener(object : DocumentListener {
                override fun insertUpdate(e: DocumentEvent) = update()
                override fun removeUpdate(e: DocumentEvent) = update()
                override fun changedUpdate(e: DocumentEvent) = update()
            })
        }
        add(row(helpButton, applyButton))
    }

    private fun update() {
        applyButton.isEnabled = check() != null
    }

    private fun check(): Settings? {
        val numParticles = particles.show(checkParticles(particles.input.text))
        val sensorDistVar = distVar.show(checkVariance(distVar.input.text, 0.5f))
        val sensorAngVar = angVar.show(checkVariance(angVar.input.text, 0.01f))
        return if (numParticles != null && sensorDistVar != null && sensorAngVar != null) {
            Settings(numParticles, sensorDistVar, sensorAngVar)
        } else {
            null
        }
    }

    private class Field(private val label: String, private val hint: String) {
        val input = object : JTextField(24) {
            override fun paintComponent(graphics: Graphics) {
                super.paintComponent(graphics)
                if (text.isEmpty()) {
                    (graphics as Graphics2D).setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                    graphics.color = Color.GRAY
                    graphics.drawString(hint, insets.left, getBaseline(width, height))
                }
            }
        }
        private val message = JLabel(" ")

        fun addTo(panel: JPanel) {
            listOf(JLabel(label).apply { labelFor = input }, input, message).forEach {
                it.alignmentX = Component.LEFT_ALIGNMENT
                panel.add(it)
            }
            input.maximumSize = input.preferredSize
            panel.add(Box.createVerticalStrut(4))
        }

        fun <T> show(checked: Checked<T>): T? {
            message.text = checked.message ?: " "
            message.foreground = if (checked.value == null) Color(0xA94442) else Color(0x8A6D3B)
            return checked.value
        }
    }
}

private const val HELP = """<html><body style='width: 420px'>
<h3>What is FastSLAM?</h3>
<p>FastSLAM is an algorithm that lets an agent like a robot keep an accurate map with information about where it has been,
and what it has seen, using odometric and laser or video sensor data.</p><br>
<p>A robot implementing FastSLAM has particles each representing a possible robot pose (position and orientation). For a given
step of the algorithm, the robot combines odometry and measurements to all the features that its sensors can see, as if from
each of its particles. If a feature has been seen before in the position that a particle expects (i.e. it corresponds to a
landmark), the weight of the particle is adjusted based on how good the match is. Otherwise the feature is added as a new
landmark. Finally, the particles are replaced with copies of the highest weighted particles.</p>
<h3>Number of Particles</h3>
<p>FastSLAM is O(mlog(n)) where m is the number of particles, and n the number of landmarks. While more particles cause better
accuracy, in aggregate they are expensive, and you may get excellent results even with 5-10 particles!</p>
<h3>Hypothetical sensor distance &amp; angle variances</h3>
<p>FastSLAM guesses the accuracy of its sensors. The real standard deviations for a measurement from this robot's sensor are
0.01 distance units and 0.001 radians. Tuning the guesses may produce better results.</p>
</body></html>"""
