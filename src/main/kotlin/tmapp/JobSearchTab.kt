package tmapp

import java.awt.BorderLayout
import java.awt.Desktop
import java.awt.Dimension
import java.awt.Font
import java.net.URI
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextField
import javax.swing.SwingWorker

class JobSearchTab : TaskTab {
    override val title = "Job Search"
    private val service = HimalayasJobs()
    private val filter = JTextField(20)
    private val status = JLabel("Remote tech roles from Himalayas")
    private val cards = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private val refresh = JButton("Refresh")
    private var jobs: List<Job> = emptyList()
    private var started = false
    override val view: JComponent = JPanel(BorderLayout(12, 12)).apply {
        border = BorderFactory.createEmptyBorder(20, 20, 20, 20)
        val top = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(JLabel("Remote tech jobs · US eligible").apply { font = font.deriveFont(Font.BOLD, 24f) })
            add(Box.createVerticalStrut(10))
            add(JPanel(BorderLayout(10, 0)).apply {
                add(JLabel("Title filter (optional)"), BorderLayout.WEST)
                add(filter, BorderLayout.CENTER)
                add(refresh, BorderLayout.EAST)
            })
            add(Box.createVerticalStrut(8))
            add(status)
        }
        add(top, BorderLayout.NORTH)
        add(JScrollPane(cards).apply { border = BorderFactory.createEmptyBorder() }, BorderLayout.CENTER)
        add(JPanel(BorderLayout()).apply {
            add(JLabel("Apply opens the Himalayas listing in your browser."), BorderLayout.CENTER)
            add(JButton("Source: Himalayas").apply {
                addActionListener {
                    runCatching { Desktop.getDesktop().browse(URI.create("https://himalayas.app")) }
                }
            }, BorderLayout.EAST)
        }, BorderLayout.SOUTH)
    }

    init {
        refresh.addActionListener { if (jobs.isNotEmpty()) render(); load() }
        filter.addActionListener { render() }
        filter.document.addDocumentListener(object : javax.swing.event.DocumentListener {
            override fun insertUpdate(e: javax.swing.event.DocumentEvent) = render()
            override fun removeUpdate(e: javax.swing.event.DocumentEvent) = render()
            override fun changedUpdate(e: javax.swing.event.DocumentEvent) = render()
        })
    }

    override fun onOpen() {
        if (!started) {
            started = true
            load()
        }
    }

    private fun load() {
        refresh.isEnabled = false
        status.text = "Loading remote jobs…"
        object : SwingWorker<List<Job>, Unit>() {
            override fun doInBackground() = service.load()
            override fun done() {
                try {
                    jobs = get()
                    render()
                } catch (e: Exception) {
                    status.text = "Could not load listings. Check your connection and try Refresh."
                } finally {
                    refresh.isEnabled = true
                }
            }
        }.execute()
    }

    private fun render() {
        cards.removeAll()
        val selected = service.select(jobs, filter.text)
        if (jobs.isNotEmpty()) {
            status.text = if (selected.isEmpty()) "No matching roles in the current feed."
                else "${selected.size} remote role(s) · Himalayas · Check location eligibility"
        }
        selected.forEach { job ->
            val card = JPanel(BorderLayout(12, 0)).apply {
                border = BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BudgetValueTheme.secondary, 1),
                    BorderFactory.createEmptyBorder(14, 14, 14, 14))
                background = BudgetValueTheme.highlight
                maximumSize = Dimension(Int.MAX_VALUE, 116)
                alignmentX = JComponent.LEFT_ALIGNMENT
                add(JPanel().apply {
                    layout = BoxLayout(this, BoxLayout.Y_AXIS)
                    add(JLabel(job.title).apply { font = font.deriveFont(Font.BOLD, 17f) })
                    add(JLabel(job.company))
                    add(JLabel(listOf(job.location.ifBlank { "Location not specified" }, job.level)
                        .filter { it.isNotBlank() }.joinToString(" · ")))
                }, BorderLayout.CENTER)
                add(JButton("Apply").apply {
                    addActionListener {
                        try {
                            Desktop.getDesktop().browse(URI.create(job.url))
                        } catch (e: Exception) {
                            JOptionPane.showMessageDialog(view, "Could not open the browser. Listing: ${job.url}")
                        }
                    }
                }, BorderLayout.EAST)
            }
            cards.add(card)
            cards.add(Box.createVerticalStrut(10))
        }
        cards.revalidate()
        cards.repaint()
    }
}




