package tmapp

import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.poi.hwpf.extractor.WordExtractor
import org.apache.poi.xwpf.extractor.XWPFWordExtractor
import org.apache.poi.xwpf.usermodel.XWPFDocument
import java.nio.file.Files
import java.nio.file.Path

internal class ProfileError(message: String) : Exception(message)

internal class CoverLetterProfile(private val settings: Path = Path.of(
    System.getenv("LOCALAPPDATA") ?: throw ProfileError("Windows profile unavailable."), "TMAutoFill"
)) {
    private fun read(key: String, label: String, limit: Int, extract: (Path) -> String): String {
        val error = "Cannot read $label. Check your selection in TMAutoFill → Manage context."
        val text = try {
            val path = Path.of(Files.readString(settings.resolve("$key.path")).trim())
            require(path.isAbsolute && Files.isRegularFile(path) && Files.size(path) in 1..10_485_760L)
            extract(path).replace("\u0000", "").trim()
        } catch (_: Exception) {
            throw ProfileError(error)
        }
        if (text.isBlank()) throw ProfileError("No readable text in $label. Choose a text-based file in TMAutoFill.")
        if (text.length > limit) throw ProfileError("$label exceeds $limit characters. Choose a shorter file in TMAutoFill.")
        return text
    }

    fun resume() = read("resume", "résumé", 24000) { path ->
        when (path.fileName.toString().substringAfterLast('.').lowercase()) {
            "pdf" -> Loader.loadPDF(path.toFile()).use { PDFTextStripper().getText(it) }
            "docx" -> Files.newInputStream(path).use { stream ->
                XWPFWordExtractor(XWPFDocument(stream)).use { it.text }
            }
            "doc" -> Files.newInputStream(path).use { stream -> WordExtractor(stream).use { it.text } }
            else -> error("Unsupported résumé format")
        }
    }

    fun context() = read("context", "context file", 9000) { path ->
        require(path.fileName.toString().substringAfterLast('.').lowercase() in setOf("md", "txt"))
        val bytes = Files.readAllBytes(path)
        val encoding = if (bytes.size >= 2 && (bytes[0].toInt() == -1 && bytes[1].toInt() == -2 ||
                bytes[0].toInt() == -2 && bytes[1].toInt() == -1)) Charsets.UTF_16 else Charsets.UTF_8
        encoding.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    }
}
