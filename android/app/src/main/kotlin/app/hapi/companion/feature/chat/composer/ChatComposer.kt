package app.hapi.companion.feature.chat.composer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.hapiPressScale
import app.hapi.companion.ui.components.softShadow
import app.hapi.companion.ui.components.softShadowTwoLayer
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.probeBounds
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.feature.chat.ComposerUiState
import app.hapi.companion.feature.chat.attachments.AttachmentPolicy
import app.hapi.companion.feature.chat.attachments.ComposerAttachmentStatus
import app.hapi.companion.feature.chat.attachments.ComposerAttachmentUi
import app.hapi.companion.feature.chat.attachments.rememberChipThumbnail
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiActionGlow
import app.hapi.companion.ui.theme.hapiRimSweep
import app.hapi.companion.ui.theme.hapiLiquidGlass
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.protocol.wire.SlashCommand
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import kotlin.math.roundToInt

/**
 * The chat input card (B-M3a, extended in B-M3ce/B-M3f): attachments and the
 * multiline text field grow above a fixed bottom action row. The trailing
 * primary action is stateful: Stop while a turn runs with an empty draft,
 * otherwise Send (long-press offers "Send & steer" during a turn). The card
 * also hosts dictation and attachment controls, while slash suggestions stay
 * outside so the popup cannot be clipped by the rounded surface.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatComposer(
    state: ComposerUiState,
    /** 转录区的采样源：输入条玻璃在底下取模糊（2026-12-13）。 */
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    /** 文本 + 光标位置一起回报：听写要按光标插入，位置不能丢。 */
    onTextChange: (String, Int) -> Unit,
    onSend: () -> Unit,
    onSendSteer: () -> Unit,
    onAbort: () -> Unit,
    modifier: Modifier = Modifier,
    attachments: List<ComposerAttachmentUi> = emptyList(),
    onAddAttachment: (() -> Unit)? = null,
    onAttachmentRetry: (String) -> Unit = {},
    onAttachmentRemove: (String) -> Unit = {},
    /**
     * 左下角「模型 · 强度」文字入口，与「添加文件」并排。
     * null ⇒ 不显示（预览 / 测试 / 尚未拿到配置）。
     */
    modelLabel: String? = null,
    onOpenModelConfig: (() -> Unit)? = null,
    /**
     * 额度徽标（2026-12-05）：跟在「模型与权限」右侧，显示当前 5 小时窗口的
     * 剩余百分比；点它打开同一个面板看全部窗口。null ⇒ 不显示。
     */
    quotaBadge: String? = null,
    /** 徽标的读屏全文（「5 小时剩余 88%」）；视觉上只放得下缩写。 */
    quotaDescription: String? = null,
    /** V4：输入栏底行紧贴「模型与权限」右侧的上下文剩余条（如「上下文 72%」）。 */
    contextBadge: String? = null,
    contextDescription: String? = null,
    contextLowWarning: Boolean = false,
    onOpenContextUsage: (() -> Unit)? = null,
    /**
     * 「放大编辑」入口：点开后用一个几乎铺满屏幕的编辑框写长文。
     * null ⇒ 不显示（预览 / 测试）。
     */
    onExpandEditor: (() -> Unit)? = null,
    slashSuggestions: List<SlashCommand> = emptyList(),
    onSlashCommandSelected: (SlashCommand) -> Unit = {},
    /** `$` 技能候选（2026-12-06）；与斜杠候选互斥出现。 */
    skillSuggestions: List<SkillSuggestion> = emptyList(),
    onSkillSelected: (SkillSuggestion) -> Unit = {},
    /** `@` 会话提及候选；非空时优先于斜杠候选显示。 */
    mentionSuggestions: List<SessionMentionUi> = emptyList(),
    onSessionMentionSelected: (SessionMentionUi) -> Unit = {},
    /** null ⇒ dictation unavailable (no controller wired) — mic button hidden. */
    dictation: DictationState? = null,
    onDictationToggle: () -> Unit = {},
    onDictationCancel: () -> Unit = {},
    /**
     * 「外接键盘 Enter 发送」：开时单按 Enter 发送，Shift+Enter 换行。
     * Ctrl / ⌘ + Enter 不受这个开关影响，任何时候都发送。
     */
    hardwareEnterSends: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Do not replay an old focus intent when returning from an inspector.
    var handledFocusRequest by remember { mutableLongStateOf(state.focusRequest) }
    // 连按两次 Esc 停止本轮（见 handleComposerKey）。记的是事件自带的时间，不是墙钟。
    var lastEscapeAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.focusRequest) {
        if (state.focusRequest != handledFocusRequest) {
            handledFocusRequest = state.focusRequest
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    // 常显形态（210）：不再按聚焦/草稿收拢。空、未聚焦时也保留附件、输入、
    // 模型与权限、语音、发送，输入区高度保持稳定。
    val recording = dictation as? DictationState.Recording
    // 透明底（2026-11-05）：输入区不再铺一层不透明面色，页面渐变一直铺到
    // 屏幕底边。实心的话底部会跟顶部一样变成一块压上去的板。
    PlainSurface(
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = MaterialTheme.spacing.md)) {
            if (mentionSuggestions.isNotEmpty()) {
                SessionMentionDropdown(
                    suggestions = mentionSuggestions,
                    onSelect = onSessionMentionSelected,
                    modifier = Modifier.padding(bottom = MaterialTheme.spacing.sm),
                )
            } else if (slashSuggestions.isNotEmpty()) {
                SlashCommandDropdown(
                    suggestions = slashSuggestions,
                    onSelect = onSlashCommandSelected,
                    modifier = Modifier.padding(bottom = MaterialTheme.spacing.sm),
                )
            } else if (skillSuggestions.isNotEmpty()) {
                SkillDropdown(
                    suggestions = skillSuggestions,
                    onSelect = onSkillSelected,
                    modifier = Modifier.padding(bottom = MaterialTheme.spacing.sm),
                )
            }
            // 输入条圆角跟主题走；V2.1：软键盘弹起时底角收窄到 12dp。
            val fieldRadius = MaterialTheme.radii.field
            val imeOpen = androidx.compose.foundation.layout.WindowInsets.ime
                .getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            val fieldShape = if (imeOpen) {
                RoundedCornerShape(
                    topStart = fieldRadius,
                    topEnd = fieldRadius,
                    bottomStart = 12.dp,
                    bottomEnd = 12.dp,
                )
            } else {
                RoundedCornerShape(fieldRadius)
            }
            val cardFill = app.hapi.companion.ui.theme.hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow)
            // 琉璃：输入条是页面里唯一的常驻玻璃（2026-12-12）。顶沿薄雾、
            // 底沿内阴影、0.5dp 受光沿口都由 hapiLiquidGlass 画，中间保持清晰，
            // 内容压在光之上。纸张家族没有玻璃色，继续走卡面 + 投影那套。
            val glassField = MaterialTheme.hapi.glassSurface != null
            // 输入条的沿口要跟着焦点走：进入输入即提亮，退出即回落（状态反馈，V-01）。
            val fieldInteraction = remember { MutableInteractionSource() }
            val fieldFocused by fieldInteraction.collectIsFocusedAsState()
            // 浅色主题的玻璃容器要落影（V-14 两层）：白玻璃压在白页上，
            // 只有沿口会看丢；深色主题不投影，黑影在墨绿底上会糊成脏边。
            val glassFill = MaterialTheme.hapi.glassSurface
                ?.compositeOver(MaterialTheme.colorScheme.background)
            PlainSurface(
                color = if (glassField) Color.Transparent else cardFill,
                shape = fieldShape,
                border = if (glassField) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                // A12（2026-11-22）：Material elevation 的底边暗影改成 iOS 式均匀投影；
                // 深色不投影，靠面色差 + 描边立住（§4 材质）。
                modifier = Modifier
                    .fillMaxWidth()
                    // V2 §P2.2：进入输入焦点时沿口扫一道 280ms 高光——
                    // 键盘弹起、光标出现的同时给一个「玻璃被点亮」的确认。
                    .hapiRimSweep(shape = fieldShape, trigger = fieldFocused)
                    .then(
                        when {
                            glassField -> if (MaterialTheme.hapi.isDark || glassFill == null) {
                                Modifier
                            } else {
                                Modifier.drawWithCache {
                                    softShadowTwoLayer(fill = glassFill, cornerRadius = fieldRadius)
                                }
                            }
                            MaterialTheme.hapi.isDark -> Modifier
                            else -> Modifier.drawWithCache { softShadow(cardFill, fieldRadius) }
                        },
                    ),
                // 玻璃底板单独一层压在内容下面：透镜带在按钮外侧的空边里走，
                // 输入的文字、光标、按钮都不进折射层。
                backdrop = if (glassField) {
                    {
                        HapiGlassBackdrop(
                            shape = fieldShape,
                            lensRadius = fieldRadius,
                            lensEdge = 8.dp,
                            hazeState = hazeState,
                            focused = fieldFocused,
                            probeName = "输入条",
                            refract = true,
                        )
                    }
                } else {
                    null
                },
            ) {
                Column(modifier = Modifier.animateContentSize(Motion.Springs.smooth<IntSize>())) {
                    if (attachments.isNotEmpty()) {
                        var previewAttachmentId by remember { mutableStateOf<String?>(null) }
                        val previewableImages = remember(attachments) {
                            attachments
                                .filter { it.mimeType.startsWith("image/") && it.previewBytes != null }
                                .map {
                                    app.hapi.companion.feature.chat.blocks.PreviewableImage(
                                        id = it.id,
                                        fileName = it.filename,
                                        bytes = it.previewBytes,
                                    )
                                }
                        }
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xl, top = MaterialTheme.spacing.md, bottom = MaterialTheme.spacing.xxs),
                            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                        ) {
                            items(attachments, key = { it.id }) { attachment ->
                                val canPreview = attachment.mimeType.startsWith("image/") && attachment.previewBytes != null
                                // 附件进出加位移动画（2026-11-11）：删一张时右边
                                // 的缩略图连续让位，不再一帧重排。
                                Box(
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = Motion.effects(Motion.Quick),
                                        placementSpec = Motion.Springs.smooth<IntOffset>(),
                                        fadeOutSpec = Motion.effects(Motion.Quick),
                                    ),
                                ) {
                                    ComposerAttachmentChip(
                                        attachment = attachment,
                                        onPreview = if (canPreview) {
                                            { previewAttachmentId = attachment.id }
                                        } else {
                                            null
                                        },
                                        onRetry = { onAttachmentRetry(attachment.id) },
                                        onRemove = { onAttachmentRemove(attachment.id) },
                                    )
                                }
                            }
                        }
                        previewAttachmentId?.let { activeId ->
                            val startIndex = previewableImages.indexOfFirst { it.id == activeId }
                            if (startIndex >= 0) {
                                app.hapi.companion.feature.chat.blocks.AttachmentImagePreviewDialog(
                                    items = previewableImages,
                                    startIndex = startIndex,
                                    onDismiss = { previewAttachmentId = null },
                                )
                            } else {
                                previewAttachmentId = null
                            }
                        }
                        Text(
                            text = stringResource(
                                R.string.components_attachments_hint,
                                "${AttachmentPolicy.MAX_UPLOAD_BYTES / (1024L * 1024L)} MB",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            modifier = Modifier.padding(
                                start = MaterialTheme.spacing.xl,
                                end = MaterialTheme.spacing.xl,
                                top = MaterialTheme.spacing.xxs,
                                bottom = MaterialTheme.spacing.xxs,
                            ),
                        )
                    }
                    if (recording != null) {
                        RecordingChip(
                            startedAtMs = recording.startedAtMs,
                            onCancel = onDictationCancel,
                            modifier = Modifier.padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xl, top = MaterialTheme.spacing.md, bottom = MaterialTheme.spacing.xxs),
                        )
                    }
                    // 占位文案只是 decorationBox 里的一个独立 Text，语义上跟
                    // 输入框不相干；聚焦时读屏读不到「这是干嘛的」。把占位
                    // 文案挂成输入框的 contentDescription 补上用途说明。
                    val composerHint = stringResource(R.string.chat_composer_placeholder)
                    // 光标位置必须显式管：听写、scratchlist 送稿、编辑队列消息都是
                    // **外部替换文本**，纯 String 值的 BasicTextField 只会按旧索引
                    // 保留光标——听写追加后光标会落在「最后一个字前面」之类的位置
                    // （用户实测：光标自己乱跳）。规则：
                    //   外部文本变了 → 光标放末尾；用户自己打字 → 光标原样保留。
                    val cursorDragGuard = rememberCursorDragGuard()
                    var fieldValue by remember {
                        mutableStateOf(TextFieldValue(state.text, TextRange(state.text.length)))
                    }
                    if (fieldValue.text != state.text) {
                        // 外部替换文本（听写/送稿/编辑队列消息）→ 光标落在状态给的位置
                        // （听写插完停在插入文字之后；其他程序化替换是末尾）。
                        fieldValue = TextFieldValue(
                            state.text,
                            TextRange(state.caret.coerceIn(0, state.text.length)),
                        )
                    }
                    var fieldLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    // F-10：接近 6 行上限时 16 → 15 → 14sp；带滞回，避免行数在阈值附近抖动。
                    var composerFontStep by remember { mutableIntStateOf(0) }
                    val composerLineCount = maxOf(
                        fieldLayout?.lineCount ?: 1,
                        state.text.count { it == '\n' } + 1,
                    )
                    LaunchedEffect(composerLineCount) {
                        composerFontStep = nextComposerFontStep(composerLineCount, composerFontStep)
                    }
                    val composerTextStyle = app.hapi.companion.ui.theme.HapiTypography.body.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = (app.hapi.companion.ui.theme.HapiTypography.body.fontSize.value - composerFontStep).sp,
                    )
                    Row(
                        // 触控下限 48dp：这里再显式兜一层，防止小字号/紧凑主题
                        // 把整行压到 48 以下（巡检 2026-11-23）。
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        // 常显与展开共用同一个输入框实例：焦点、光标和输入法不重建。
                        Box(modifier = Modifier.weight(1f)) {
                            BasicTextField(
                                value = fieldValue,
                                onTextLayout = { fieldLayout = it },
                                interactionSource = fieldInteraction,
                                onValueChange = { next ->
                                    val accepted = cursorDragGuard.filter(fieldValue, next)
                                    if (accepted != fieldValue) {
                                        fieldValue = accepted
                                        onTextChange(accepted.text, accepted.selection.end)
                                    }
                                },
                                textStyle = composerTextStyle,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                maxLines = 6,
                                modifier = Modifier
                                    .cursorDragGuard(cursorDragGuard)
                                    .focusRequester(focusRequester)
                                    .testTag("chat-composer-input")
                                    .fillMaxWidth()
                                    .onPreviewKeyEvent { event ->
                                        handleComposerKey(
                                            event = event,
                                            enterSends = hardwareEnterSends,
                                            canSend = state.text.isNotBlank(),
                                            onSend = onSend,
                                            onAbort = onAbort,
                                            lastEscapeAt = lastEscapeAt,
                                            setLastEscapeAt = { lastEscapeAt = it },
                                        )
                                    }
                                    // 输入框自身也要 ≥48dp：内边距 12+4 之外，
                                    // 小字号时不能再缩（巡检 2026-11-23）。
                                    .heightIn(min = 48.dp)
                                    .padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xl, top = MaterialTheme.spacing.xl, bottom = MaterialTheme.spacing.xs)
                                    .semantics { contentDescription = composerHint },
                                decorationBox = { inner ->
                                    Box {
                                        if (state.text.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.chat_composer_placeholder),
                                                style = composerTextStyle,
                                                color = MaterialTheme.hapi.hint,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                            ComposerScrollHint(
                                layout = fieldLayout,
                                caret = fieldValue.selection.start,
                                visibleLines = 6,
                            )
                        }
                    }
                    // 文字区和按钮排之间原本是贴着的（2026-11-05）。一条
                    // 0.5dp 的细线，左右缩进 12，颜色压到最淡，只负责分开。
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xl),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 软键盘弹出时底部行也要守住 48dp，不能被 IME 高度压扁（A-03）。
                            .heightIn(min = 48.dp)
                            // 48 dp touch slot with a centered 38 dp circle:
                            // 7 + 5 = the shared 12 dp visual inset.
                            .padding(start = 7.dp, end = 7.dp, bottom = MaterialTheme.spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 左半：模型与权限、放大编辑——都是「改这次怎么说」的动作，
                        // 不直接发出去，所以靠左、离开发送键一段距离。
                        if (modelLabel != null && onOpenModelConfig != null) {
                            ConfigTextButton(
                                label = modelLabel,
                                badge = quotaBadge,
                                badgeDescription = quotaDescription,
                                onClick = onOpenModelConfig,
                            )
                        }
                        if (!contextBadge.isNullOrBlank() && onOpenContextUsage != null) {
                            ContextBadgeButton(
                                label = contextBadge,
                                contentDescription = contextDescription ?: contextBadge,
                                lowWarning = contextLowWarning,
                                onClick = onOpenContextUsage,
                            )
                        }
                        // 放大编辑只在长文时出现（2026-11-06）。单行时它和发送键抢位置，
                        // 360dp 屏上四个动作排下来会把发送键挤到屏外。
                        androidx.compose.animation.AnimatedVisibility(
                            visible = onExpandEditor != null && (state.text.length > 80 || state.text.contains('\n')),
                            enter = fadeIn(tween(Motion.Quick)) +
                                androidx.compose.animation.expandHorizontally(Motion.Springs.snappy()),
                            exit = fadeOut(tween(Motion.Micro)) +
                                androidx.compose.animation.shrinkHorizontally(tween(Motion.Quick)),
                        ) {
                            ComposerActionButton(
                                contentDescription = stringResource(R.string.chat_expand_editor),
                                onClick = { onExpandEditor?.invoke() },
                            ) {
                                Icon(
                                    ExpandGlyph,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        // 右半：附件、听写、发送——都跟「把这条发出去」连在一起。
                        // 2026-11-03 曹大人调的：模型在最左、放大编辑紧随；附件贴着发送键。
                        if (onAddAttachment != null) {
                            ComposerActionButton(
                                contentDescription = stringResource(R.string.chat_composer_add_attachment),
                                onClick = onAddAttachment,
                            ) {
                                Icon(PlusGlyph, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                        }
                        if (dictation != null) {
                            MicButton(state = dictation, onToggle = onDictationToggle)
                        }
                        PrimaryActionButton(
                            state = state,
                            attachments = attachments,
                            onSend = onSend,
                            onSendSteer = onSendSteer,
                            onAbort = onAbort,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------- attachments --

/**
 * One tray chip: 36 dp thumb (image preview / MIME glyph, spinner while
 * uploading), filename + status line, ✕ to remove. A failed chip tints error
 * and taps to retry.
 */
@Composable
private fun ComposerAttachmentChip(
    attachment: ComposerAttachmentUi,
    onPreview: (() -> Unit)? = null,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val failed = attachment.status == ComposerAttachmentStatus.Failed
    val removeAttachmentLabel = stringResource(R.string.chat_attachment_remove)
    val chipClick: (() -> Unit)? = when {
        failed -> onRetry
        onPreview != null -> onPreview
        else -> null
    }
    app.hapi.companion.ui.components.PlainSurface(
        color = if (failed) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (failed) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        modifier = if (chipClick != null) Modifier.clickable(onClick = chipClick) else Modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = MaterialTheme.spacing.sm, top = MaterialTheme.spacing.sm, bottom = MaterialTheme.spacing.sm),
        ) {
            ChipThumb(attachment)
            Column(modifier = Modifier.padding(start = MaterialTheme.spacing.md).widthIn(max = 132.dp)) {
                Text(
                    text = attachment.filename,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val uploadPercent = attachment.progress
                    ?.let { (it * 100f).roundToInt().coerceIn(0, 100) }
                Text(
                    text = when (attachment.status) {
                        ComposerAttachmentStatus.Uploading -> if (uploadPercent != null) {
                            stringResource(R.string.chat_attachment_uploading_percent, uploadPercent)
                        } else {
                            stringResource(R.string.chat_attachment_uploading)
                        }
                        ComposerAttachmentStatus.Failed -> stringResource(R.string.chat_attachment_failed_retry)
                        ComposerAttachmentStatus.Ready -> formatChipSize(attachment.sizeBytes)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 大文件上传给一条真实进度：20 个点的条纹看不出还要等多久。
                if (attachment.status == ComposerAttachmentStatus.Uploading && attachment.progress != null) {
                    LinearProgressIndicator(
                        progress = { attachment.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .height(2.dp),
                        strokeCap = StrokeCap.Round,
                    )
                }
            }
            // 44dp 触摸目标（原来只有 ~34dp，读屏容易漏触）；显式按钮角色 +
            // 「移除附件」描述，不然读屏只会念一个「✕」。
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = removeAttachmentLabel
                        onClick {
                            onRemove()
                            true
                        }
                    },
            ) {
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.hapi.hint,
                )
            }
        }
    }
}

@Composable
private fun ChipThumb(attachment: ComposerAttachmentUi) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(MaterialTheme.radii.small)),
    ) {
        val thumbnail = rememberChipThumbnail(attachment.previewBytes)
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = attachment.filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        alpha = if (attachment.status == ComposerAttachmentStatus.Uploading) 0.4f else 1f
                    },
            )
        } else {
            PlainSurface(color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(36.dp)) {}
            Icon(
                imageVector = if (attachment.mimeType.startsWith("image/")) ImageGlyph else AttachGlyph,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        if (attachment.status == ComposerAttachmentStatus.Uploading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        }
    }
}

/** `12.3 MB` / `456 KB` / `789 B` chip size label. */
internal fun formatChipSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/**
 * 输入栏左下角的「模型 · 强度」文字入口（与「添加文件」并排）。
 *
 * 用 `clickable` 包一个纯 [Text]：整块是一个按钮焦点，读屏读到的是文案本身，
 * 不需要额外的 contentDescription，也不需要长按或滑动手势。
 */
@Composable
private fun ConfigTextButton(
    label: String,
    onClick: () -> Unit,
    badge: String? = null,
    badgeDescription: String? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            // 与并排的 ComposerActionButton(48dp) 对齐，读屏/手指都好够。
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.spacing.lg),
    ) {
        // 徽标是同一动作的一部分，读屏一次念完「模型与权限，5 小时剩余 88%」。
        val spokenBadge = badgeDescription ?: badge
        val semanticsModifier = if (spokenBadge.isNullOrBlank()) {
            Modifier
        } else {
            Modifier.clearAndSetSemantics {
                contentDescription = "$label，$spokenBadge"
                onClick {
                    onClick()
                    true
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = semanticsModifier,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (badge == null) 112.dp else 96.dp),
            )
            if (!badge.isNullOrBlank()) {
                Spacer(Modifier.width(MaterialTheme.spacing.xs))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** V4：输入栏底行紧贴模型入口的紧凑上下文条（48dp 触控高度，明确标注上下文以区分额度）。 */
@Composable
private fun ContextBadgeButton(
    label: String,
    contentDescription: String,
    lowWarning: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val accent = if (lowWarning) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .hapiPressScale(interaction, glowShape = shape)
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .testTag("chat-composer-context"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(shape)
                .background(
                    if (lowWarning) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
                    },
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (lowWarning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Shared 48 dp touch target with a centered 38 dp visual circle. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComposerActionButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    /**
     * 长按动作的读屏替身：TalkBack 下长按手势被系统占用，这里把动作挂到
     * 读屏菜单（customActions）里，双击进入菜单后可触发。
     */
    customAction: Pair<String, () -> Unit>? = null,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
    /** 主操作（发送/停止）才开按压光斑；附件/麦克风等普通按钮保持安静。 */
    spotlight: Boolean = false,
    /** 主操作外圈光晕（琉璃家族）。 */
    glow: Boolean = false,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                // V2 §P0.3：玻璃控件不挂 M3 水波，按压反馈由 8% 覆膜 + 缩放负责。
                indication = null,
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .hapiPressScale(interaction, enabled, glowShape = CircleShape)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                role = Role.Button
                if (!enabled) disabled()
                if (customAction != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(customAction.first) { customAction.second(); true },
                    )
                }
            },
    ) {
        PlainSurface(
            color = color,
            contentColor = contentColor,
            shape = CircleShape,
            modifier = Modifier
                .size(38.dp)
                .then(if (glow && enabled) Modifier.hapiActionGlow(color) else Modifier),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (spotlight) {
                            Modifier
                                .clip(CircleShape)
                                .then(spotlightModifier(interaction, MaterialTheme.colorScheme.onSurface))
                        } else {
                            Modifier
                        },
                    ),
            ) {
                content()
            }
        }
    }
}

/**
 * 按压光斑（Spotlight 触控版，2026-11-23）。
 *
 * - [interactionSource] 的 pressed 只负责 90ms 淡入淡出（不常亮）；
 * - 触点在 `PointerEventPass.Initial` 旁听，**不消费**，点击/长按照旧；
 * - 150dp 径向渐变裁在 38dp 按钮圆内，只画中性 onSurface（峰值 10%），不做 Blur；
 * - 48dp 触控区和按钮语义都不动，读屏用户走原来的点击反馈。
 */
@Composable
private fun spotlightModifier(interactionSource: InteractionSource, color: Color): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val glow = remember { Animatable(0f) }
    LaunchedEffect(pressed) {
        glow.animateTo(
            targetValue = if (pressed) 1f else 0f,
            animationSpec = tween(durationMillis = Motion.Micro, easing = Motion.Effects),
        )
    }
    var touch by remember { mutableStateOf(Offset.Unspecified) }
    return Modifier
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    touch = change.position
                }
            }
        }
        .drawBehind {
            val intensity = glow.value
            if (intensity <= 0.01f) return@drawBehind
            val origin = if (touch == Offset.Unspecified) center else touch
            val glowRadius = 150.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.10f * intensity),
                        color.copy(alpha = 0.05f * intensity),
                        Color.Transparent,
                    ),
                    center = origin,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = origin,
            )
        }
}

