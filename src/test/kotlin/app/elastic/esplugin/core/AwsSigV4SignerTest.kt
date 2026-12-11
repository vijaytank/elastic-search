package app.elastic.esplugin.core

import org.apache.http.client.methods.HttpPost
import org.apache.http.entity.StringEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class AwsSigV4SignerTest {

    @Test
    fun `signs POST request with SigV4 headers for es and aoss`() {
        val config = AwsSigV4Config(
            accessKey = "AKIAEXAMPLE",
            secretKey = "secretKeyExample",
            sessionToken = "sessionTok",
            region = "us-west-2",
            service = "aoss"
        )
        val fixedTime = Instant.parse("2026-01-15T12:00:00Z")
        val signer = AwsSigV4Signer(config, "abc.us-west-2.aoss.amazonaws.com", clock = { fixedTime })

        val req = HttpPost("/my-index/_search?size=10")
        req.entity = StringEntity("{\"query\":{\"match_all\":{}}}")

        signer.process(req, null)

        val auth = req.getFirstHeader("Authorization")?.value
        assertNotNull(auth)
        assertTrue(auth!!.startsWith("AWS4-HMAC-SHA256 Credential=AKIAEXAMPLE/20260115/us-west-2/aoss/aws4_request,"))
        assertTrue(auth.contains("SignedHeaders=host;x-amz-content-sha256;x-amz-date;x-amz-security-token"))
        assertEquals("20260115T120000Z", req.getFirstHeader("x-amz-date")?.value)
        assertEquals("sessionTok", req.getFirstHeader("x-amz-security-token")?.value)
        assertNotNull(req.getFirstHeader("x-amz-content-sha256")?.value)
    }
}
