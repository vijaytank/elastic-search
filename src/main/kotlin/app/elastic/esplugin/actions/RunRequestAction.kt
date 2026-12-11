package app.elastic.esplugin.actions

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EsErrorKind
import app.elastic.esplugin.editor.LastResponseHolder
import app.elastic.esplugin.editor.ParsedRequest
import app.elastic.esplugin.editor.RequestParser
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import org.apache.http.entity.ContentType
import org.apache.http.entity.StringEntity
import org.apache.http.util.EntityUtils

/**
 * Action that executes the Elasticsearch request at the current caret position.
 *
 * Triggered by:
 * - Gutter run icon click
 * - Ctrl+Enter keyboard shortcut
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

            executeRequest(project, editor, request)
        }
    }

    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        val psiFile = e.getData(CommonDataKeys.PSI_FILE)
        val isEsFile = psiFile?.virtualFile?.extension == "es"
        e.presentation.isEnabled = editor != null && isEsFile
    }

    private fun executeRequest(
        project: Project,
        editor: Editor,
        request: ParsedRequest
    ) {
        val connectionService = project.service<ConnectionService>()
        val profile = connectionService.activeProfile ?: return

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

        // Execute in background
        com.intellij.openapi.progress.ProgressManager.getInstance().run(
            object : com.intellij.openapi.progress.Task.Backgroundable(project, "Executing request", false) {
                override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                    try {
                        val client = ClientFactory.createClient(profile)
                        try {
                            val responseBody = executeHttpRequest(client, request)
                            // UI update must be on EDT
                            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater {
                                showResponse(project, request, responseBody)
                            }
                        } finally {
                            client.close()
                        }
                    } catch (ex: Exception) {
                        com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater {
                            showError(project, ex)
                        }
                    }
                }
            }
        )
    }

    private fun executeHttpRequest(
        client: co.elastic.clients.elasticsearch.ElasticsearchClient,
        request: ParsedRequest
    ): String {
        val transport = client._transport() as co.elastic.clients.transport.rest_client.RestClientTransport
        val restClient = transport.restClient()

        val esRequest = org.elasticsearch.client.Request(request.method.uppercase(), request.path)
        if (request.hasBody) {
            val entity = StringEntity(request.rawBody, ContentType.APPLICATION_JSON)
            esRequest.setEntity(entity)
        }

        val response: org.elasticsearch.client.Response = restClient.performRequest(esRequest)
        val respEntity = response.entity
        return if (respEntity != null) {
            EntityUtils.toString(respEntity, java.nio.charset.StandardCharsets.UTF_8)
        } else ""
    }

    private fun showResponse(
        project: Project,
        request: ParsedRequest,
        responseBody: String
    ) {
        // Store response for the viewer tool window
        LastResponseHolder.set(responseBody, "${request.method} ${request.path}")

        // Open response viewer tool window
        app.elastic.esplugin.editor.ResponseViewerToolWindowFactory.show(project)

        com.intellij.notification.Notifications.Bus.notify(
            com.intellij.notification.Notification(
                "Elasticsearch Client",
                "Request executed: ${request.method} ${request.path}",
                "Response received (${responseBody.length} bytes). Open Response Viewer tool window to see details.",
                com.intellij.notification.NotificationType.INFORMATION
            ),
            project
        )
    }

    private fun showError(project: Project, ex: Exception) {
        val kind = EsErrorKind.fromException(ex)
        Messages.showErrorDialog(
            "${kind.message}: ${ex.message ?: ex::class.simpleName}",
            "Elasticsearch Client"
        )
    }

    companion object {
        const val ACTION_ID = "Elastic.RunRequest"
    }
}
