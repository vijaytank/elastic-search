package app.elastic.esplugin.core

import org.apache.http.HttpEntityEnclosingRequest
import org.apache.http.HttpRequest
import org.apache.http.HttpRequestInterceptor
import org.apache.http.protocol.HttpContext
import org.apache.http.util.EntityUtils
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin AWS Signature Version 4 (SigV4) HTTP request signer.
 *
 * Supports both AWS Managed OpenSearch (`service = "es"`) and
 * AWS OpenSearch Serverless (`service = "aoss"`), adding `x-amz-date`,
 * `x-amz-content-sha256`, optional `x-amz-security-token`, and `Authorization`.
 */
class AwsSigV4Signer(
    private val config: AwsSigV4Config,
    private val defaultHost: String,
    private val clock: () -> Instant = { Instant.now() }
) : HttpRequestInterceptor {

    override fun process(request: HttpRequest, context: HttpContext?) {
        val now = clock()
        val amzDate = AMZ_DATE_FORMAT.format(now)
        val dateStamp = DATE_STAMP_FORMAT.format(now)

        val uri = URI.create(request.requestLine.uri)
        val hostHeader = request.getFirstHeader("Host")?.value ?: defaultHost
        val canonicalUri = normalizePath(uri.rawPath ?: "/")
        val canonicalQuery = canonicalizeQuery(uri.rawQuery)

        val payloadBytes = extractPayloadBytes(request)
        val payloadHash = sha256Hex(payloadBytes)

        request.setHeader("Host", hostHeader)
        request.setHeader("x-amz-date", amzDate)
        request.setHeader("x-amz-content-sha256", payloadHash)
        if (config.sessionToken.isNotBlank()) {
            request.setHeader("x-amz-security-token", config.sessionToken)
        }

        val headersToSign = sortedMapOf<String, String>(
            "host" to hostHeader.trim(),
            "x-amz-content-sha256" to payloadHash,
            "x-amz-date" to amzDate
        )
        if (config.sessionToken.isNotBlank()) {
            headersToSign["x-amz-security-token"] = config.sessionToken.trim()
        }

        val signedHeaders = headersToSign.keys.joinToString(";")
        val canonicalHeaders = headersToSign.entries.joinToString("\n") { "${it.key}:${it.value}" } + "\n"

        val canonicalRequest = listOf(
            request.requestLine.method.uppercase(),
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeaders,
            payloadHash
        ).joinToString("\n")

        val credentialScope = "$dateStamp/${config.region}/${config.service}/aws4_request"
        val stringToSign = listOf(
            ALGORITHM,
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8))
        ).joinToString("\n")

        val signingKey = deriveSigningKey(config.secretKey, dateStamp, config.region, config.service)
        val signature = hmacSha256(signingKey, stringToSign.toByteArray(StandardCharsets.UTF_8)).toHex()

        val authHeader = "$ALGORITHM Credential=${config.accessKey}/$credentialScope, " +
            "SignedHeaders=$signedHeaders, Signature=$signature"
        request.setHeader("Authorization", authHeader)
    }

    private fun extractPayloadBytes(request: HttpRequest): ByteArray {
        if (request is HttpEntityEnclosingRequest && request.entity != null) {
            return EntityUtils.toByteArray(request.entity)
        }
        return ByteArray(0)
    }

    private fun normalizePath(rawPath: String): String {
        if (rawPath.isEmpty()) return "/"
        return if (rawPath.startsWith("/")) rawPath else "/$rawPath"
    }

    private fun canonicalizeQuery(rawQuery: String?): String {
        if (rawQuery.isNullOrBlank()) return ""
        return rawQuery.split("&")
            .filter { it.isNotEmpty() }
            .map { pair ->
                val idx = pair.indexOf('=')
                if (idx >= 0) {
                    urlEncode(pair.substring(0, idx)) to urlEncode(pair.substring(idx + 1))
                } else {
                    urlEncode(pair) to ""
                }
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .joinToString("&") { "${it.first}=${it.second}" }
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~")

    private fun deriveSigningKey(secretKey: String, dateStamp: String, region: String, service: String): ByteArray {
        val kSecret = "AWS4$secretKey".toByteArray(StandardCharsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp.toByteArray(StandardCharsets.UTF_8))
        val kRegion = hmacSha256(kDate, region.toByteArray(StandardCharsets.UTF_8))
        val kService = hmacSha256(kRegion, service.toByteArray(StandardCharsets.UTF_8))
        return hmacSha256(kService, "aws4_request".toByteArray(StandardCharsets.UTF_8))
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    companion object {
        private const val ALGORITHM = "AWS4-HMAC-SHA256"
        private val AMZ_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        private val DATE_STAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)
    }
}
