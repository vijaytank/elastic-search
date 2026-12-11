package app.elastic.esplugin.service

import app.elastic.esplugin.core.ConnectionProfile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class BulkDataServiceTest {

    @Test
    fun `parses NDJSON dump, JSON array, and CSV files`(@TempDir tempDir: Path) {
        val svc = BulkDataService()

        val ndjsonFile = File(tempDir.toFile(), "dump.ndjson")
        ndjsonFile.writeText(
            """
            {"index":{"_index":"idx","_id":"1"}}
            {"name":"alice","age":30}
            {"index":{"_index":"idx","_id":"2"}}
            {"name":"bob","age":25}
            """.trimIndent()
        )
        val ndjsonDocs = svc.parseNdjsonDump(ndjsonFile)
        assertEquals(2, ndjsonDocs.size)
        assertEquals("1", ndjsonDocs[0].first)

        val jsonFile = File(tempDir.toFile(), "docs.json")
        jsonFile.writeText("""[{"_id":"10","_source":{"msg":"hi"}},{"msg":"no-id"}]""")
        val jsonDocs = svc.parseJsonArray(jsonFile)
        assertEquals(2, jsonDocs.size)
        assertEquals("10", jsonDocs[0].first)
        assertEquals(null, jsonDocs[1].first)

        val csvFile = File(tempDir.toFile(), "docs.csv")
        csvFile.writeText("_id,name,city\n1,\"Alice, A.\",NYC\n2,Bob,LA\n")
        val csvDocs = svc.parseCsv(csvFile)
        assertEquals(2, csvDocs.size)
        assertEquals("1", csvDocs[0].first)
    }

    @Test
    fun `import is blocked on read-only connection`(@TempDir tempDir: Path) {
        val svc = BulkDataService()
        val csvFile = File(tempDir.toFile(), "docs.csv")
        csvFile.writeText("name\nAlice\n")
        val readOnlyProfile = ConnectionProfile(name = "prod", urls = listOf("http://localhost:9200"), readOnly = true)

        assertThrows(IllegalStateException::class.java) {
            svc.importFile(readOnlyProfile, "users", DataFormat.CSV, csvFile)
        }
    }
}
