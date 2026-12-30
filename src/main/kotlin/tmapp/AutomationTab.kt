package tmapp

import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.Font
import java.io.File
import java.util.prefs.Preferences
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JFileChooser
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JTextField

/** Scripts run only when the user explicitly presses Launch. */
class AutomationTab : TaskTab {
    override val title = "Automation"
    private val prefs = Preferences.userNodeForPackage(AutomationTab::class.java)
    private val executable = JTextField(prefs.get("ahkExe", "C:\\Program Files\\AutoHotkey\\AutoHotkeyU64.exe"))
    private val script = JTextField(prefs.get("ahkScript", ""))
    override val view: JComponent = JPanel(BorderLayout(12, 12)).apply {
        border = BorderFactory.createEmptyBorder(20, 20, 20, 20)
        add(JLabel("AutoHotkey").apply { font = font.deriveFont(Font.BOLD, 24f) }, BorderLayout.NORTH)
        add(JPanel().apply {
            layout = javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)
            add(JLabel("AutoHotkey executable"))
            add(pathRow(executable))
            add(JLabel("Script (.ahk)"))
            add(pathRow(script))
            add(JPanel(FlowLayout(FlowLayout.LEFT)).apply {
                add(JButton("Save paths").apply { addActionListener { save() } })
                add(JButton("Launch script").apply { addActionListener { launch() } })
            })
            add(JLabel("Select a trusted script, such as your Keyset_TM.ahk."))
        }, BorderLayout.CENTER)
    }

    private fun pathRow(field: JTextField): JPanel = JPanel(BorderLayout(8, 0)).apply {
        add(field, BorderLayout.CENTER)
        add(JButton("Browse").apply {
            addActionListener {
                val chooser = JFileChooser()
                if (field.text.isNotBlank()) chooser.selectedFile = File(field.text)
                if (chooser.showOpenDialog(view) == JFileChooser.APPROVE_OPTION) {
                    field.text = chooser.selectedFile.absolutePath
                }
            }
        }, BorderLayout.EAST)
    }

    private fun save() {
        prefs.put("ahkExe", executable.text.trim())
        prefs.put("ahkScript", script.text.trim())
    }

    private fun launch() {
        val exe = File(executable.text.trim())
        val ahk = File(script.text.trim())
        if (!exe.isFile || !ahk.isFile || !ahk.extension.equals("ahk", ignoreCase = true)) {
            JOptionPane.showMessageDialog(view, "Choose an existing AutoHotkey executable and .ahk script first.")
            return
        }
        try {
            ProcessBuilder(exe.absolutePath, ahk.absolutePath).directory(ahk.parentFile).start()
            save()
        } catch (e: Exception) {
            JOptionPane.showMessageDialog(view, "Could not launch script: ${e.message}")
        }
    }
}
