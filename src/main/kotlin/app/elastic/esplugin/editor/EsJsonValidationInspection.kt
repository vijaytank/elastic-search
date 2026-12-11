package app.elastic.esplugin.editor

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiFile
import com.fasterxml.jackson.databind.ObjectMapper

/**
 * Inspection that validates JSON in Elasticsearch request bodies.
 *
 * Highlights invalid JSON with an error annotation.
 */
class EsJsonValidationInspection : LocalInspectionTool() {

    private val objectMapper = ObjectMapper()

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): com.intellij.psi.PsiElementVisitor {
        return object : com.intellij.psi.PsiElementVisitor() {
            override fun visitFile(file: PsiFile) {
                if (file.fileType.name != "Elasticsearch Request") return

                val document = FileDocumentManager.getInstance().getDocument(file.virtualFile) ?: return

                val text = file.text
                val parser = RequestParser()
                val requests = parser.parse(text)

                requests.forEach { request ->
                    if (!request.hasBody) return@forEach

                    // Find body offset range
                    val bodyRange = findBodyRange(text, document, request.lineStart, request.lineEnd)
                    if (bodyRange == null) return@forEach

                    val bodyText = document.getText(bodyRange)
                    try {
                        objectMapper.readTree(bodyText)
                    } catch (e: Exception) {
                        val errorMsg = e.message ?: "Invalid JSON"
                        val errorOffset = extractErrorOffset(errorMsg)

                        val highlightStart = bodyRange.startOffset + (if (errorOffset >= 0) errorOffset else 0)
                        val highlightEnd = if (errorOffset >= 0) highlightStart + 1 else bodyRange.endOffset

                        holder.registerProblem(
                            file,
                            "Invalid JSON: $errorMsg",
                            ProblemHighlightType.ERROR,
                            TextRange.create(highlightStart, highlightEnd)
                        )
                    }
                }
            }
        }
    }

    private fun findBodyRange(
        text: String,
        document: Document,
        startLine: Int,
        endLine: Int
    ): TextRange? {
        var bodyStartOffset = -1
        var bodyEndOffset = -1
        var braceDepth = 0
        var inBody = false

        val lines = text.lines()
        lines.withIndex().forEach { (idx, line) ->
            val lineNum = idx + 1
            if (lineNum < startLine || lineNum > endLine) return@forEach

            val trimmed = line.trim()
            if (!inBody && (trimmed.startsWith("{") || trimmed.startsWith("["))) {
                inBody = true
                bodyStartOffset = document.getLineStartOffset(lineNum - 1)
                braceDepth = countBraces(trimmed)
            } else if (inBody) {
                braceDepth += countBraces(trimmed)
                if (braceDepth <= 0) {
                    bodyEndOffset = document.getLineEndOffset(lineNum - 1)
                    inBody = false
                }
            }
        }

        return if (bodyStartOffset >= 0 && bodyEndOffset > bodyStartOffset) {
            TextRange.create(bodyStartOffset, bodyEndOffset)
        } else null
    }

    private fun extractErrorOffset(errorMsg: String): Int {
        val pattern = java.util.regex.Pattern.compile("position (\\d+)")
        val matcher = pattern.matcher(errorMsg)
        return if (matcher.find()) matcher.group(1).toInt() else -1
    }

    private fun countBraces(s: String): Int {
        var depth = 0
        for (c in s) {
            when (c) {
                '{', '[' -> depth++
                '}', ']' -> depth--
            }
        }
        return depth
    }

    companion object {
        const val INSPECTION_ID = "EsJsonValidation"
    }
}
