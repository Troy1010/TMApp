package tmapp

import java.awt.BorderLayout
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.net.URI
import javax.swing.*

class JobSearchTab : TaskTab {
    override val title = "Job Search"
    private val service = JobSearchService()
    private val filter = JTextField(18)
    private val family = JComboBox(arrayOf("All roles", "Android", "Software engineering", "Support", "QA automation", "Implementation / solutions"))
    private val locationFilter = JComboBox(arrayOf("All locations", "Remote", "Local"))
    private val status = JLabel("Loading job sources…")
    private val cards = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    private val refresh = JButton("Reload")
    private val previous = JButton("Previous")
    private val next = JButton("Next 3")
    private val pageLabel = JLabel()
    private var jobs: List<Job> = emptyList()
    private var page = 0
    private var started = false
    private var unavailable = 0

    override val view: JComponent = JPanel(BorderLayout(12, 12)).apply {
        border = BorderFactory.createEmptyBorder(18, 18, 18, 18)
        add(JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(JLabel("Job Search").apply { font = font.deriveFont(Font.BOLD, 24f) })
            add(Box.createVerticalStrut(8))
            add(JPanel(FlowLayout(FlowLayout.LEFT, 8, 2)).apply {
                add(family)
                add(locationFilter)
            })
            add(JPanel(FlowLayout(FlowLayout.LEFT, 8, 2)).apply {
                add(JLabel("Filter"))
                add(filter)
                add(refresh)
            })
            add(status)
        }, BorderLayout.NORTH)
        add(JScrollPane(cards).apply { border = BorderFactory.createEmptyBorder() }, BorderLayout.CENTER)
        add(JPanel(FlowLayout(FlowLayout.RIGHT)).apply {
            add(pageLabel)
            add(previous)
            add(next)
        }, BorderLayout.SOUTH)
    }

    init {
        refresh.addActionListener { load() }
        family.addActionListener { resetPage() }
        locationFilter.addActionListener { resetPage() }
        filter.document.addDocumentListener(object : javax.swing.event.DocumentListener {
            override fun insertUpdate(e: javax.swing.event.DocumentEvent) = resetPage()
            override fun removeUpdate(e: javax.swing.event.DocumentEvent) = resetPage()
            override fun changedUpdate(e: javax.swing.event.DocumentEvent) = resetPage()
        })
        previous.addActionListener { if (page > 0) { page--; render() } }
        next.addActionListener { page++; render() }
        previous.isEnabled = false
        next.isEnabled = false
    }

    override fun onOpen() {
        if (!started) { started = true; load() }
    }

    private fun resetPage() { page = 0; render() }

    private fun load() {
        refresh.isEnabled = false
        status.text = "Searching public job boards…"
        object : SwingWorker<SearchResults, Unit>() {
            override fun doInBackground() = service.load()
            override fun done() {
                try {
                    val result = get()
                    jobs = result.jobs
                    unavailable = result.unavailable.size
                    page = 0
                    render()
                } catch (_: Exception) {
                    status.text = "Job boards unavailable. Check your connection and reload."
                } finally {
                    refresh.isEnabled = true
                }
            }
        }.execute()
    }

    private fun render() {
        val matches = JobMatcher.select(jobs, filter.text, family.selectedItem as String, locationFilter.selectedItem as String)
        val pages = maxOf(1, (matches.size + 2) / 3)
        page = page.coerceIn(0, pages - 1)
        cards.removeAll()
        matches.drop(page * 3).take(3).forEach { match ->
            cards.add(card(match))
            cards.add(Box.createVerticalStrut(10))
        }
        status.text = "${matches.size} matches · Remote or Chicago-area · Ranked by fit" +
            if (unavailable > 0) " · $unavailable feed(s) unavailable" else ""
        pageLabel.text = "Page ${page + 1} of $pages"
        previous.isEnabled = page > 0
        next.isEnabled = page + 1 < pages
        cards.revalidate()
        cards.repaint()
    }

    private fun card(match: JobMatch): JPanel = JPanel(BorderLayout(12, 4)).apply {
        val job = match.job
        background = BudgetValueTheme.highlight
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BudgetValueTheme.secondary),
            BorderFactory.createEmptyBorder(12, 12, 12, 12))
        alignmentX = JComponent.LEFT_ALIGNMENT
        val details = JPanel().apply {
            background = BudgetValueTheme.highlight
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(wrapped("${job.title} · ${job.company}").apply {
                font = font.deriveFont(Font.BOLD, 17f)
            })
            add(JLabel("${match.rating} · ${match.family} · ${job.source}"))
            add(wrapped(listOf(job.arrangement, job.location, job.employment.ifBlank { "Type not listed" },
                job.salary.ifBlank { "Pay not listed" }).joinToString(" · ")))
            add(Box.createVerticalStrut(4))
            add(wrapped("Why it fits — ${match.strengths}"))
            add(wrapped("Check — ${match.cautions}"))
        }
        add(details, BorderLayout.CENTER)
        add(JButton("Apply").apply {
            addActionListener {
                try {
                    Desktop.getDesktop().browse(URI.create(job.url))
                } catch (_: Exception) {
                    JOptionPane.showMessageDialog(view, "Could not open browser. Listing: ${job.url}")
                }
            }
        }, BorderLayout.EAST)
        maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height)
    }

    private fun wrapped(value: String): JTextArea = JTextArea(value).apply {
        isEditable = false
        isFocusable = false
        lineWrap = true
        wrapStyleWord = true
        background = BudgetValueTheme.highlight
        foreground = BudgetValueTheme.foreground
        font = UIManager.getFont("Label.font")
        border = BorderFactory.createEmptyBorder(2, 0, 2, 0)
        columns = 60
        rows = 0
        size = Dimension(540, Short.MAX_VALUE.toInt())
        alignmentX = JComponent.LEFT_ALIGNMENT
        maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height)
    }
}


