package app.hapi.companion.feature.files

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class DownloadsSinkTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun legacyDownloadNameCannotEscapeItsDirectory() {
        val dir = tmp.newFolder("downloads")
        val target = downloadFileFor(dir, "../outside.txt")

        assertEquals(dir.canonicalFile, target.canonicalFile.parentFile)
        assertFalse(target.name.contains("/"))
        assertFalse(target.name.contains("\\"))
    }

    @Test fun legacyDownloadDoesNotOverwriteSameNamedFile() {
        val dir = tmp.newFolder("downloads")
        val first = downloadFileFor(dir, "report.pdf")
        first.writeText("first")
        val second = downloadFileFor(dir, "report.pdf")
        second.writeText("second")

        assertEquals("report.pdf", first.name)
        assertEquals("report (1).pdf", second.name)
        assertEquals("first", first.readText())
        assertEquals("second", second.readText())
        assertEquals(2, dir.listFiles()?.size)
    }

    @Test fun blankDownloadNameFallsBackToSafeFile() {
        val dir = tmp.newFolder("downloads")
        val target = downloadFileFor(dir, "   ")

        assertEquals("hapi-file", target.name)
        assertTrue(target.parentFile == dir)
    }
}
