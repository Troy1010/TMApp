package tmapp

data class Job(
    val title: String,
    val company: String,
    val location: String,
    val url: String,
    val source: String,
    val arrangement: String,
    val employment: String,
    val salary: String,
    val description: String,
    val level: String = "",
    val maxAnnualUsd: Int? = null
)

data class JobMatch(
    val job: Job,
    val family: String,
    val rating: String,
    val strengths: String,
    val cautions: String,
    val score: Int
)

/** Transparent heuristics based on Troy's stated background and preferences. */
object JobMatcher {
    private val android = Regex("\\b(android|kotlin|mobile)\\b", RegexOption.IGNORE_CASE)
    private val software = Regex("\\b(software engineer|software developer|java developer|java engineer|kotlin engineer|full.?stack|backend engineer|backend developer|\\.net developer|\\.net engineer|c# developer|c# engineer|application developer)\\b", RegexOption.IGNORE_CASE)
    private val qa = Regex("\\b(qa|sdet|quality assurance|test automation|automation test)\\b", RegexOption.IGNORE_CASE)
    private val support = Regex("\\b(technical support|application support|product support|support engineer|support analyst|support specialist)\\b", RegexOption.IGNORE_CASE)
    private val solutions = Regex("\\b(implementation engineer|solutions engineer|solution engineer|implementation consultant|solutions consultant|integration engineer)\\b", RegexOption.IGNORE_CASE)
    private val unwanted = Regex("\\b(staff|principal|director|manager|vice president|vp|intern|internship|graduate program|hardware|electrical|mechanical|sales development)\\b", RegexOption.IGNORE_CASE)
    private val stack = Regex("kotlin|android|\\bjava\\b|c#|asp\\.net|\\.net|typescript|react|next\\.js|\\bsql\\b", RegexOption.IGNORE_CASE)

