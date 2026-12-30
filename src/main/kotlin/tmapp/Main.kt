package tmapp

import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import javax.swing.BorderFactory
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

fun main() {
    SwingUtilities.invokeLater {
        val greeting = JLabel("Hello, World!", SwingConstants.CENTER).apply {
            font = font.deriveFont(Font.PLAIN, 28f)
            border = BorderFactory.createEmptyBorder(24, 24, 24, 24)
        }

        JFrame("TMApp").apply {
            defaultCloseOperation = WindowConstants.EXIT_ON_CLOSE
            layout = BorderLayout()
            add(greeting, BorderLayout.CENTER)
            preferredSize = Dimension(480, 280)
            pack()
            setLocationRelativeTo(null)
            isVisible = true
        }
    }
}