// -------------------------------------------------------- slash dropdown --

/**
 * `@` 会话候选：标题 + 项目/运行状态，点选插入 `[标题](/sessions/<id>)`。
 */
@Composable
private fun SessionMentionDropdown(
    suggestions: List<SessionMentionUi>,
    onSelect: (SessionMentionUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val popupFill = MaterialTheme.colorScheme.surfaceContainerHigh
    val popupRadius = MaterialTheme.radii.block
    val popupShadow = MaterialTheme.colorScheme.scrim.copy(alpha = 0.06f)
    PlainSurface(
        color = popupFill,
        shape = RoundedCornerShape(popupRadius),
        // A12：候选弹层用更轻的 iOS 式投影（6% / 6dp），深色不投影。
        modifier = modifier.fillMaxWidth().then(
            if (MaterialTheme.hapi.isDark) {
                Modifier
            } else {
                Modifier.drawWithCache {
                    softShadow(popupFill, popupRadius, popupShadow, blur = 6.dp)
                }
            },
        ),
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
            items(suggestions, key = { it.id }) { mention ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 48dp 最小触点：先约束行高再挂点击，整行（含内边距）都可点。
                        .heightIn(min = 48.dp)
                        .clickable { onSelect(mention) }
                        .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
                ) {
                    Text(
                        text = "@${mention.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        mention.subtitle,
                        if (mention.active) stringResource(R.string.session_row_running) else null,
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
            }
        }
    }
}

/**
 * Filtered command list above the input (web `Autocomplete.tsx` twin):
 * name + description rows, tap inserts `/name `.
 */
@Composable
private fun SlashCommandDropdown(
    suggestions: List<SlashCommand>,
    onSelect: (SlashCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val popupFill = MaterialTheme.colorScheme.surfaceContainerHigh
    val chineseUi = androidx.compose.ui.platform.LocalConfiguration.current
        .locales[0].language == "zh"
    val popupRadius = MaterialTheme.radii.block
    val popupShadow = MaterialTheme.colorScheme.scrim.copy(alpha = 0.06f)
    PlainSurface(
        color = popupFill,
        shape = RoundedCornerShape(popupRadius),
        // A12：候选弹层用更轻的 iOS 式投影（6% / 6dp），深色不投影。
        modifier = modifier.fillMaxWidth().then(
            if (MaterialTheme.hapi.isDark) {
                Modifier
            } else {
                Modifier.drawWithCache {
                    softShadow(popupFill, popupRadius, popupShadow, blur = 6.dp)
                }
            },
        ),
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
            items(suggestions, key = { "${it.source}:${it.name}" }) { command ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 48dp 最小触点：先约束行高再挂点击，整行（含内边距）都可点。
                        .heightIn(min = 48.dp)
                        .combinedClickable(onClick = { onSelect(command) })
                        .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
                ) {
                    Text(
                        text = "/${command.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SlashCommands.localizedDescription(command, chineseUi)
                        ?.takeIf { it.isNotBlank() }
                        ?.let { description ->
                        Text(
                            text = description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
            }
        }
    }
}

/**
 * `$` 技能候选：名字 + 描述，行高 48dp；选中插入 `$名字 `。
 * 与斜杠候选共用同一套弹层观感，不合并组件以免动到现有 `/` 路径。
 */
@Composable
private fun SkillDropdown(
    suggestions: List<SkillSuggestion>,
    onSelect: (SkillSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val popupFill = MaterialTheme.colorScheme.surfaceContainerHigh
    val popupRadius = MaterialTheme.radii.block
    val popupShadow = MaterialTheme.colorScheme.scrim.copy(alpha = 0.06f)
    val label = stringResource(R.string.chat_skill_suggestions)
    PlainSurface(
        color = popupFill,
        shape = RoundedCornerShape(popupRadius),
        modifier = modifier.fillMaxWidth()
            .semantics { contentDescription = label }
            .then(
                if (MaterialTheme.hapi.isDark) {
                    Modifier
                } else {
                    Modifier.drawWithCache {
                        softShadow(popupFill, popupRadius, popupShadow, blur = 6.dp)
                    }
                },
            ),
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
            items(suggestions, key = { it.skill.name }) { suggestion ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .combinedClickable(onClick = { onSelect(suggestion) })
                        .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
                ) {
                    Text(
                        text = "\$" + suggestion.skill.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    suggestion.skill.description?.takeIf { it.isNotBlank() }?.let { description ->
                        Text(
                            text = description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.hapi.hint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
            }
        }
    }
}

// ------------------------------------------------------------- dictation --

/** Elapsed-time recording chip with a cancel affordance (discards the take). */
@Composable
private fun RecordingChip(
    startedAtMs: Long,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** Injectable clock for previews. */
    now: () -> Long = System::currentTimeMillis,
) {
    var elapsedSec by remember(startedAtMs) {
        mutableLongStateOf(((now() - startedAtMs) / 1000).coerceAtLeast(0))
    }
    LaunchedEffect(startedAtMs) {
        while (true) {
            elapsedSec = ((now() - startedAtMs) / 1000).coerceAtLeast(0)
            delay(250)
        }
    }
    PlainSurface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(MaterialTheme.radii.block),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.chat_recording, formatElapsed(elapsedSec)),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = MaterialTheme.spacing.xl, top = MaterialTheme.spacing.xs, bottom = MaterialTheme.spacing.xs),
            )
            HapiTextButton(onClick = onCancel) { Text(stringResource(R.string.chat_cancel)) }
        }
    }
}

/** `m:ss` elapsed-time label for the recording chip. */
internal fun formatElapsed(totalSeconds: Long): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

/**
 * Press-to-toggle mic: idle glyph → recording stop-square (error colors) →
 * spinner while starting/transcribing.
 */
@Composable
private fun MicButton(state: DictationState, onToggle: () -> Unit) {
    val recording = state is DictationState.Recording
    val busy = state is DictationState.Starting || state is DictationState.Transcribing
    ComposerActionButton(
        contentDescription = stringResource(
            if (recording) R.string.chat_composer_stop_recording else R.string.chat_composer_mic,
        ),
        onClick = onToggle,
        enabled = !busy,
        color = if (recording) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (recording) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        when {
            busy -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.hapi.hint,
            )
            recording -> Icon(StopGlyph, contentDescription = null, modifier = Modifier.size(18.dp))
            else -> Icon(MicGlyph, contentDescription = null, modifier = Modifier.size(19.dp))
        }
    }
}

// ---------------------------------------------------------------- actions --

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PrimaryActionButton(
    state: ComposerUiState,
    attachments: List<ComposerAttachmentUi>,
    onSend: () -> Unit,
    onSendSteer: () -> Unit,
    onAbort: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var steerMenuOpen by remember { mutableStateOf(false) }
    val hasText = state.text.isNotBlank()
    val hasDraft = hasText || attachments.isNotEmpty()
    // Attachments gate the send like the web: every chip must settle Ready
    // (uploading waits, failed must be retried or removed); a ready tray
    // allows an attachments-only send (wire: text or attachments required).
    val attachmentsBusy = attachments.any { it.status != ComposerAttachmentStatus.Ready }
    val attachmentsReady = attachments.isNotEmpty() && !attachmentsBusy
    val canSubmit = (hasText || attachmentsReady) && !attachmentsBusy && !state.isSending
    val action = when {
        state.isSending -> ComposerPrimaryAction.Sending
        state.canSteer && !hasDraft -> ComposerPrimaryAction.Stop
        else -> ComposerPrimaryAction.Send
    }

    val menuAnchor = rememberHapiMenuAnchor()
    Box(modifier = modifier.probeBounds("send").then(menuAnchor.modifier)) {
        AnimatedContent(
            targetState = action,
            transitionSpec = {
                (fadeIn(tween(Motion.Quick)) + scaleIn(
                    initialScale = 0.9f,
                    animationSpec = Motion.Springs.snappy<Float>(),
                )).togetherWith(
                    fadeOut(tween(Motion.Micro)) + scaleOut(
                        targetScale = 0.9f,
                        animationSpec = Motion.Springs.snappy<Float>(),
                    ),
                )
            },
            label = "composer-primary-action",
        ) { current ->
        when (current) {
            ComposerPrimaryAction.Sending -> ComposerActionButton(
                contentDescription = stringResource(R.string.chat_composer_send),
                onClick = {},
                enabled = false,
                contentColor = MaterialTheme.hapi.hint,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.hapi.hint,
                )
            }
            ComposerPrimaryAction.Stop -> ComposerActionButton(
                contentDescription = stringResource(R.string.chat_composer_abort),
                onClick = onAbort,
                // 生成中的停止是「正在发生」的断流开关，实心语义红比浅底更抓得住手，
                // 和发送的实心主色同一档（2026-12-13）。
                color = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
                spotlight = true,
                glow = true,
            ) {
                Icon(StopGlyph, contentDescription = null, modifier = Modifier.size(19.dp))
            }
            ComposerPrimaryAction.Send -> ComposerActionButton(
                contentDescription = stringResource(R.string.chat_composer_send),
                onClick = {
                    if (TapProbe.enabled) TapProbe.record("FIRE send")
                    onSend()
                },
                onLongClick = if (state.canSteer && canSubmit) {
                    { steerMenuOpen = true }
                } else {
                    null
                },
                // 「发送并引导」原本只有长按入口，TalkBack 够不着；挂到读屏菜单。
                customAction = if (state.canSteer && canSubmit) {
                    stringResource(R.string.chat_send_steer) to { steerMenuOpen = true }
                } else {
                    null
                },
                enabled = canSubmit,
                color = if (canSubmit) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (canSubmit) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.hapi.hint
                },
                spotlight = true,
                glow = canSubmit,
            ) {
                Icon(ArrowUpGlyph, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        }
        if (action == ComposerPrimaryAction.Send) {
            HapiDropdownMenu(
                expanded = steerMenuOpen,
                onDismissRequest = { steerMenuOpen = false },
                anchor = menuAnchor.bounds,
            ) {
                HapiMenuItem(
                    text = { Text(stringResource(R.string.chat_send_steer)) },
                    onClick = {
                        steerMenuOpen = false
                        onSendSteer()
                    },
                )
            }
        }
    }
}

private enum class ComposerPrimaryAction {
    Sending,
    Stop,
    Send,
}

/**
 * 硬件键盘规则（2026-11-03）：
 *
 * - Ctrl / ⌘ + Enter：任何时候都发送；草稿为空时不发，但也不往下传
 *   （否则会插进一个换行）。
 * - 开了「外接键盘 Enter 发送」时，单按 Enter 发送；Shift+Enter 仍然换行，
 *   Alt+Enter 也留给输入框。
 * - 连按两次 Esc（500ms 内）停止本轮。单按 Esc 什么都不做——它可能是在
 *   关输入法候选框。
 *
 * 只在 KeyDown 上处理：KeyUp 也吃掉会让输入框漏掉成对事件。
 */
private fun handleComposerKey(
    event: KeyEvent,
    enterSends: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onAbort: () -> Unit,
    lastEscapeAt: Long,
    setLastEscapeAt: (Long) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val native = event.nativeKeyEvent
    val enter = native.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
        native.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
    if (enter) {
        val send = native.isCtrlPressed || native.isMetaPressed ||
            (enterSends && !native.isShiftPressed && !native.isAltPressed)
        if (!send) return false
        if (canSend) onSend()
        return true
    }
    if (native.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
        val previous = lastEscapeAt
        if (previous != 0L && native.eventTime - previous in 0..ESCAPE_PAIR_WINDOW_MS) {
            setLastEscapeAt(0L)
            onAbort()
        } else {
            setLastEscapeAt(native.eventTime)
        }
        return true
    }
    return false
}

/** 连按两次 Esc 的窗口。和桌面端「快速双击停」同一手感。 */
private const val ESCAPE_PAIR_WINDOW_MS = 500L

// -------------------------------------------------------------- previews --

@Preview(showBackground = true)
@Composable
private fun ChatComposerPreview() {
    HapiTheme {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                ChatComposer(
                    state = ComposerUiState(text = "", isSending = false, canSteer = false),
                    onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                    dictation = DictationState.Idle,
                )
                ChatComposer(
                    state = ComposerUiState(text = "", isSending = false, canSteer = true),
                    onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                    onAddAttachment = {},
                    dictation = DictationState.Idle,
                )
                ChatComposer(
                    state = ComposerUiState(
                        text = "Run the tests and summarize failures\nThen propose the smallest safe fix.",
                        isSending = false,
                        canSteer = true,
                    ),
                    onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                    dictation = DictationState.Idle,
                )
                ChatComposer(
                    state = ComposerUiState(text = "Sending…", isSending = true, canSteer = false),
                    onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                    onAddAttachment = {},
                    attachments = listOf(
                        ComposerAttachmentUi(
                            id = "a1",
                            filename = "screenshot.png",
                            mimeType = "image/png",
                            sizeBytes = 1_843_200,
                            previewBytes = null,
                            status = ComposerAttachmentStatus.Ready,
                        ),
                    ),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AttachmentChipsComposerPreview() {
    HapiTheme {
        Surface {
            ChatComposer(
                state = ComposerUiState(text = "", isSending = false, canSteer = true),
                onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                onAddAttachment = {},
                attachments = listOf(
                    ComposerAttachmentUi(
                        id = "up",
                        filename = "IMG_20260818_133702.jpg",
                        mimeType = "image/jpeg",
                        sizeBytes = 2_411_000,
                        previewBytes = null,
                        status = ComposerAttachmentStatus.Uploading,
                    ),
                    ComposerAttachmentUi(
                        id = "ok",
                        filename = "build-log.txt",
                        mimeType = "text/plain",
                        sizeBytes = 48_500,
                        previewBytes = null,
                        status = ComposerAttachmentStatus.Ready,
                    ),
                    ComposerAttachmentUi(
                        id = "bad",
                        filename = "trace.bin",
                        mimeType = "application/octet-stream",
                        sizeBytes = 9_000_000,
                        previewBytes = null,
                        status = ComposerAttachmentStatus.Failed,
                    ),
                ),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun RecordingComposerPreview() {
    HapiTheme {
        Surface {
            ChatComposer(
                state = ComposerUiState(text = "", isSending = false, canSteer = false),
                onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                dictation = DictationState.Recording(startedAtMs = System.currentTimeMillis() - 42_000),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SlashDropdownComposerPreview() {
    HapiTheme {
        Surface {
            ChatComposer(
                state = ComposerUiState(text = "/co", isSending = false, canSteer = false),
                onTextChange = { _, _ -> }, onSend = {}, onSendSteer = {}, onAbort = {},
                dictation = DictationState.Idle,
                slashSuggestions = listOf(
                    SlashCommand(
                        name = "compact",
                        description = "Clear conversation history but keep a summary in context",
                        source = "builtin",
                    ),
                    SlashCommand(
                        name = "context",
                        description = "Visualize current context usage as a colored grid",
                        source = "builtin",
                    ),
                    SlashCommand(name = "code-review", description = null, source = "project"),
                ),
            )
        }
    }
}

/**
 * 输入框右侧的滚动提示（2026-11-05）。
 *
 * `BasicTextField` 不暴露内部滚动位置，所以这里用「光标在第几行」做近似：
 * 总行数来自 onTextLayout，可见行数等于 maxLines。文字不超过可见行时整条
 * 不出现，只在真的装不下时才给一个 2dp 的细条。
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ComposerScrollHint(
    layout: TextLayoutResult?,
    caret: Int,
    visibleLines: Int,
) {
    val current = layout ?: return
    val totalLines = current.lineCount
    if (totalLines <= visibleLines) return
    val textLength = current.layoutInput.text.length
    val caretLine = runCatching {
        current.getLineForOffset(caret.coerceIn(0, textLength))
    }.getOrDefault(0)
    val scrollable = (totalLines - visibleLines).coerceAtLeast(1)
    val progress = ((caretLine - visibleLines + 1).coerceIn(0, scrollable)).toFloat() / scrollable
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    // matchParentSize：不参与父容器的尺寸测量（2026-11-05）。
    // 用 fillMaxSize 时，提示条一出现就把整个输入框撑到父约束的最大高度，
    // 输入区会突然变成一整屏——正是「打到第六行按回车就变形」的原因。
    Canvas(Modifier.matchParentSize()) {
        val topPad = 12.dp.toPx()
        val bottomPad = 6.dp.toPx()
        val track = size.height - topPad - bottomPad
        if (track <= 0f) return@Canvas
        val thumb = (track * visibleLines.toFloat() / totalLines)
            .coerceAtLeast(28.dp.toPx())
            .coerceAtMost(track)
        val y = topPad + (track - thumb) * progress
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width - 6.dp.toPx(), y),
            size = Size(2.dp.toPx(), thumb),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
    }
}

/**
 * V4.5 上滑阅读历史时的折叠输入行：
 * 居中短玻璃胶囊（「输入消息…」）与圆形回底按钮（`↓`）并排在同一水平行，
 * 不再把回底胶囊悬浮在输入条上方遮挡聊天正文。点胶囊展开完整输入框，滚回底部自动还原。
 */
@Composable
fun CollapsedComposerRow(
    hazeState: dev.chrisbanes.haze.HazeState?,
    jumpingLatest: Boolean,
    onExpand: () -> Unit,
    onJumpToLatest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = MaterialTheme.hapi.glassSurface != null
    val cardFill = app.hapi.companion.ui.theme.hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow)
    val pillShape = RoundedCornerShape(percent = 50)
    val pillInteraction = remember { MutableInteractionSource() }
    val jumpInteraction = remember { MutableInteractionSource() }
    val jumpLabel = stringResource(R.string.chat_back_to_latest)
    val placeholder = stringResource(R.string.chat_composer_placeholder)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlainSurface(
            color = if (glass) Color.Transparent else cardFill,
            shape = pillShape,
            border = if (glass) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(min = 188.dp, max = 248.dp)
                .heightIn(min = 48.dp)
                .clip(pillShape)
                .clickable(
                    interactionSource = pillInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onExpand,
                )
                .hapiPressScale(pillInteraction, glowShape = pillShape)
                .testTag("chat-composer-collapsed"),
            backdrop = if (glass) {
                {
                    HapiGlassBackdrop(
                        shape = pillShape,
                        lensRadius = 24.dp,
                        lensEdge = 6.dp,
                        hazeState = hazeState,
                        blurRadius = 12.dp,
                        probeName = "折叠输入胶囊",
                        refract = true,
                    )
                }
            } else {
                null
            },
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        PlainSurface(
            color = if (glass) Color.Transparent else cardFill,
            shape = CircleShape,
            border = if (glass) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = !jumpingLatest,
                    interactionSource = jumpInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onJumpToLatest,
                )
                .hapiPressScale(jumpInteraction, glowShape = CircleShape)
                .semantics(mergeDescendants = true) {
                    contentDescription = jumpLabel
                }
                .testTag("chat-latest"),
            backdrop = if (glass) {
                {
                    HapiGlassBackdrop(
                        shape = CircleShape,
                        lensRadius = 24.dp,
                        lensEdge = 6.dp,
                        hazeState = hazeState,
                        blurRadius = 12.dp,
                        probeName = "回到底部圆钮",
                        refract = true,
                    )
                }
            } else {
                null
            },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (jumpingLatest) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_chevron_down_stroke),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