    fun assess(job: Job): JobMatch? {
        val title = job.title
        if (unwanted.containsMatchIn(title)) return null
        val family = when {
            qa.containsMatchIn(title) -> "QA automation"
            support.containsMatchIn(title) -> "Support"
            solutions.containsMatchIn(title) -> "Implementation / solutions"
            android.containsMatchIn(title) && Regex("android|mobile", RegexOption.IGNORE_CASE).containsMatchIn(title) -> "Android"
            software.containsMatchIn(title) -> "Software engineering"
            else -> return null
        }
        // A generic mobile title can refer to non-Android work.
        val text = "$title ${job.description}"
        if (family == "Android" && !Regex("android|kotlin", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
        if (family == "QA automation" && !Regex("automation|automated|sdet", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
        val tech = stack.findAll(text).map { it.value.lowercase() }.distinct().take(5).toList()
        val base = when (family) {
            "Android" -> 100
            "Software engineering" -> 88
            "Support" -> 76
            "QA automation" -> 73
            else -> 67
        }
        val senior = Regex("\\b(senior|sr\\.?|lead)\\b", RegexOption.IGNORE_CASE).containsMatchIn(title)
        val specialized = listOf("5+ years of qa", "5 years of qa", "8+ years", "10+ years", "active clearance", "pe license")
            .filter { text.contains(it, true) }
        val recruiter = Regex("staffing|recruit|tech jobs|talent solutions|consulting partners|parallel partners", RegexOption.IGNORE_CASE)
            .containsMatchIn(job.company)
        val aiRequired = Regex("AI (required|first)|AI-first", RegexOption.IGNORE_CASE).containsMatchIn(title)
        val mobileMismatch = family == "Android" && Regex("react native|ios/Android|Android & iOS", RegexOption.IGNORE_CASE).containsMatchIn(title)
        val earlyCareerGate = title.contains("software engineer", true) && text.contains("internship or co-op", true)
        val score = base + minOf(tech.size * 3, 12) +
            (if (job.source != "Himalayas") 8 else 0) -
            (if (recruiter) 12 else 0) - (if (aiRequired) 9 else 0) -
            (if (mobileMismatch) 8 else 0) - (if (earlyCareerGate) 12 else 0) +
            (if (job.arrangement == "Remote") 3 else 0) -
            (if ((job.maxAnnualUsd ?: 100000) < 70000) 20 else 0) -
            (if (senior) 5 else 0) - specialized.size * 8
        val strengths = when (family) {
            "Android" -> "Production Android experience at GM"
            "Software engineering" -> "Production development and cross-functional delivery"
            "Support" -> "Engineering troubleshooting and technical communication"
            "QA automation" -> "Programming, unit testing and CI experience"
            else -> "Technical problem-solving and collaboration"
        } + if (tech.isEmpty()) "" else " · mentions ${tech.joinToString(", ")}"
        val cautions = mutableListOf<String>()
        when (family) {
            "Support" -> cautions += "Check customer-facing support and on-call expectations"
            "QA automation" -> cautions += "Dedicated QA tenure and framework ownership may be screened"
            "Implementation / solutions" -> cautions += "Check client-facing, travel and product-specific requirements"
        }
        if (recruiter) cautions += "Verify the hiring employer and contract terms"
        if (aiRequired) cautions += "Confirm expectations for AI-assisted development"
        if (mobileMismatch) cautions += "Check native Android versus cross-platform requirements"
        if (earlyCareerGate) cautions += "Early-career or internship screening may apply"
        if (job.maxAnnualUsd != null && job.maxAnnualUsd < 70000) cautions += "Listed pay is below your target"
        if (senior) cautions += "Review scope and years required for the senior title"
        if (specialized.isNotEmpty()) cautions += "Posting mentions ${specialized.joinToString(", ")}"
        if (job.employment.contains("contract", true)) cautions += "Confirm W-2/C2C terms, rate and benefits"
        if (job.arrangement == "Local · verify arrangement") cautions += "Confirm onsite days and commute"
        if (job.arrangement == "Remote · verify eligibility") cautions += "Confirm Illinois eligibility"
        return JobMatch(job, family, when {
            score >= 92 -> "Strong fit"
            score >= 77 -> "Plausible fit"
            else -> "Stretch"
        }, strengths, cautions.joinToString(". ").ifBlank { "Check specific stack and degree requirements" }, score)
    }

    fun select(jobs: List<Job>, filter: String, family: String, arrangement: String): List<JobMatch> {
        val sorted = jobs.asSequence().mapNotNull(::assess)
            .filter { family == "All roles" || it.family == family }
            .filter { arrangement == "All locations" || it.job.arrangement.startsWith(arrangement) }
            .filter { filter.isBlank() || "${it.job.title} ${it.job.company} ${it.job.location}".contains(filter.trim(), true) }
            .sortedWith(compareByDescending<JobMatch> { it.score }.thenBy { it.job.company })
            .distinctBy { it.job.url.substringBefore('?').trimEnd('/') }
            .distinctBy { it.job.company.lowercase().trim() + "|" + it.job.title.lowercase().trim() }
            .toList()
        if (family != "All roles" || sorted.size < 3) return sorted
        // Show a mix of credible engineering and adjacent roles on the first page.
        val first = mutableListOf(sorted.first())
        val remaining = sorted.drop(1).toMutableList()
        for (group in listOf("Android", "Software engineering", "Adjacent")) {
            if (first.size == 3) break
            fun matchesGroup(m: JobMatch) = if (group == "Adjacent")
                m.family !in setOf("Android", "Software engineering") else m.family == group
            if (first.any(::matchesGroup)) continue
            val candidate = remaining.firstOrNull { matchesGroup(it) && it.score >= 75 }
            if (candidate != null) {
                first.add(candidate)
                remaining.remove(candidate)
            }
        }
        while (first.size < 3 && remaining.isNotEmpty()) first.add(remaining.removeAt(0))
        return first + remaining
    }
}

