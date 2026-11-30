package app.hapi.companion.feature.chat.composer

/** 输入条最多显示 6 行；接近上限时按 16 → 15 → 14sp 逐级缩小。 */
internal const val COMPOSER_MAX_VISIBLE_LINES: Int = 6

/**
 * 带滞回的字体档位（F-10）：
 * - 5 行开始缩到 15sp，6 行缩到 14sp；
 * - 缩下去后，14sp 要保持到 ≤4 行、15sp 要保持到 ≤3 行才放大，
 *   避免 5/6 行之间来回抖动。
 */
internal fun nextComposerFontStep(lineCount: Int, currentStep: Int): Int {
    val step = currentStep.coerceIn(0, 2)
    return when {
        lineCount >= COMPOSER_MAX_VISIBLE_LINES -> 2
        lineCount >= 5 -> if (step == 2) 2 else 1
        lineCount <= 3 -> 0
        lineCount <= 4 -> if (step == 2) 1 else step
        else -> step
    }
}
