package app.hapi.companion.feature.files

import kotlin.test.Test
import kotlin.test.assertEquals

class FileReadErrorKindTest {

    @Test
    fun `a path outside the workspace is not a connection problem`() {
        val message = "Access denied: Path 'D:/rain/report.md' is outside the working directory"

        assertEquals(FileReadErrorKind.OutsideWorkspace, fileReadErrorKind(message))
    }

    @Test
    fun `a missing file keeps its own message`() {
        assertEquals(FileReadErrorKind.Missing, fileReadErrorKind("ENOENT: no such file or directory"))
    }

    @Test
    fun `anything else falls back to the generic message`() {
        assertEquals(FileReadErrorKind.Generic, fileReadErrorKind("socket closed"))
        assertEquals(FileReadErrorKind.Generic, fileReadErrorKind(null))
    }
}
