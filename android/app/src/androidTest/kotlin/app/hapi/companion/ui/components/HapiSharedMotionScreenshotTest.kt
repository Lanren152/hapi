package app.hapi.companion.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.ui.theme.HapiPalette
import app.hapi.companion.ui.theme.HapiRadii
import app.hapi.companion.ui.theme.LocalHapiExtendedColors
import app.hapi.companion.ui.theme.LocalHapiRadii
import app.hapi.companion.ui.theme.LocalHapiSemantic
import app.hapi.companion.ui.theme.hapiThemeTokens
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue

class HapiSharedMotionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun dropdownItemsRemainClickableAfterStagger() {
        var clicked by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                Box {
                    HapiDropdownMenu(expanded = true, onDismissRequest = {}) {
                        DropdownMenuItem(text = { Text("动作一") }, onClick = {})
                        DropdownMenuItem(text = { Text("动作二") }, onClick = { clicked = true })
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("动作二").assertExists().performClick()
        assertTrue(clicked)
    }

    @Test
    fun capturesButtonsAndStatusPillPreview() {
        compose.setContent {
            val tokens = hapiThemeTokens(HapiPalette.GRAPHITE, dark = false)
            CompositionLocalProvider(
                LocalHapiExtendedColors provides tokens.extended,
                LocalHapiSemantic provides tokens.semantic,
                LocalHapiRadii provides HapiRadii.Default,
            ) {
                MaterialTheme(colorScheme = tokens.scheme) {
                    SharedMotionScreenshotContent()
                }
            }
        }
        compose.waitForIdle()

        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.getExternalFilesDir(null), "hapi-shared-motion-p2.png")
        output.outputStream().use { stream ->
            assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream))
        }
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(
            "cp ${output.absolutePath} /sdcard/Download/hapi-shared-motion-p2.png",
        )
        assertTrue(output.length() > 0)
    }
}

@Composable
private fun SharedMotionScreenshotContent() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HapiPrimaryButton(text = "主操作", onClick = {})
        HapiSecondaryButton(text = "次操作", onClick = {})
        HapiTextButton(text = "文字操作", onClick = {})
        Text("状态计数", style = MaterialTheme.typography.titleSmall)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HapiStatusPill(text = "3 个运行中", tone = HapiTone.Running)
            HapiStatusPill(text = "12 个待处理", tone = HapiTone.Attention)
            HapiStatusPill(text = "已完成 128 项", tone = HapiTone.Success)
        }
    }
}
