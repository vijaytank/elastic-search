package app.elastic.esplugin.actions

import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EsErrorKind
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.core.RequestExecutionException
import app.elastic.esplugin.core.RequestGuard
import app.elastic.esplugin.editor.LastResponseHolder
import app.elastic.esplugin.editor.ParsedRequest
import app.elastic.esplugin.editor.RequestParser
import app.elastic.esplugin.editor.ResponseViewerToolWindowFactory
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile

/**
 * Action that executes the Elasticsearch request at the current caret position.
 *
 * Triggered by:
 * - Gutter run icon click
 * - Ctrl+Enter keyboard shortcut
 *
 * All network I/O is delegated to [RequestExecutor], which runs off the EDT
 * and supports cancellation and timeouts.
 */
class RunRequestAction : AnAction("Run Elasticsearch Request") {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return@actionPerformed
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return@actionPerformed
        val psiFile = e.getData(CommonDataKeys.PSI_FILE) ?: return@actionPerformed

        runReadAction {
            val document = PsiDocumentManager.getInstance(project).getDocument(psiFile) ?: return@runReadAction
            val caretOffset = editor.caretModel.offset
            val lineNumber = document.getLineNumber(caretOffset)

            val fileContent = document.getText()
            val requests = RequestParser().parse(fileContent)

            val request = requests.firstOrNull { it.lineStart <= lineNumber + 1 } ?: return@runReadAction

            executeRequest(project, request)
        }
    }

    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        val psiFile = e.getData(CommonDataKeys.PSI_FILE)
        val isEsFile = psiFile?.virtualFile?.extension == "es"
        e.presentation.isEnabled = editor != null && isEsFile
    }

    private fun executeRequest(project: Project, request: ParsedRequest) {
        val connectionService = project.service<ConnectionService>()
        val profile = connectionService.activeProfile ?: return

        // Read-only guard: check before any destructive guard or network I/O
        val guard = RequestGuard()
        val guardResult = guard.check(profile, request)
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            Notifications.Bus.notify(
                com.intellij.notification.Notification(
                    "Elasticsearch Client",
                    "Request blocked",
                    guard.getBlockReason(guardResult),
                    com.intellij.notification.NotificationType.WARNING
                ),
                project
            )
            return
        }

        // Show destructive guard for DELETE requests
        if (request.method.equals("DELETE", ignoreCase = true) ||
            request.path.contains("_delete_by_query")) {
            val result = Messages.showYesNoDialog(
                "This is a destructive request (${request.method} ${request.path}).\nAre you sure you want to execute it?",
                "Confirm Destructive Request",
                null
            )
            if (result != Messages.YES) return
        }

        // Execute in background via RequestExecutor
        ProgressManager.getInstance().run(
            object : com.intellij.openapi.progress.Task.Backgroundable(project, "Executing request", false) {
                override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                    try {
                        val executor = RequestExecutor()
                        val responseBody = executor.executeOrThrow(profile, request, indicator = indicator)

                        // UI update must be on EDT
                        ApplicationManager.getApplication().invokeLater {
                            showResponse(project, request, responseBody)
                        }
                    } catch (ex: RequestExecutionException) {
                        ApplicationManager.getApplication().invokeLater {
                            showError(project, ex.kind, ex.message)
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            val kind = EsErrorKind.fromException(ex)
                            showError(project, kind, ex.message)
                        }
                    }
                }
            }
        )
    }

    private fun showResponse(
        project: Project,
        request: ParsedRequest,
        responseBody: String
    ) {
        // Store response for the viewer tool window
        LastResponseHolder.set(responseBody, "${request.method} ${request.path}")

        // Open response viewer tool window
        ResponseViewerToolWindowFactory.show(project)

        Notifications.Bus.notify(
            Notification(
                "Elasticsearch Client",
                "Request executed: ${request.method} ${request.path}",
                "Response received (${responseBody.length} bytes). Open Response Viewer tool window to see details.",
                NotificationType.INFORMATION
            ),
            project
        )
    }

    private fun showError(
        project: Project,
        kind: EsErrorKind,
        message: String?
    ) {
        Notifications.Bus.notify(
            Notification(
                "Elasticsearch Client",
                "Request failed",
                "${kind.message}: $message",
                kind.notificationType
            ),
            project
        )
    }

    companion object {
        const val ACTION_ID = "Elastic.RunRequest"
    }
}
