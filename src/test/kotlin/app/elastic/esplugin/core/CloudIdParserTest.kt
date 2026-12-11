package app.elastic.esplugin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class CloudIdParserTest {

    @Test
    fun `parses valid Elastic Cloud ID into ES and Kibana URLs`() {
        val payload = Base64.getEncoder().encodeToString(
            "us-central1.gcp.cloud.es.io\$es12345\$kb67890".toByteArray(StandardCharsets.UTF_8)
        )
        val cloudId = "my-deployment:$payload"

        val result = CloudIdParser.parse(cloudId)
        assertEquals("my-deployment", result.clusterName)
        assertEquals("https://es12345.us-central1.gcp.cloud.es.io:443", result.elasticsearchUrl)
        assertEquals("https://kb67890.us-central1.gcp.cloud.es.io:443", result.kibanaUrl)
    }

    @Test
    fun `throws on malformed Cloud ID`() {
        assertThrows(IllegalArgumentException::class.java) {
            CloudIdParser.parse("invalid-without-colon")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CloudIdParser.parse("name:not-valid-base64!!!")
        }
    }
}
