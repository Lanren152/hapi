package app.hapi.companion.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 全仓动画与浮层架构门禁（2026-12-14）。
 *
 * 锁死 `ANIMATION_UNIFICATION_PLAN.md` 定稿的 5 条红线，防止业务页面绕开统一宿主、
 * 私画背景底板或手写横推导致跨页闪烁与风格割裂。
 */
class AnimationArchitectureTest {

    private fun companionMainDir(): File {
        val candidates = listOf(
            File("src/main/kotlin/app/hapi/companion"),
            File("app/src/main/kotlin/app/hapi/companion"),
            File("C:/hapi-pub/android/app/src/main/kotlin/app/hapi/companion"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Cannot locate src/main/kotlin/app/hapi/companion from ${File(".").absolutePath}")
    }

    private fun stripComments(source: String): String {
        val noBlock = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        return noBlock.lines().joinToString("\n") { line ->
            val idx = line.indexOf("//")
            if (idx >= 0) line.substring(0, idx) else line
        }
    }

    private fun featureKotlinFiles(): List<File> {
        val featureDir = File(companionMainDir(), "feature")
        assertTrue("feature directory must exist: ${featureDir.absolutePath}", featureDir.isDirectory)
        return featureDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun allTopLevelRoutesUseWithNavTransitionState() {
        val navFile = File(companionMainDir(), "Navigation.kt")
        assertTrue("Navigation.kt must exist", navFile.isFile)
        val clean = stripComments(navFile.readText(Charsets.UTF_8))
        val navHostIdx = clean.indexOf("NavHost(")
        assertTrue("NavHost( not found in Navigation.kt", navHostIdx >= 0)

        val bodyStart = clean.indexOf('{', clean.indexOf(')', navHostIdx))
        assertTrue("NavHost body block not found", bodyStart >= 0)

        var depth = 0
        var bodyEnd = -1
        for (i in bodyStart until clean.length) {
            when (clean[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        bodyEnd = i
                        break
                    }
                }
            }
        }
        assertTrue("NavHost closing brace not found", bodyEnd > bodyStart)
        val navBody = clean.substring(bodyStart + 1, bodyEnd)

        val violations = mutableListOf<String>()
        var searchFrom = 0
        while (true) {
            val compIdx = navBody.indexOf("composable(", searchFrom)
            if (compIdx < 0) break
            val sigEnd = navBody.indexOf(')', compIdx)
            val blockStart = navBody.indexOf('{', sigEnd)
            var bDepth = 0
            var blockEnd = -1
            for (i in blockStart until navBody.length) {
                when (navBody[i]) {
                    '{' -> bDepth++
                    '}' -> {
                        bDepth--
                        if (bDepth == 0) {
                            blockEnd = i
                            break
                        }
                    }
                }
            }
            val header = navBody.substring(compIdx, blockStart).replace(Regex("\\s+"), " ").trim()
            val block = navBody.substring(blockStart, blockEnd + 1)
            if (!block.contains("WithNavTransitionState(")) {
                violations += header
            }
            searchFrom = blockEnd + 1
        }
        assertTrue(
            "Top-level composable routes missing WithNavTransitionState(: $violations",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsManualHorizontalSlides() {
        val pattern = Regex("\\b(slideInHorizontally|slideOutHorizontally)\\s*\\(")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ must use HapiTabContent instead of manual horizontal slides:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsRawMaterialPopupsAndDialogs() {
        val pattern = Regex("(?<![A-Za-z0-9_])(ModalBottomSheet|AlertDialog|DropdownMenu|Dialog|Popup)\\s*\\(")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ must use HapiModalBottomSheet / HapiAlertDialog / HapiDropdownMenu / HapiFullscreenOverlay:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsDirectHapiBackdrop() {
        val pattern = Regex("\\bHapiBackdrop\\s*\\(")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ must not draw HapiBackdrop() directly:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsOverridingTransitionSettled() {
        val pattern = Regex("\\bLocalPageTransitionSettled\\s+provides\\b")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            if (file.name == "ChatHost.kt") continue
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ (except ChatHost.kt) must not override LocalPageTransitionSettled:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsRawMaterialInteractiveControls() {
        val pattern = Regex("(?<![A-Za-z0-9_])(Switch|Slider|Button|OutlinedButton|TextButton)\\s*\\(")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ must use HapiSwitch / HapiSlider / HapiPrimaryButton / HapiSecondaryButton / HapiTextButton:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsPageLevelRawScaffolds() {
        val allowedFiles = setOf("ChatHost.kt", "ChatScreen.kt", "ChatSearchSheet.kt")
        val pattern = Regex("(?<![A-Za-z0-9_])(Scaffold|TopAppBar|CenterAlignedTopAppBar)\\s*\\(")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            if (file.name in allowedFiles) continue
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ (except $allowedFiles) must use HapiOverlayScaffold + HapiFloatingTopBar:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun featureLayerForbidsDirectHazeEffect() {
        val pattern = Regex("\\bhazeEffect\\s*\\(")
        val violations = mutableListOf<String>()
        for (file in featureKotlinFiles()) {
            val clean = stripComments(file.readText(Charsets.UTF_8))
            clean.lines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line)) {
                    violations += "${file.name}:${idx + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "feature/ must not call hazeEffect() directly; route through HapiGlassBackdrop or hapiLiquidGlass:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }
}
