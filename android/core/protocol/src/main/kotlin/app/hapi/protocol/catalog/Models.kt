package app.hapi.protocol.catalog

import app.hapi.protocol.wire.ClaudeModelSummary

/**
 * Static model / effort catalogs — data port of `shared/src/models.ts`
 * (`CLAUDE_MODEL_LABELS`) and `shared/src/effort.ts` (`CLAUDE_EFFORT_LABELS`),
 * plus the composer option-list builders from
 * `web/src/components/AssistantChat/claudeModelOptions.ts` /
 * `claudeEffortOptions.ts`. Codex-family model lists are NOT static — they
 * come from `GET /api/sessions/:id/codex-models` per session.
 */
object ClaudeModels {
    /** `CLAUDE_MODEL_LABELS` — declaration order preserved (picker order). */
    val LABELS: Map<String, String> = linkedMapOf(
        "sonnet" to "Sonnet",
        "sonnet[1m]" to "Sonnet 1M",
        "opus" to "Opus",
        "opus[1m]" to "Opus 1M",
        "fable" to "Fable",
        "fable[1m]" to "Fable 1M",
    )

    /** `CLAUDE_MODEL_PRESETS`. */
    val PRESETS: List<String> = LABELS.keys.toList()

    /** `getClaudeModelLabel`: trimmed lookup; unknown/blank → null. */
    fun label(model: String?): String? {
        val trimmed = model?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return LABELS[trimmed]
    }

    /** One picker choice from the machine's live catalog. */
    data class ModelChoice(
        val value: String,
        val label: String,
        /** `main` = each family's newest model; `other` = earlier versions. */
        val section: String,
    )

    private fun familyOf(value: String): String =
        value.removePrefix("claude-").split('-', '[').firstOrNull() ?: value

    /**
     * `getClaudeModelChoices`: catalog rows in the CLI's own order, with each
     * family's first row in `main` and the rest in `other`. The catalog's
     * `default` row is omitted; callers render it as the null Default option.
     */
    fun choices(catalog: List<ClaudeModelSummary>): List<ModelChoice> {
        val families = HashSet<String>()
        val choices = catalog
            .filter { it.value != "default" }
            .map { model ->
                val family = familyOf(model.value)
                val section = if (families.add(family)) "main" else "other"
                ModelChoice(
                    value = model.value,
                    label = model.displayName?.takeIf { it.isNotBlank() } ?: model.value,
                    section = section,
                )
            }
        return choices.filter { it.section == "main" } + choices.filter { it.section == "other" }
    }

    /**
     * Composer model rows from the live catalog: Default, a synthetic row for
     * a saved model the catalog no longer lists, then the catalog choices.
     */
    fun catalogOptions(
        catalog: List<ClaudeModelSummary>,
        currentModel: String?,
    ): List<CatalogOption> {
        val normalized = ModelCatalog.normalizeClaudeModel(currentModel)
        // 目录偶尔会把同一 model value 重复列出（别名/大小写/上游重复），
        // 选择器里会出现几行一模一样的字。按 value 去重，保留第一条。
        val listed = choices(catalog)
            .map { CatalogOption(it.value, it.label) }
            .distinctBy { it.value }
        val options = mutableListOf(CatalogOption(value = null, label = "Default"))
        if (normalized != null && listed.none { it.value == normalized }) {
            options += CatalogOption(normalized, label(normalized) ?: normalized)
        }
        options += listed
        return options
    }

    /**
     * `getClaudeEffortLevelsForModel`: undefined when the catalog does not
     * list the model; an empty list means the model has no effort control.
     */
    fun effortLevelsForModel(
        model: String?,
        catalog: List<ClaudeModelSummary>,
    ): List<String>? {
        val key = when {
            model.isNullOrBlank() -> "default"
            model.trim() == "auto" || model.trim() == "default" -> "default"
            else -> model.trim()
        }
        return catalog.firstOrNull { it.value == key }?.effortLevels
    }

