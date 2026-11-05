package app.hapi.companion.feature.sessions

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 归档会话的入口与过滤（2026-10-11 曹大人）。
 *
 * 病根：设置里「收纳已归档会话」一开，归档的就从列表里消失，**再没有任何入口**
 * 能找到它们。这里钉住修法——归档视图压过收纳开关，且只在真有归档时才出现入口。
 */
class SessionListArchivedTest {
    @get:Rule val compose = createComposeRule()

    private fun row(id: String, archived: Boolean) = SessionRowUi(
        summary = SessionSummary(
            id = id,
            active = false,
            metadata = SessionSummaryMetadata(
                path = "/tmp/$id",
                lifecycleState = if (archived) "archived" else "running",
            ),
        ),
        title = id,
        subtitle = null,
        meta = null,
        flavor = "claude",
        unread = false,
    )

    private val rows = listOf(row("a", false), row("b", true), row("c", true))

    @Test fun toggleOnHidesArchived() {
        assertEquals(listOf("a"), visibleSessionRows(rows, archivedOnly = false, hideArchived = true).map { it.id })
    }

    @Test fun toggleOffShowsEverything() {
        assertEquals(
            listOf("a", "b", "c"),
            visibleSessionRows(rows, archivedOnly = false, hideArchived = false).map { it.id },
        )
    }

    /** 归档视图**压过**收纳开关——这就是「藏起来的还能找回来」的那条保证。 */
    @Test fun archivedViewOverridesTheToggle() {
        assertEquals(
            listOf("b", "c"),
            visibleSessionRows(rows, archivedOnly = true, hideArchived = true).map { it.id },
        )
        assertEquals(
            listOf("b", "c"),
            visibleSessionRows(rows, archivedOnly = true, hideArchived = false).map { it.id },
        )
    }

    @Test fun entryCountsOnlyArchived() {
        assertEquals(2, archivedSessionCount(rows))
        assertEquals(0, archivedSessionCount(listOf(row("a", false))))
    }

    /**
     * 入口本身：文字要念得出数量、整行可点、读屏能拿到。
     *
     * 这条是**替代实机验收**的——模拟器上验它得先归档一个会话，而 hub 和网页端
     * 都没有「取消归档」，那是不可逆的，不能拿真实数据试。
     */
    @Test fun entryShowsCountAndIsClickable() {
        var clicked = false
        compose.setContent {
            HapiTheme {
                ArchivedEntry(count = 3, showing = false, onClick = { clicked = true })
            }
        }
        val labels = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(labels.getString(R.string.sessions_archived_entry, 3))
            .assertIsDisplayed()
            .performClick()
        assertTrue("点了要回调上去", clicked)
    }

    @Test fun entrySwitchesToBackAffordanceWhileShowing() {
        compose.setContent {
            HapiTheme { ArchivedEntry(count = 3, showing = true, onClick = {}) }
        }
        val labels = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(labels.getString(R.string.sessions_archived_back)).assertIsDisplayed()
    }
}
