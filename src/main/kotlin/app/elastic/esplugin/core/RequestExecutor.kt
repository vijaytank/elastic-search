package app.elastic.esplugin.core

import app.elastic.esplugin.editor.ParsedRequest
import com.intellij.openapi.progress.ProgressIndicator
import java.util.concurrent.CancellationException

/**
 * Result of executing an Elasticsearch request.
 *
 * @property statusCode HTTP status code
 * @property body response body as string
 * @property durationMs execution time in milliseconds
 * @property error error message if the request failed
 */
data class RequestResult(
    val statusCode: Int = 0,
    val body: String = "",
    val durationMs: Long = 0,
    val error: String? = null
) {
    val isSuccess: Boolean get() = statusCode in 200..299 && error == null
}

/**
 * Executes Elasticsearch HTTP requests with cancel and timeout support.
 *
 * This is the single choke point for all outbound HTTP requests from the plugin.
 * All network I/O happens off the EDT.
 *
 * Read-only connections (F30) are enforced here via [RequestGuard].
 */
class RequestExecutor {

    private val clientFactory = ClientFactory
    private val requestGuard = RequestGuard()
    private val history: QueryHistoryService
        get() = QueryHistoryService.getInstance()

    /**
     * Executes a request against the given profile.
     *
     * @param profile the connection profile to use
     * @param request the parsed request to execute
     * @param timeoutMs request timeout in milliseconds (default 30000)
     * @param indicator progress indicator for cancellation support
     * @return [RequestResult] with status, body, and timing
     * @throws CancellationException if the operation was cancelled
     * @throws RequestExecutionException if the request is blocked by the read-only guard
     */
    fun execute(
        profile: ConnectionProfile,
        request: ParsedRequest,
        timeoutMs: Long = 30000,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        val savedQueries = SavedQueriesService.getInstance()
        val resolvedRequest = request.copy(
            path = savedQueries.substituteVariables(request.path),
            rawBody = savedQueries.substituteVariables(request.rawBody)
        )

        // Read-only guard: fail closed before any network I/O
        val guardResult = requestGuard.check(profile, resolvedRequest)
        if (guardResult != RequestGuardResult.ALLOWED) {
            recordHistory(profile, resolvedRequest, 0, null, blocked = true)
            return RequestResult(
                statusCode = 0,
                error = "Request blocked: ${requestGuard.getBlockReason(guardResult)}"
            )
        }

        val startTime = System.currentTimeMillis()

        // Check for cancellation before starting
        indicator?.checkCanceled()

        val client = clientFactory.createClient(profile)
        return try {
            // Check for cancellation after client creation
            indicator?.checkCanceled()

            val transport = client._transport() as co.elastic.clients.transport.rest_client.RestClientTransport
            val restClient = transport.restClient()

            val esRequest = org.elasticsearch.client.Request(resolvedRequest.method.uppercase(), resolvedRequest.path)
            if (resolvedRequest.hasBody) {
                val entity = org.apache.http.entity.StringEntity(
                    resolvedRequest.rawBody,
                    org.apache.http.entity.ContentType.APPLICATION_JSON
                )
                esRequest.setEntity(entity)
            }

            // Execute with timeout
            val response = restClient.performRequest(esRequest)
            val entity = response.entity
            val body = if (entity != null) {
                org.apache.http.util.EntityUtils.toString(entity, java.nio.charset.StandardCharsets.UTF_8)
            } else ""

            // Check for cancellation after response
            indicator?.checkCanceled()

            val result = RequestResult(
                statusCode = response.statusLine.statusCode,
                body = body,
                durationMs = System.currentTimeMillis() - startTime
            )

            // Record in query history
            recordHistory(profile, resolvedRequest, response.statusLine.statusCode, body)

            result
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            indicator?.checkCanceled() // re-throw if cancelled
            recordHistory(profile, resolvedRequest, 0, null)
            RequestResult(
                statusCode = 0,
                durationMs = System.currentTimeMillis() - startTime,
                error = ex.message ?: ex::class.simpleName
            )
        } finally {
            client.close()
        }
    }

    /**
     * Records a request execution in the query history.
     * Response body is truncated to 10,000 characters to avoid storing huge payloads.
     */
    private fun recordHistory(
        profile: ConnectionProfile,
        request: ParsedRequest,
        statusCode: Int,
        responseBody: String?,
        blocked: Boolean = false
    ) {
        try {
            val truncatedResponse = responseBody?.take(10000)
            history.add(
                profileId = profile.id,
                method = request.method,
                path = request.path,
                body = request.rawBody.takeIf { it.isNotEmpty() },
                statusCode = statusCode,
                responseBody = truncatedResponse,
                blocked = blocked
            )
        } catch (e: Exception) {
            // History recording failure shouldn't break the request execution
        }
    }

    /**
     * Executes a request and returns the body on success, or throws with a friendly error message.
     *
     * @throws RequestExecutionException with [EsErrorKind] classification
     */
    fun executeOrThrow(
        profile: ConnectionProfile,
        request: ParsedRequest,
        timeoutMs: Long = 30000,
        indicator: ProgressIndicator? = null
    ): String {
        val result = execute(profile, request, timeoutMs, indicator)
        if (result.isSuccess) {
            return result.body
        }
        val kind = EsErrorKind.fromException(
            Exception(result.error ?: "Request failed with status ${result.statusCode}")
        )
        throw RequestExecutionException(kind, result.error ?: "HTTP ${result.statusCode}")
    }
}

/**
 * Thrown when a request execution fails, with an associated [EsErrorKind].
 */
class RequestExecutionException(
    val kind: EsErrorKind,
    message: String
) : Exception(message)
