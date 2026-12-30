package tmapp

import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.JFrame
import javax.swing.JTabbedPane
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/** Register additional task tabs here as the app grows. */
interface TaskTab {
    val title: String
    val view: javax.swing.JComponent
    fun onOpen() {}
}

fun main() {
    SwingUtilities.invokeLater {
        BudgetValueTheme.install()
        val tasks: List<TaskTab> = listOf(JobSearchTab(), AutomationTab())
        val tabs = JTabbedPane()
        tasks.forEach { tabs.addTab(it.title, it.view) }
        tabs.addChangeListener { tasks.getOrNull(tabs.selectedIndex)?.onOpen() }

        JFrame("TMApp").apply {
            defaultCloseOperation = WindowConstants.EXIT_ON_CLOSE
            layout = BorderLayout()
            add(tabs, BorderLayout.CENTER)
            minimumSize = Dimension(660, 460)
            size = Dimension(900, 620)
            setLocationRelativeTo(null)
            DarkTitleBar.apply(this)
            isVisible = true
        }
        tasks.firstOrNull()?.onOpen()
    }
}