    /**
     * Composer effort rows for the model's supported levels. `null` levels
     * means the catalog does not know; callers fall back to the static list.
     * Empty levels hide the effort control entirely.
     */
    fun effortOptionsForLevels(
        currentEffort: String?,
        levels: List<String>?,
    ): List<CatalogOption>? {
        if (levels == null) return ModelCatalog.claudeEffortOptions(currentEffort)
        if (levels.isEmpty()) return null
        val normalized = ModelCatalog.normalizeClaudeEffort(currentEffort)
        val supported = ClaudeEfforts.LEVELS.filter { it in levels }
        val options = mutableListOf<CatalogOption>(CatalogOption(value = null, label = "Auto"))
        if (normalized != null && normalized !in supported) {
            options += CatalogOption(
                normalized,
                ClaudeEfforts.LABELS[normalized]
                    ?: normalized.replaceFirstChar { it.uppercaseChar() },
            )
        }
        supported.forEach { level ->
            options += CatalogOption(level, ClaudeEfforts.LABELS.getValue(level))
        }
        return options
    }

    /** `resolveClaudeEffortForModel`: clear an effort the new model rejects; unknown support keeps it. */
    fun resolveEffort(
        effort: String?,
        model: String?,
        catalog: List<ClaudeModelSummary>,
    ): String? {
        val levels = effortLevelsForModel(model, catalog) ?: return effort
        if (effort == null || effort in levels) return effort
        return null
    }
}

object ClaudeEfforts {
    /** `CLAUDE_EFFORT_LABELS` — ascending order preserved. */
    val LABELS: Map<String, String> = linkedMapOf(
        "low" to "Low",
        "medium" to "Medium",
        "high" to "High",
        "xhigh" to "XHigh",
        "max" to "Max",
    )

    /** `CLAUDE_EFFORT_LEVELS`. */
    val LEVELS: List<String> = LABELS.keys.toList()
}

/**
 * One picker row: `value == null` means "clear back to the agent default"
 * (wire `model: null` / `effort: null`).
 */
data class CatalogOption(
    val value: String?,
    val label: String,
)

object ModelCatalog {
    /**
     * `normalizeClaudeComposerModel`: `auto`/`default`/blank collapse to null
     * (the Default row).
     */
    fun normalizeClaudeModel(model: String?): String? {
        val trimmed = model?.trim()
        if (trimmed.isNullOrEmpty() || trimmed == "auto" || trimmed == "default") return null
        return trimmed
    }

    /**
     * `getClaudeComposerModelOptions`: Default first, then a synthetic row for
     * a current model outside the preset list, then the presets.
     */
    fun claudeModelOptions(currentModel: String?): List<CatalogOption> {
        val normalized = normalizeClaudeModel(currentModel)
        val options = mutableListOf(CatalogOption(value = null, label = "Default"))
        if (normalized != null && normalized !in ClaudeModels.PRESETS) {
            options += CatalogOption(normalized, ClaudeModels.label(normalized) ?: normalized)
        }
        ClaudeModels.PRESETS.forEach { preset ->
            options += CatalogOption(preset, ClaudeModels.label(preset) ?: preset)
        }
        return options
    }

    /** `normalizeClaudeComposerEffort`: lowercased; `auto`/`default`/blank → null. */
    fun normalizeClaudeEffort(effort: String?): String? {
        val trimmed = effort?.trim()?.lowercase()
        if (trimmed.isNullOrEmpty() || trimmed == "auto" || trimmed == "default") return null
        return trimmed
    }

    /** `getClaudeComposerEffortOptions`: Auto first, synthetic current, then levels. */
    fun claudeEffortOptions(currentEffort: String?): List<CatalogOption> {
        val normalized = normalizeClaudeEffort(currentEffort)
        val options = mutableListOf(CatalogOption(value = null, label = "Auto"))
        if (normalized != null && normalized !in ClaudeEfforts.LEVELS) {
            options += CatalogOption(
                normalized,
                ClaudeEfforts.LABELS[normalized]
                    ?: normalized.replaceFirstChar { it.uppercaseChar() },
            )
        }
        ClaudeEfforts.LEVELS.forEach { level ->
            options += CatalogOption(level, ClaudeEfforts.LABELS.getValue(level))
        }
        return options
    }
}
