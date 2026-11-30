package app.hapi.companion.feature.home

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class HomeTopBarTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val configuration = mutableStateOf(Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) })
    private val filtered = mutableStateOf(false)
    private val actions = mutableListOf<String>()

    private fun mount() {
        compose.setContent {
            val config = configuration.value
            CompositionLocalProvider(
                LocalContext provides context.createConfigurationContext(config),
                LocalConfiguration provides config,
                LocalDensity provides Density(LocalDensity.current.density, config.fontScale),
            ) {
                HapiTheme {
                    Box(Modifier.width(320.dp).testTag("home-bar")) {
                        HomeTopBar(
                            activeHubUrl = "https://alpha.example",
                            pairedHubs = listOf("https://alpha.example", "https://beta.example"),
                            hasActiveFilter = filtered.value,
                            onOpenFilters = { actions += "filters" },
                            onSwitchHub = { actions += it },
                            onPairAnotherHub = { actions += "pair" },
                            onOpenSettings = { actions += "settings" },
                            onSignOut = { actions += "sign-out" },
                        )
                    }
                }
            }
        }
    }

    private fun label(id: Int) = context.createConfigurationContext(configuration.value).getString(id)
    private fun openHubMenu() = compose.onNodeWithContentDescription(label(R.string.home_hub_menu)).performClick()

    /**
     * 标题居中契约（2026-11-24 例程中心 IA 修订）：
     * 右上角只保留「搜索 + ⋯」两个动作，左侧一个 hub 菜单。
     * - 常规字号：320dp 下标题仍应接近居中（≤48dp 偏移）且不压图标；
     * - 200% 大字：优先保证标题完整可读、不与图标重叠。
     */
    @Test fun titleStaysCenteredWithIconOnlyActionsInBothLanguagesAndLargeFonts() {
        mount()
        for (locale in listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE)) {
            for (fontScale in listOf(1f, 2f)) {
                compose.runOnIdle {
                    configuration.value = Configuration(configuration.value).apply { setLocale(locale); this.fontScale = fontScale }
                }
                val title = compose.onNodeWithText(label(R.string.sessions_section_sessions)).getUnclippedBoundsInRoot()
                val bar = compose.onNodeWithTag("home-bar").getUnclippedBoundsInRoot()
                val nav = compose.onNodeWithContentDescription(label(R.string.home_hub_menu)).getUnclippedBoundsInRoot()
                val search = compose.onNodeWithContentDescription(label(R.string.sessions_search_open))
                    .getUnclippedBoundsInRoot()
                if (fontScale == 1f) {
                    assertTrue(
                        "Title must stay inside the bar ($locale)",
                        title.left >= bar.left && title.right <= bar.right,
                    )
                    assertTrue(
                        "Title must not overlap the nav icon ($locale)",
                        title.left >= nav.right - 1.dp,
                    )
                    assertTrue(
                        "Title must not overlap the action icons ($locale)",
                        title.right <= search.left + 1.dp,
                    )
                    assertTrue(
                        "Title must stay near the center ($locale)",
                        kotlin.math.abs(
                            (title.left.value + title.right.value) / 2 -
                                (bar.left.value + bar.right.value) / 2,
                        ) <= 48f,
                    )
                } else {
                    assertTrue(
                        "Large font: title must stay inside the bar ($locale)",
                        title.left >= bar.left && title.right <= bar.right,
                    )
                    assertTrue(
                        "Large font: title must not overlap the nav icon ($locale)",
                        title.left >= nav.right - 1.dp,
                    )
                    assertTrue(
                        "Large font: title must not overlap the action icons ($locale)",
                        title.right <= search.left + 1.dp,
                    )
                }
                compose.onNodeWithText(label(R.string.sessions_filters)).assertDoesNotExist()
                compose.onNodeWithText(label(R.string.home_hub)).assertDoesNotExist()
                compose.onNodeWithContentDescription(label(R.string.home_hub_menu)).assertIsDisplayed()
                    .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
                compose.onNodeWithContentDescription(label(R.string.home_more)).assertIsDisplayed()
                    .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            }
        }
    }

    /**
     * 2026-11-24 IA：hub 菜单只管切换/配对/退出；筛选、日程、设置都在右上角 ⋯。
     */
    @Test fun hubMenuOwnsSwitchPairAndSignOutWhileMoreMenuOpensSettings() {
        mount()
        compose.onNodeWithContentDescription(label(R.string.home_menu)).assertDoesNotExist()
        openHubMenu()
        compose.onNodeWithText("alpha.example").assertIsSelected().performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
        openHubMenu()
        compose.onNodeWithText("beta.example").assertIsNotSelected().performClick()
        openHubMenu()
        compose.onAllNodesWithText(label(R.string.home_pair_another)).assertCountEquals(1)
        compose.onNodeWithText(label(R.string.home_pair_another)).performClick()
        openHubMenu()
        compose.onAllNodesWithText(label(R.string.home_settings)).assertCountEquals(0)
        compose.onNodeWithText(label(R.string.home_sign_out)).performClick()
        compose.runOnIdle { assertEquals(listOf("https://beta.example", "pair", "sign-out"), actions) }
        compose.onNodeWithText("alpha.example").assertDoesNotExist()
        // 设置从右上角 ⋯ 菜单进入。
        compose.onNodeWithContentDescription(label(R.string.home_more)).performClick()
        compose.onNodeWithText(label(R.string.home_settings)).performClick()
        compose.runOnIdle {
            assertEquals(listOf("https://beta.example", "pair", "sign-out", "settings"), actions)
        }
    }

    /** 筛选从 ⋯ 菜单进入（2026-11-24）：入口仍常驻，并保留过滤生效的角标/状态描述。 */
    @Test fun filterActionLivesInMoreMenuAndShowsAppliedState() {
        mount()
        compose.onNodeWithContentDescription(label(R.string.home_more)).performClick()
        compose.onNodeWithText(label(R.string.home_filter)).performClick()
        compose.runOnIdle { assertEquals(listOf("filters"), actions); filtered.value = true }
        compose.onNodeWithContentDescription(label(R.string.home_more))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label(R.string.sessions_filters_active)))
            .assertIsDisplayed()
            .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        val title = compose.onNodeWithText(label(R.string.sessions_section_sessions)).getUnclippedBoundsInRoot()
        assertEquals(160f, (title.left.value + title.right.value) / 2, 1f)
    }
}
