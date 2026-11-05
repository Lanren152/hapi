package app.hapi.companion.feature.settings

import app.hapi.companion.feature.files.DownloadedMediaStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 已下载文件的分类（2026-10-18 曹大人提：本地副本要能分类查阅）。
 *
 * 分类按**扩展名**判：离线时没有 mime 可查，扩展名是唯一还能用的线索。
 * 分错类会让文件出现在错误的分组里，用户找不到。
 */
class DownloadedFilesCategoryTest {

    @Test fun extensionsMapToTheRightCategory() {
        assertEquals(DownloadedCategory.Image, categoryOf("chart.png"))
        assertEquals(DownloadedCategory.Image, categoryOf("照片.JPG"))
        assertEquals(DownloadedCategory.Video, categoryOf("demo.mp4"))
        assertEquals(DownloadedCategory.Audio, categoryOf("voice.m4a"))
        assertEquals(DownloadedCategory.Document, categoryOf("报告.pdf"))
        assertEquals(DownloadedCategory.Document, categoryOf("notes.md"))
        assertEquals(DownloadedCategory.Other, categoryOf("firmware.bin"))
        assertEquals(DownloadedCategory.Other, categoryOf("没有扩展名"))
    }

    @Test fun groupsKeepOnlyNonEmptyCategoriesAndPreserveOrder() {
        val items = listOf(
            media("1", "b.pdf"),
            media("2", "a.png"),
            media("3", "c.mp4"),
            media("4", "d.png"),
        )

        val groups = groupByCategory(items)

        assertEquals(
            listOf(DownloadedCategory.Image, DownloadedCategory.Video, DownloadedCategory.Document),
            groups.map { it.first },
        )
        assertEquals(listOf("a.png", "d.png"), groups[0].second.map { it.fileName })
        assertEquals(listOf("c.mp4"), groups[1].second.map { it.fileName })
        assertEquals(listOf("b.pdf"), groups[2].second.map { it.fileName })
        assertTrue("空分类不该出现", groups.none { it.second.isEmpty() })
    }

    @Test fun emptyInputYieldsNoGroups() {
        assertTrue(groupByCategory(emptyList()).isEmpty())
    }

    private fun media(imageId: String, name: String) =
        DownloadedMediaStore.Media(imageId, File("/tmp/$name"))
}
