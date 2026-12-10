package app.elastic.esplugin.actions

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EsErrorKind
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project

/**
 * Action that tests an Elasticsearch connection in the background.
 *
 * Runs on a background thread (never blocks the EDT) and shows a notification
 * with the cluster info on success or a friendly error message on failure.
 */
class TestConnectionAction : AnAction() {

    companion object {
        const val NOTIFICATION_GROUP = "Elasticsearch.Connection"
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return

        val profile = runReadAction {
            ConnectionService.getInstance().profiles.firstOrNull()
        } ?: return

        testProfile(project, profile)
    }

    private fun testProfile(project: Project, profile: ConnectionProfile) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Testing connection '${profile.name}'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val info = ClientFactory.identifyCluster(profile)
                        ApplicationManager.getApplication().invokeLater {
                            showNotification(
                                project,
                                "Connection successful",
                                "Cluster: ${info.clusterName}\nVersion: ${info.version}\nUUID: ${info.clusterUuid}",
                                NotificationType.INFORMATION
                            )
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            val kind = EsErrorKind.fromException(ex)
                            showNotification(
                                project,
                                "Connection failed: ${profile.name}",
                                "${kind.message}\n${ex.message}",
                                kind.notificationType
                            )
                        }
                    }
                }
            }
        )
    }

    private fun showNotification(
        project: Project,
        title: String,
        content: String,
        type: NotificationType
    ) {
        val notification = Notification(
            NOTIFICATION_GROUP,
            title,
            content,
            type
        )
        Notifications.Bus.notify(notification, project)
    }
}
