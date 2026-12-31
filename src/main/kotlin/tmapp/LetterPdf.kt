package tmapp

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType0Font
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.*
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object LetterPdf {
    fun save(job: Job, body: String, root: Path = Path.of(System.getenv("LOCALAPPDATA"), "TMAutoFill", "Letters")): Path {
        require(body.length in 250..6000 && job.url.startsWith("https://"))
        val id = MessageDigest.getInstance("SHA-256").digest(job.url.toByteArray()).joinToString("") { "%02x".format(it) }
        val dir = Files.createDirectories(root.resolve(id))
        val output = dir.resolve("Cover Letter.pdf")
        val temp = Files.createTempFile(dir, "draft", ".tmp")
        try {
            PDDocument().use { doc ->
                val fonts = Path.of(System.getenv("WINDIR"), "Fonts")
                val serif = PDType0Font.load(doc, fonts.resolve("georgia.ttf").toFile())
                val sans = PDType0Font.load(doc, fonts.resolve("arial.ttf").toFile())
                val page = PDPage()
                doc.addPage(page)
                doc.documentInformation.title = "Cover Letter — ${job.company} — ${job.title}"
                PDPageContentStream(doc, page).use { stream ->
                    fun line(text: String, y: Float, font: PDType0Font, size: Float) {
                        stream.beginText()
                        stream.setFont(font,size)
                        stream.newLineAtOffset(66f,y)
                        stream.showText(text)
                        stream.endText()
                    }
                    stream.setNonStrokingColor(0.09f,0.33f,0.36f)
                    line(LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM d, yyyy",Locale.US)),730f,sans,10f)
                    stream.addRect(66f,716f,480f,1f)
                    stream.fill()
                    stream.setNonStrokingColor(0.11f,0.15f,0.2f)
                    val heading = (job.title+"  /  "+job.company).replace(Regex("\\s+")," ")
                    val title = heading.takeWhileIndexedFit(sans)
                    line(title,690f,sans,12f)
                    val paragraphs = body.trim().lines().filter { it.isNotBlank() }
                    var size = 11.5f
                    while (true) {
                        val lines = mutableListOf<String>()
                        for (p in paragraphs) {
                            var current = ""
                            for (word in p.trim().split(Regex("\\s+"))) {
                                val next = if (current.isEmpty()) word else "$current $word"
                                if (serif.getStringWidth(next)*size/1000 > 480) {
                                    require(current.isNotEmpty() && serif.getStringWidth(word)*size/1000 <= 480)
                                    lines.add(current)
                                    current = word
                                } else current = next
                            }
                            lines.add(current)
                            lines.add("")
                        }
                        val leading = size*1.42f
                        if (lines.sumOf { if(it.isEmpty()) 9.0 else leading.toDouble() } < 612) {
                            var y = 654f
                            for (s in lines) {
                                if (s.isNotEmpty()) line(s,y,serif,size)
                                y -= if (s.isEmpty()) 9f else leading
                            }
                            break
                        }
                        size -= 0.5f
                        require(size >= 10f)
                    }
                }
                doc.save(temp.toFile())
            }
            Files.writeString(dir.resolve("job.txt"),job.url)
            Files.move(temp,output,ATOMIC_MOVE,REPLACE_EXISTING)
            return output
        } finally { Files.deleteIfExists(temp) }
    }

    private fun String.takeWhileIndexedFit(font: PDType0Font): String {
        if (font.getStringWidth(this) <= 40000) return this
        var s = take(110)
        while (font.getStringWidth("$s…") > 40000) s = s.dropLast(1)
        return "$s…"
    }
}
