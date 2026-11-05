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
    private val showFilters = mutableStateOf(true)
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
                            hasMachineFilters = showFilters.value,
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
     * 标题居中契约（2026-10-08 修订）：
     * - **常规字号**：标题必须严格居中（±1dp）——设计意图；
     * - **200% 大字**：右侧有两个动作图标（筛选 + 设置）、左侧一个，居中与「标题不被截断」
     *   不可能同时满足。这里选择保「标题完整可读、不与图标重叠」——对低视力用户，
     *   多显示一个字比精确居中重要。原断言（任何字号都绝对居中）在加设置齿轮后
     *   必然失败，属于把视觉偏好写死成了硬约束。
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
                val filters = compose.onNodeWithContentDescription(label(R.string.sessions_filters)).getUnclippedBoundsInRoot()
                if (fontScale == 1f) {
                    assertEquals(
                        "Title must be centered at $locale / $fontScale",
                        (bar.left.value + bar.right.value) / 2,
                        (title.left.value + title.right.value) / 2,
                        1f,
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
                        title.right <= filters.left + 1.dp,
                    )
                }
                compose.onNodeWithText(label(R.string.sessions_filters)).assertDoesNotExist()
                compose.onNodeWithText(label(R.string.home_hub)).assertDoesNotExist()
                compose.onNodeWithContentDescription(label(R.string.home_hub_menu)).assertIsDisplayed()
                    .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
                compose.onNodeWithContentDescription(label(R.string.sessions_filters)).assertIsDisplayed()
                    .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            }
        }
    }

    /**
     * 设置已从 hub 菜单独立成右上角齿轮（2026-10-08）：菜单只剩「切换 hub / 配对 /
     * 退出登录」，设置一步直达。这里同时锁定两条：菜单里没有设置、齿轮能进设置。
     */
    @Test fun hubMenuOwnsSwitchPairAndSignOutWhileGearOpensSettings() {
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
        // 齿轮 = 设置入口，分布在右上角、无需展开菜单。
        compose.onNodeWithContentDescription(label(R.string.home_settings)).performClick()
        compose.runOnIdle {
            assertEquals(listOf("https://beta.example", "pair", "sign-out", "settings"), actions)
        }
    }

    @Test fun filterActionShowsAppliedStateAndDisappearsWhenNotNeeded() {
        mount()
        compose.onNodeWithContentDescription(label(R.string.sessions_filters)).performClick()
        compose.runOnIdle { assertEquals(listOf("filters"), actions); filtered.value = true }
        compose.onNodeWithContentDescription(label(R.string.sessions_filters))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label(R.string.sessions_filters_active)))
        compose.runOnIdle { showFilters.value = false }
        compose.onNodeWithContentDescription(label(R.string.sessions_filters)).assertDoesNotExist()
        val title = compose.onNodeWithText(label(R.string.sessions_section_sessions)).getUnclippedBoundsInRoot()
        assertEquals(160f, (title.left.value + title.right.value) / 2, 1f)
    }
}
