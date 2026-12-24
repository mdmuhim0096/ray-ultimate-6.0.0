package com.example.feature.timeline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.core.designsystem.CoralStudio
import com.example.core.designsystem.CyanElectric
import com.example.core.designsystem.MonoTimeStyle
import com.example.core.designsystem.VioletFx
import com.example.core.util.TimeFormatter
import com.example.domain.model.AudioClipItem
import com.example.domain.model.TimelineRangeGuards
import com.example.domain.model.TransitionPreset
import com.example.domain.model.VideoClipItem
import com.example.domain.model.VideoEffectPreset
import com.example.domain.model.VideoFilterPreset
import com.example.domain.model.VideoMaskPreset
import com.example.feature.editor.ActiveLayerTarget
import com.example.feature.editor.EditorToolTab
import com.example.feature.editor.EditorUiState
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

private val EffectAmber = Color(0xFFF59E0B)
private val FilterMagenta = Color(0xFFEC4899)
private val MaskLime = Color(0xFF84CC16)
private val StickerBlue = Color(0xFF0EA5E9)
private val OverlayGreen = Color(0xFF10B981)
private val SfxOrange = Color(0xFFF97316)
private val VoiceTeal = Color(0xFF14B8A6)

@Composable
fun MultiTrackTimeline(
    uiState: EditorUiState,
    onSeek: (Long) -> Unit,
    onSelectVideoClip: (String) -> Unit,
    onDeleteVideoClip: (String) -> Unit,
    onSelectAudioClip: (String) -> Unit,
    onSelectTextLayer: (String) -> Unit,
    onSelectStickerLayer: (String) -> Unit,
    onSelectImageOverlay: (String) -> Unit,
    onSelectEffectForClip: (String, String?) -> Unit,
    onSelectFilterForClip: (String, String?) -> Unit,
    onDeleteFilterForClip: (String, String?) -> Unit,
    onSelectMaskForClip: (String, String?) -> Unit,
    onDeleteMaskForClip: (String, String?) -> Unit,
    onTrimVideoClip: (Long, Long) -> Unit,
    onDragStartUndoSnapshot: () -> Unit,
    onMoveAudioClipBy: (String, Long) -> Unit,
    onResizeAudioDurationBy: (String, Long) -> Unit,
    onDeleteAudioClip: (String) -> Unit,
    onMoveTextLayerBy: (String, Long) -> Unit,
    onResizeTextDurationBy: (String, Long) -> Unit,
    onDeleteTextLayer: (String) -> Unit,
    onMoveStickerLayerBy: (String, Long) -> Unit,
    onResizeStickerDurationBy: (String, Long) -> Unit,
    onDeleteStickerLayer: (String) -> Unit,
    onMoveImageOverlayBy: (String, Long) -> Unit,
    onResizeImageOverlayDurationBy: (String, Long) -> Unit,
    onDeleteImageOverlay: (String) -> Unit,
    onMoveEffectOffsetBy: (String, Long, String?) -> Unit,
    onResizeEffectDurationBy: (String, Long, String?) -> Unit,
    onDeleteEffectForClip: (String, String?) -> Unit,
    onMoveFilterOffsetBy: (String, Long, String?) -> Unit = { _, _, _ -> },
    onResizeFilterDurationBy: (String, Long, String?) -> Unit = { _, _, _ -> },
    onMoveMaskOffsetBy: (String, Long, String?) -> Unit = { _, _, _ -> },
    onResizeMaskDurationBy: (String, Long, String?) -> Unit = { _, _, _ -> },
    onOpenTransitionsForClip: (String) -> Unit,
    onClearTransitionForClip: (String) -> Unit = {},
    onAddVideoMedia: () -> Unit,
    onAddImageOverlay: () -> Unit = {},
    onAddAudioMedia: () -> Unit = {},
    onAddTextLayer: () -> Unit = {},
    onReorderVideoClip: (String, Int) -> Unit = { _, _ -> },
    onReorderAudioClipInLane: (List<String>, String, Int) -> Unit = { _, _, _ -> },
    onZoomChange: (Float) -> Unit,
    onToggleSnapping: () -> Unit,
    modifier: Modifier = Modifier
) {
    val layoutMetrics = TimelineRangeGuards.resolveTimelineLayout(
        totalDurationMs = uiState.totalDurationMillis,
        zoom = uiState.timelineZoom
    )
    val pxPerMs = layoutMetrics.pxPerMs
    val totalMs = layoutMetrics.totalMs
    val timelineWidthDp: Dp = layoutMetrics.widthDp.dp
    val timelineContentWidthDp: Dp = timelineWidthDp + 68.dp
    val hScrollState = rememberScrollState()
    val vScrollState = rememberScrollState()
    val density = LocalDensity.current
    val pxPerMsPx = with(density) { (pxPerMs).dp.toPx() }.coerceAtLeast(0.005f)
    var showAddMenu by remember { mutableStateOf(false) }
    var draggingVideoClipId by remember { mutableStateOf<String?>(null) }
    var videoDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var videoDropTargetIdx by remember { mutableStateOf<Int?>(null) }
    var draggingAudioClipId by remember { mutableStateOf<String?>(null) }
    var draggingAudioLaneIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var audioDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var audioDropTargetIdx by remember { mutableStateOf<Int?>(null) }

    // Strictly match the most recently selected/edited item via uiState.activeTarget
    val activeTargetChip: Triple<String, Color, () -> Unit>? = when (uiState.activeTarget) {
        ActiveLayerTarget.EFFECT -> {
            val clip = uiState.selectedVideoClip
            val fx = uiState.selectedEffectLayer
            if (clip != null && fx != null) {
                Triple("FX: ${fx.preset.label}", EffectAmber) { onDeleteEffectForClip(clip.id, fx.id) }
            } else null
        }
        ActiveLayerTarget.FILTER -> {
            val clip = uiState.selectedVideoClip
            val flt = uiState.selectedFilterLayer
            if (clip != null && flt != null) {
                Triple("FLT: ${flt.preset.label}", FilterMagenta) { onDeleteFilterForClip(clip.id, flt.id) }
            } else null
        }
        ActiveLayerTarget.MASK -> {
            val clip = uiState.selectedVideoClip
            val m = uiState.selectedMaskLayer
            if (clip != null && m != null) {
                Triple("MSK: ${m.preset.label}", MaskLime) { onDeleteMaskForClip(clip.id, m.id) }
            } else null
        }
        ActiveLayerTarget.TEXT_LAYER -> {
            uiState.selectedTextLayer?.let { t ->
                Triple("TXT: ${t.text}", VioletFx) { onDeleteTextLayer(t.id) }
            }
        }
        ActiveLayerTarget.STICKER_LAYER -> {
            uiState.selectedStickerLayer?.let { s ->
                Triple("${s.emojiOrCode} ${s.label}", StickerBlue) { onDeleteStickerLayer(s.id) }
            }
        }
        ActiveLayerTarget.IMAGE_OVERLAY -> {
            uiState.selectedImageOverlay?.let { o ->
                Triple("OVL: ${o.displayName}", OverlayGreen) { onDeleteImageOverlay(o.id) }
            }
        }
        ActiveLayerTarget.AUDIO_CLIP -> {
            uiState.selectedAudioClip?.let { a ->
                val color = audioAccentColor(a)
                val tag = when {
                    a.isSoundEffect -> "SFX"
                    a.isVoiceover -> "MIC"
                    else -> "AUD"
                }
                Triple("$tag: ${a.displayName}", color) { onDeleteAudioClip(a.id) }
            }
        }
        ActiveLayerTarget.TRANSITION -> {
            val clip = uiState.selectedVideoClip?.takeIf { it.transitionOut.preset != TransitionPreset.NONE }
            clip?.let { Triple("TR: ${it.transitionOut.preset.label}", VioletFx) { onClearTransitionForClip(it.id) } }
        }
        ActiveLayerTarget.VIDEO_CLIP -> {
            uiState.selectedVideoClip?.let { clip ->
                Triple("VID: ${clip.displayName}", CyanElectric) { onDeleteVideoClip(clip.id) }
            }
        }
        ActiveLayerTarget.NONE -> null
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Zoom, Snapping & Exact Active Target Quick-Delete Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "${uiState.timeline.videoClips.size}V • ${uiState.timeline.textLayers.size}T • ${uiState.timeline.audioClips.size}A",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = if (uiState.snappingEnabled) CyanElectric.copy(alpha = 0.2f) else Color.Transparent,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (uiState.snappingEnabled) CyanElectric else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onToggleSnapping)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GridOn,
                                contentDescription = "Toggle snapping",
                                tint = if (uiState.snappingEnabled) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (uiState.snappingEnabled) "Snap" else "Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.snappingEnabled) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (activeTargetChip != null) {
                        val (label, accent, onDelete) = activeTargetChip
                        Surface(
                            color = accent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, accent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onDelete)
                                .testTag("timeline_quick_delete_layer_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 92.dp)
                                )
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Delete selected item",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "-",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onZoomChange(uiState.timelineZoom - 0.25f) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "${(uiState.timelineZoom * 100).toInt()}%",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "+",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onZoomChange(uiState.timelineZoom + 0.25f) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val viewportWidthDp = with(density) { constraints.maxWidth.toFloat().toDp().value }.coerceAtLeast(320f)
                val scrollOffsetDp = with(density) { hScrollState.value.toFloat().toDp().value }
                val viewportStartDp = (scrollOffsetDp - 16f).coerceAtLeast(0f)
                val viewportEndDp = viewportStartDp + viewportWidthDp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(vScrollState)
                        .horizontalScroll(hScrollState)
                        .padding(horizontal = 16.dp)
                ) {
                    val widthPx = with(density) { timelineWidthDp.toPx() }
                    val offsets = uiState.timeline.clipStartOffsets()
                val textLanes = packNonOverlappingLanes(uiState.timeline.textLayers) {
                    it.startTimeMs to (it.startTimeMs + it.durationMs)
                }
                val stickerLanes = packNonOverlappingLanes(uiState.timeline.stickerLayers) {
                    it.startTimeMs to (it.startTimeMs + it.durationMs)
                }
                val overlayLanes = packNonOverlappingLanes(uiState.timeline.imageOverlays) {
                    it.startTimeMs to (it.startTimeMs + it.durationMs)
                }
                val audioLanes = packNonOverlappingLanes(uiState.timeline.audioClips) {
                    it.startTimeMs to (it.startTimeMs + it.effectiveDurationMs)
                }
                val allEffectEntries = offsets.flatMap { (clip, clipStart) ->
                    clip.effectiveEffects.map { fx -> Triple(clip, clipStart, fx) }
                }
                val effectLanes = packNonOverlappingLanes(allEffectEntries) { (clip, clipStart, fx) ->
                    val b = TimelineRangeGuards.resolveEffectBounds(clip.effectiveDurationMs, fx.startOffsetMs, fx.durationMs)
                    (clipStart + b.startMs) to (clipStart + b.endMs)
                }
                val allFilterEntries = offsets.flatMap { (clip, clipStart) ->
                    clip.effectiveFilters.map { flt -> Triple(clip, clipStart, flt) }
                }
                val filterLanes = packNonOverlappingLanes(allFilterEntries) { (clip, clipStart, flt) ->
                    val (fStart, fDur) = TimelineRangeGuards.resolveLayerSpan(clip.effectiveDurationMs, flt.startOffsetMs, flt.durationMs)
                    (clipStart + fStart) to (clipStart + fStart + fDur)
                }
                val allMaskEntries = offsets.flatMap { (clip, clipStart) ->
                    clip.effectiveMasks.map { mask -> Triple(clip, clipStart, mask) }
                }
                val maskLanes = packNonOverlappingLanes(allMaskEntries) { (clip, clipStart, mask) ->
                    val (mStart, mDur) = TimelineRangeGuards.resolveLayerSpan(clip.effectiveDurationMs, mask.startOffsetMs, mask.durationMs)
                    (clipStart + mStart) to (clipStart + mStart + mDur)
                }

                val laneSpacingCount = textLanes.size +
                    stickerLanes.size +
                    overlayLanes.size +
                    effectLanes.size +
                    filterLanes.size +
                    maskLanes.size +
                    1 +
                    audioLanes.size.coerceAtLeast(1)
                val tracksHeightDp = 12.dp +
                    20.dp +
                    (27.dp * (textLanes.size + stickerLanes.size + overlayLanes.size)) +
                    (26.dp * effectLanes.size) +
                    (25.dp * filterLanes.size) +
                    (26.dp * maskLanes.size) +
                    48.dp +
                    (28.dp * audioLanes.size.coerceAtLeast(1)) +
                    (5.dp * laneSpacingCount)

                Box(modifier = Modifier.width(timelineContentWidthDp).height(tracksHeightDp)) {
                    Column(
                        modifier = Modifier
                            .width(timelineContentWidthDp)
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Time Ruler (tap or drag to scrub)
                        Box(
                            modifier = Modifier
                                .width(timelineWidthDp)
                                .height(20.dp)
                                .pointerInput(totalMs, widthPx) {
                                    detectTapGestures { offset ->
                                        if (widthPx > 0f) {
                                            val ms = ((offset.x / widthPx) * totalMs).toLong().coerceIn(0L, totalMs)
                                            onSeek(ms)
                                        }
                                    }
                                }
                                .pointerInput(totalMs, widthPx) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        if (widthPx > 0f) {
                                            val ms = ((change.position.x / widthPx) * totalMs).toLong().coerceIn(0L, totalMs)
                                            onSeek(ms)
                                        }
                                    }
                                }
                        ) {
                            val tickStepSec = layoutMetrics.tickStepSec
                            val labelStepSec = layoutMetrics.labelStepSec
                            val maxSec = layoutMetrics.maxSeconds
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                if (size.width <= 1f || size.height <= 1f) return@Canvas
                                for (sec in 0..maxSec step tickStepSec) {
                                    val x = (sec * 1000f * pxPerMs).dp.toPx().coerceAtMost(size.width)
                                    val major = sec % labelStepSec == 0
                                    drawLine(
                                        color = Color(0xFF64748B),
                                        start = Offset(x, if (major) 4f else 11f),
                                        end = Offset(x, size.height),
                                        strokeWidth = if (major) 2f else 1f
                                    )
                                }
                            }
                            for (sec in 0..maxSec step labelStepSec) {
                                val xDp = (sec * 1000f * pxPerMs).coerceAtMost(layoutMetrics.widthDp - 36f).dp
                                Text(
                                    text = TimeFormatter.formatDuration(sec * 1000L),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.offset(x = xDp + 3.dp)
                                )
                            }
                        }

                        // ================= ABOVE VIDEO: SEPARATE COLOR-CODED TRACKS =================

                        // A1. Text Layer Track(s) — Violet (#8B5CF6)
                        textLanes.forEach { lane ->
                            TimelineLaneContainer(accent = VioletFx, height = 27.dp) {
                                lane.forEach { textItem ->
                                    val xDp = (textItem.startTimeMs * pxPerMs).dp
                                    val wDp = (textItem.durationMs * pxPerMs).coerceAtLeast(64f).dp
                                    val selected = uiState.activeTarget == ActiveLayerTarget.TEXT_LAYER &&
                                        textItem.id == uiState.selectedTextId
                                    TimelineOverlayClipBox(
                                        xDp = xDp,
                                        wDp = wDp,
                                        accent = VioletFx,
                                        isSelected = selected,
                                        badgeText = "TXT",
                                        labelText = textItem.text,
                                        deleteTag = "timeline_delete_text_${textItem.id}",
                                        pxPerMsPx = pxPerMsPx,
                                        onSelect = { onSelectTextLayer(textItem.id) },
                                        onDragStart = {
                                            onSelectTextLayer(textItem.id)
                                            onDragStartUndoSnapshot()
                                        },
                                        onDragDeltaMs = { d -> onMoveTextLayerBy(textItem.id, d) },
                                        onResizeDeltaMs = { d -> onResizeTextDurationBy(textItem.id, d) },
                                        onDelete = { onDeleteTextLayer(textItem.id) }
                                    )
                                }
                            }
                        }

                        // A2. Sticker Track(s) — Sky Blue (#0EA5E9)
                        stickerLanes.forEach { lane ->
                            TimelineLaneContainer(accent = StickerBlue, height = 27.dp) {
                                lane.forEach { st ->
                                    val xDp = (st.startTimeMs * pxPerMs).dp
                                    val wDp = (st.durationMs * pxPerMs).coerceAtLeast(60f).dp
                                    val selected = uiState.activeTarget == ActiveLayerTarget.STICKER_LAYER &&
                                        st.id == uiState.selectedStickerId
                                    TimelineOverlayClipBox(
                                        xDp = xDp,
                                        wDp = wDp,
                                        accent = StickerBlue,
                                        isSelected = selected,
                                        badgeText = "STK",
                                        labelText = "${st.emojiOrCode} ${st.label}",
                                        deleteTag = "timeline_delete_sticker_${st.id}",
                                        pxPerMsPx = pxPerMsPx,
                                        onSelect = { onSelectStickerLayer(st.id) },
                                        onDragStart = {
                                            onSelectStickerLayer(st.id)
                                            onDragStartUndoSnapshot()
                                        },
                                        onDragDeltaMs = { d -> onMoveStickerLayerBy(st.id, d) },
                                        onResizeDeltaMs = { d -> onResizeStickerDurationBy(st.id, d) },
                                        onDelete = { onDeleteStickerLayer(st.id) }
                                    )
                                }
                            }
                        }

                        // A3. Image Overlay Track(s) — Emerald Green (#10B981)
                        overlayLanes.forEach { lane ->
                            TimelineLaneContainer(accent = OverlayGreen, height = 27.dp) {
                                lane.forEach { img ->
                                    val xDp = (img.startTimeMs * pxPerMs).dp
                                    val wDp = (img.durationMs * pxPerMs).coerceAtLeast(64f).dp
                                    val selected = uiState.activeTarget == ActiveLayerTarget.IMAGE_OVERLAY &&
                                        img.id == uiState.selectedImageOverlayId
                                    TimelineOverlayClipBox(
                                        xDp = xDp,
                                        wDp = wDp,
                                        accent = OverlayGreen,
                                        isSelected = selected,
                                        badgeText = "OVL",
                                        labelText = img.displayName,
                                        deleteTag = "timeline_delete_overlay_${img.id}",
                                        pxPerMsPx = pxPerMsPx,
                                        onSelect = { onSelectImageOverlay(img.id) },
                                        onDragStart = {
                                            onSelectImageOverlay(img.id)
                                            onDragStartUndoSnapshot()
                                        },
                                        onDragDeltaMs = { d -> onMoveImageOverlayBy(img.id, d) },
                                        onResizeDeltaMs = { d -> onResizeImageOverlayDurationBy(img.id, d) },
                                        onDelete = { onDeleteImageOverlay(img.id) }
                                    )
                                }
                            }
                        }

                        // A4. Video Effect Track(s) — Amber Gold (#F59E0B)
                        effectLanes.forEach { lane ->
                            TimelineLaneContainer(accent = EffectAmber, height = 26.dp) {
                                lane.forEach { (clip, clipStart, fx) ->
                                    val b = TimelineRangeGuards.resolveEffectBounds(
                                        clipDurationMs = clip.effectiveDurationMs,
                                        requestedStartMs = fx.startOffsetMs,
                                        requestedDurationMs = fx.durationMs
                                    )
                                    val xDp = ((clipStart + b.startMs) * pxPerMs).dp
                                    val wDp = (b.durationMs * pxPerMs).coerceAtLeast(64f).dp
                                    val selected = clip.id == uiState.selectedVideoClipId &&
                                        uiState.activeTarget == ActiveLayerTarget.EFFECT &&
                                        fx.id == uiState.selectedEffectLayerId
                                    Box(
                                        modifier = Modifier
                                            .offset(x = xDp)
                                            .width(wDp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(EffectAmber.copy(alpha = if (selected) 0.45f else 0.25f))
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = EffectAmber,
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .pointerInput(clip.id, fx.id, pxPerMsPx) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        onSelectEffectForClip(clip.id, fx.id)
                                                        onDragStartUndoSnapshot()
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        if (pxPerMsPx > 0f) {
                                                            onMoveEffectOffsetBy(clip.id, (dragAmount.x / pxPerMsPx).toLong(), fx.id)
                                                        }
                                                    }
                                                )
                                            }
                                            .clickable { onSelectEffectForClip(clip.id, fx.id) }
                                            .testTag("timeline_fx_layer_${fx.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .padding(start = 5.dp, end = 26.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.AutoFixHigh,
                                                contentDescription = null,
                                                tint = EffectAmber,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = "FX: ${fx.preset.label}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteEffectForClip(clip.id, fx.id) },
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .padding(end = 10.dp)
                                                .size(18.dp)
                                                .testTag("timeline_delete_fx_${fx.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Delete ${fx.preset.label} effect",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                        DurationResizeHandle(
                                            color = EffectAmber,
                                            onDragStart = {
                                                onSelectEffectForClip(clip.id, fx.id)
                                                onDragStartUndoSnapshot()
                                            },
                                            onResizeDeltaMs = { delta -> onResizeEffectDurationBy(clip.id, delta, fx.id) },
                                            pxPerMsPx = pxPerMsPx,
                                            modifier = Modifier.align(Alignment.CenterEnd)
                                        )
                                    }
                                }
                            }
                        }

                        // A5. Filter Track(s) — Magenta Pink (#EC4899)
                        filterLanes.forEach { lane ->
                            TimelineLaneContainer(accent = FilterMagenta, height = 25.dp) {
                                lane.forEach { (clip, clipStart, flt) ->
                                    val (fStart, fDur) = TimelineRangeGuards.resolveLayerSpan(
                                        clipDurationMs = clip.effectiveDurationMs,
                                        startOffsetMs = flt.startOffsetMs,
                                        durationMs = flt.durationMs
                                    )
                                    val xDp = ((clipStart + fStart) * pxPerMs).dp
                                    val wDp = (fDur * pxPerMs).coerceAtLeast(62f).dp
                                    val selected = clip.id == uiState.selectedVideoClipId &&
                                        uiState.activeTarget == ActiveLayerTarget.FILTER &&
                                        flt.id == uiState.selectedFilterLayerId
                                    Box(
                                        modifier = Modifier
                                            .offset(x = xDp)
                                            .width(wDp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(FilterMagenta.copy(alpha = if (selected) 0.44f else 0.24f))
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = FilterMagenta,
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .pointerInput(clip.id, flt.id, pxPerMsPx) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        onSelectFilterForClip(clip.id, flt.id)
                                                        onDragStartUndoSnapshot()
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        if (pxPerMsPx > 0f) {
                                                            onMoveFilterOffsetBy(clip.id, (dragAmount.x / pxPerMsPx).toLong(), flt.id)
                                                        }
                                                    }
                                                )
                                            }
                                            .clickable { onSelectFilterForClip(clip.id, flt.id) }
                                            .testTag("timeline_filter_layer_${flt.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .padding(start = 5.dp, end = 26.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.FilterVintage,
                                                contentDescription = null,
                                                tint = FilterMagenta,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = "FLT: ${flt.preset.label}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteFilterForClip(clip.id, flt.id) },
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .padding(end = 10.dp)
                                                .size(18.dp)
                                                .testTag("timeline_delete_filter_${flt.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Clear ${flt.preset.label} filter",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                        DurationResizeHandle(
                                            color = FilterMagenta,
                                            onDragStart = {
                                                onSelectFilterForClip(clip.id, flt.id)
                                                onDragStartUndoSnapshot()
                                            },
                                            onResizeDeltaMs = { delta -> onResizeFilterDurationBy(clip.id, delta, flt.id) },
                                            pxPerMsPx = pxPerMsPx,
                                            modifier = Modifier.align(Alignment.CenterEnd)
                                        )
                                    }
                                }
                            }
                        }

                        // A6. Video Mask Track(s) — Lime Green (#84CC16)
                        maskLanes.forEach { lane ->
                            TimelineLaneContainer(accent = MaskLime, height = 26.dp) {
                                lane.forEach { (clip, clipStart, mask) ->
                                    val (mStart, mDur) = TimelineRangeGuards.resolveLayerSpan(
                                        clipDurationMs = clip.effectiveDurationMs,
                                        startOffsetMs = mask.startOffsetMs,
                                        durationMs = mask.durationMs
                                    )
                                    val xDp = ((clipStart + mStart) * pxPerMs).dp
                                    val wDp = (mDur * pxPerMs).coerceAtLeast(66f).dp
                                    val selected = clip.id == uiState.selectedVideoClipId &&
                                        uiState.activeTarget == ActiveLayerTarget.MASK &&
                                        mask.id == uiState.selectedMaskLayerId
                                    Box(
                                        modifier = Modifier
                                            .offset(x = xDp)
                                            .width(wDp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaskLime.copy(alpha = if (selected) 0.44f else 0.24f))
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = MaskLime,
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .pointerInput(clip.id, mask.id, pxPerMsPx) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        onSelectMaskForClip(clip.id, mask.id)
                                                        onDragStartUndoSnapshot()
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        if (pxPerMsPx > 0f) {
                                                            onMoveMaskOffsetBy(clip.id, (dragAmount.x / pxPerMsPx).toLong(), mask.id)
                                                        }
                                                    }
                                                )
                                            }
                                            .clickable { onSelectMaskForClip(clip.id, mask.id) }
                                            .testTag("timeline_mask_layer_${mask.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .padding(start = 5.dp, end = 26.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(MaskLime)
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "MSK",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = Color.Black
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Filled.CropFree,
                                                contentDescription = null,
                                                tint = MaskLime,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = if (mask.inverted) {
                                                    "${mask.preset.label} (Inv)"
                                                } else {
                                                    mask.preset.label
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteMaskForClip(clip.id, mask.id) },
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .padding(end = 10.dp)
                                                .size(18.dp)
                                                .testTag("timeline_delete_mask_${mask.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Clear ${mask.preset.label} mask",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                        DurationResizeHandle(
                                            color = MaskLime,
                                            onDragStart = {
                                                onSelectMaskForClip(clip.id, mask.id)
                                                onDragStartUndoSnapshot()
                                            },
                                            onResizeDeltaMs = { delta -> onResizeMaskDurationBy(clip.id, delta, mask.id) },
                                            pxPerMsPx = pxPerMsPx,
                                            modifier = Modifier.align(Alignment.CenterEnd)
                                        )
                                    }
                                }
                            }
                        }

                        // ================= CENTER: PRIMARY VIDEO TRACK (Cyan) =================
                        TimelineLaneContainer(accent = CyanElectric, height = 48.dp) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (offsets.isEmpty()) {
                                    Surface(
                                        onClick = { showAddMenu = true },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.7f)),
                                        modifier = Modifier
                                            .width(180.dp)
                                            .fillMaxHeight()
                                            .testTag("timeline_end_add_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "Add media", tint = CyanElectric)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Add Video / Photo", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                        }
                                    }
                                    Box(modifier = Modifier.align(Alignment.CenterStart).offset(x = 8.dp)) {
                                        TimelineAddMediaMenu(
                                            expanded = showAddMenu,
                                            onDismiss = { showAddMenu = false },
                                            onAddVideoMedia = onAddVideoMedia,
                                            onAddImageOverlay = onAddImageOverlay,
                                            onAddAudioMedia = onAddAudioMedia,
                                            onAddTextLayer = onAddTextLayer
                                        )
                                    }
                                } else {
                                    val videoSpansDp = offsets.map { (c, s) ->
                                        val startDp = s * pxPerMs
                                        val endDp = startDp + (c.effectiveDurationMs * pxPerMs).coerceAtLeast(2f)
                                        startDp to endDp
                                    }
                                    // Clips are placed strictly at their exact timeline timestamps so split seams
                                    // always match the time ruler, playhead needle, and all overlay/audio tracks.
                                    offsets.forEachIndexed { idx, (clip, clipStartMs) ->
                                        val (clipStartDp, clipEndDp) = videoSpansDp[idx]
                                        val clipWidthDp = (clipEndDp - clipStartDp).coerceAtLeast(2f)
                                        val isDraggingThis = draggingVideoClipId == clip.id
                                        VideoClipTimelineBlock(
                                            clip = clip,
                                            filmstrip = uiState.filmstrips[clip.id].orEmpty(),
                                            clipStartDp = clipStartDp,
                                            widthDp = clipWidthDp.dp,
                                            viewportStartDp = viewportStartDp,
                                            viewportEndDp = viewportEndDp,
                                            pxPerMsPx = pxPerMsPx,
                                            isSelected = uiState.activeTarget == ActiveLayerTarget.VIDEO_CLIP &&
                                                clip.id == uiState.selectedVideoClipId,
                                            isDragging = isDraggingThis,
                                            dragOffsetPx = if (isDraggingThis) videoDragOffsetPx else 0f,
                                            dropTargetLabel = if (isDraggingThis && videoDropTargetIdx != null) {
                                                "#${videoDropTargetIdx!! + 1}"
                                            } else null,
                                            canReorder = offsets.size > 1,
                                            onSelect = { onSelectVideoClip(clip.id) },
                                            onDelete = { onDeleteVideoClip(clip.id) },
                                            onTrimStart = onDragStartUndoSnapshot,
                                            onTrimDelta = { deltaStart, deltaEnd ->
                                                onTrimVideoClip(
                                                    clip.trimStartMs + deltaStart,
                                                    clip.trimEndMs + deltaEnd
                                                )
                                            },
                                            onReorderDragStart = {
                                                onSelectVideoClip(clip.id)
                                                draggingVideoClipId = clip.id
                                                videoDragOffsetPx = 0f
                                                videoDropTargetIdx = idx
                                            },
                                            onReorderDragDelta = { deltaPx ->
                                                if (draggingVideoClipId == clip.id) {
                                                    videoDragOffsetPx += deltaPx
                                                    val dragDp = with(density) { videoDragOffsetPx.toDp().value }
                                                    val centerDp = (clipStartDp + clipEndDp) * 0.5f + dragDp
                                                    videoDropTargetIdx = TimelineRangeGuards.resolveDropInsertIndex(
                                                        draggedCenterDp = centerDp,
                                                        itemSpansDp = videoSpansDp,
                                                        fromIndex = idx
                                                    )
                                                }
                                            },
                                            onReorderDragEnd = {
                                                val targetIdx = videoDropTargetIdx
                                                draggingVideoClipId = null
                                                videoDragOffsetPx = 0f
                                                videoDropTargetIdx = null
                                                if (targetIdx != null && targetIdx != idx) {
                                                    onReorderVideoClip(clip.id, targetIdx)
                                                }
                                            },
                                            onReorderDragCancel = {
                                                draggingVideoClipId = null
                                                videoDragOffsetPx = 0f
                                                videoDropTargetIdx = null
                                            },
                                            modifier = Modifier
                                                .offset(x = clipStartDp.dp)
                                                .zIndex(if (isDraggingThis) 20f else 1f)
                                        )
                                    }

                                    // Drop insertion bar when reordering video/image clips
                                    val activeDragId = draggingVideoClipId
                                    val targetIdx = videoDropTargetIdx
                                    if (activeDragId != null && targetIdx != null) {
                                        val fromIdx = offsets.indexOfFirst { it.first.id == activeDragId }
                                        if (fromIdx >= 0 && targetIdx != fromIdx) {
                                            val seamX = if (targetIdx < fromIdx) {
                                                videoSpansDp[targetIdx].first
                                            } else {
                                                videoSpansDp[targetIdx].second
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = (seamX - 2f).dp)
                                                    .width(4.dp)
                                                    .fillMaxHeight()
                                                    .zIndex(25f)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(CyanElectric)
                                            )
                                        }
                                    }

                                    // Transition buttons float over clip seams instead of taking horizontal space in a Row.
                                    if (draggingVideoClipId == null) {
                                        offsets.forEachIndexed { idx, (clip, clipStartMs) ->
                                            if (idx < offsets.lastIndex) {
                                                val seamX = (clipStartMs + clip.effectiveDurationMs) * pxPerMs
                                                val hasTransition = clip.transitionOut.preset != TransitionPreset.NONE
                                                val isTransitionSelected = uiState.activeTarget == ActiveLayerTarget.TRANSITION &&
                                                    clip.id == uiState.selectedVideoClipId
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.CenterStart)
                                                        .offset(x = (seamX - 11f).dp)
                                                        .zIndex(2f)
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (hasTransition) VioletFx else MaterialTheme.colorScheme.surfaceContainerHigh
                                                        )
                                                        .border(
                                                            width = if (isTransitionSelected) 2.dp else 1.dp,
                                                            color = if (isTransitionSelected) CyanElectric else MaterialTheme.colorScheme.outline,
                                                            shape = CircleShape
                                                        )
                                                        .clickable { onOpenTransitionsForClip(clip.id) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.CompareArrows,
                                                        contentDescription = "Transition",
                                                        tint = if (hasTransition) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val videoEndMs = offsets.last().let { (c, s) -> s + c.effectiveDurationMs }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .offset(x = (videoEndMs * pxPerMs + 8f).dp)
                                            .zIndex(5f)
                                    ) {
                                        IconButton(
                                            onClick = { showAddMenu = true },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("timeline_end_add_button")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                    .border(1.5.dp, CyanElectric, RoundedCornerShape(10.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Add,
                                                    contentDescription = "Add video, image, audio, or text",
                                                    tint = CyanElectric,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        TimelineAddMediaMenu(
                                            expanded = showAddMenu,
                                            onDismiss = { showAddMenu = false },
                                            onAddVideoMedia = onAddVideoMedia,
                                            onAddImageOverlay = onAddImageOverlay,
                                            onAddAudioMedia = onAddAudioMedia,
                                            onAddTextLayer = onAddTextLayer
                                        )
                                    }
                                }
                            }
                        }

                        // ================= BELOW VIDEO: AUDIO / SFX / VOICEOVER LANES =================
                        if (audioLanes.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(CoralStudio.copy(alpha = 0.08f))
                                    .border(1.dp, CoralStudio.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "Audio track — open Audio tool to add music, SFX, or voiceover",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            audioLanes.forEach { lane ->
                                val laneAccent = lane.firstOrNull()?.let { audioAccentColor(it) } ?: CoralStudio
                                val laneIds = lane.map { it.id }
                                val audioSpansDp = lane.map { audio ->
                                    val s = audio.startTimeMs * pxPerMs
                                    val w = (audio.effectiveDurationMs * pxPerMs).coerceAtLeast(56f)
                                    s to (s + w)
                                }
                                val laneHasActiveDrag = draggingAudioClipId != null && draggingAudioLaneIds == laneIds
                                TimelineLaneContainer(accent = laneAccent, height = 28.dp) {
                                    lane.forEachIndexed { idx, audio ->
                                        val (startDp, endDp) = audioSpansDp[idx]
                                        val wDp = (endDp - startDp).coerceAtLeast(56f).dp
                                        val isDraggingThis = draggingAudioClipId == audio.id
                                        AudioClipTimelineBlock(
                                            clip = audio,
                                            widthDp = wDp,
                                            isSelected = uiState.activeTarget == ActiveLayerTarget.AUDIO_CLIP &&
                                                audio.id == uiState.selectedAudioClipId,
                                            isDragging = isDraggingThis,
                                            dragOffsetPx = if (isDraggingThis && lane.size > 1) audioDragOffsetPx else 0f,
                                            dropTargetLabel = if (isDraggingThis && lane.size > 1 && audioDropTargetIdx != null) {
                                                "#${audioDropTargetIdx!! + 1}"
                                            } else null,
                                            canReorderInLane = lane.size > 1,
                                            pxPerMsPx = pxPerMsPx,
                                            onClick = { onSelectAudioClip(audio.id) },
                                            onDragMoveMs = { dragPx ->
                                                onMoveAudioClipBy(audio.id, (dragPx / pxPerMsPx).toLong())
                                            },
                                            onResizeDurationMs = { deltaMs ->
                                                onResizeAudioDurationBy(audio.id, deltaMs)
                                            },
                                            onDelete = { onDeleteAudioClip(audio.id) },
                                            onDragStart = {
                                                onSelectAudioClip(audio.id)
                                                onDragStartUndoSnapshot()
                                            },
                                            onReorderDragStart = {
                                                onSelectAudioClip(audio.id)
                                                draggingAudioClipId = audio.id
                                                draggingAudioLaneIds = laneIds
                                                audioDragOffsetPx = 0f
                                                audioDropTargetIdx = idx
                                            },
                                            onReorderDragDelta = { deltaPx ->
                                                if (draggingAudioClipId == audio.id) {
                                                    audioDragOffsetPx += deltaPx
                                                    val dragDp = with(density) { audioDragOffsetPx.toDp().value }
                                                    val centerDp = (startDp + endDp) * 0.5f + dragDp
                                                    audioDropTargetIdx = TimelineRangeGuards.resolveDropInsertIndex(
                                                        draggedCenterDp = centerDp,
                                                        itemSpansDp = audioSpansDp,
                                                        fromIndex = idx
                                                    )
                                                }
                                            },
                                            onReorderDragEnd = {
                                                val targetIdx = audioDropTargetIdx
                                                draggingAudioClipId = null
                                                draggingAudioLaneIds = emptyList()
                                                audioDragOffsetPx = 0f
                                                audioDropTargetIdx = null
                                                if (targetIdx != null && targetIdx != idx) {
                                                    onReorderAudioClipInLane(laneIds, audio.id, targetIdx)
                                                }
                                            },
                                            onReorderDragCancel = {
                                                draggingAudioClipId = null
                                                draggingAudioLaneIds = emptyList()
                                                audioDragOffsetPx = 0f
                                                audioDropTargetIdx = null
                                            },
                                            modifier = Modifier
                                                .offset(x = startDp.dp)
                                                .zIndex(if (isDraggingThis) 20f else 1f)
                                        )
                                    }

                                    if (laneHasActiveDrag && audioDropTargetIdx != null) {
                                        val fromIdx = lane.indexOfFirst { it.id == draggingAudioClipId }
                                        val targetIdx = audioDropTargetIdx!!
                                        if (fromIdx >= 0 && targetIdx != fromIdx) {
                                            val seamX = if (targetIdx < fromIdx) {
                                                audioSpansDp[targetIdx].first
                                            } else {
                                                audioSpansDp[targetIdx].second
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = (seamX - 2f).dp)
                                                    .width(4.dp)
                                                    .fillMaxHeight()
                                                    .zIndex(25f)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(laneAccent)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Playhead vertical needle across all tracks
                    val playheadX = (uiState.playheadMillis * pxPerMs)
                        .let { if (it.isFinite()) it else 0f }
                        .coerceIn(0f, layoutMetrics.widthDp)
                    val playheadDp = playheadX.dp
                    Box(
                        modifier = Modifier
                            .offset(x = playheadDp - 1.dp)
                            .width(2.dp)
                            .height(tracksHeightDp)
                            .background(CyanElectric)
                    )
                    Box(
                        modifier = Modifier
                            .offset { IntOffset((with(density) { playheadDp.toPx() } - 8f).roundToInt(), 0) }
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(CyanElectric)
                    )
                }
            }
            }
        }
    }
}

private fun audioAccentColor(clip: AudioClipItem): Color = when {
    clip.isSoundEffect -> SfxOrange
    clip.isVoiceover -> VoiceTeal
    else -> CoralStudio
}

private fun <T> packNonOverlappingLanes(
    items: List<T>,
    rangeProvider: (T) -> Pair<Long, Long>
): List<List<T>> {
    if (items.isEmpty()) return emptyList()
    val sorted = items.sortedBy { rangeProvider(it).first }
    val lanes = mutableListOf<MutableList<T>>()
    val laneEnds = mutableListOf<Long>()
    sorted.forEach { item ->
        val (start, end) = rangeProvider(item)
        val safeEnd = maxOf(start + 250L, end)
        val targetIdx = laneEnds.indexOfFirst { it <= start }
        if (targetIdx >= 0) {
            lanes[targetIdx].add(item)
            laneEnds[targetIdx] = safeEnd
        } else {
            lanes.add(mutableListOf(item))
            laneEnds.add(safeEnd)
        }
    }
    return lanes
}

@Composable
private fun TimelineAddMediaMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onAddVideoMedia: () -> Unit,
    onAddImageOverlay: () -> Unit,
    onAddAudioMedia: () -> Unit,
    onAddTextLayer: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text("Video / Photo", maxLines = 1, softWrap = false) },
            leadingIcon = { Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = CyanElectric) },
            onClick = {
                onDismiss()
                onAddVideoMedia()
            },
            modifier = Modifier.testTag("timeline_add_menu_video")
        )
        DropdownMenuItem(
            text = { Text("Image Overlay", maxLines = 1, softWrap = false) },
            leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null, tint = OverlayGreen) },
            onClick = {
                onDismiss()
                onAddImageOverlay()
            },
            modifier = Modifier.testTag("timeline_add_menu_overlay")
        )
        DropdownMenuItem(
            text = { Text("Audio", maxLines = 1, softWrap = false) },
            leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null, tint = CoralStudio) },
            onClick = {
                onDismiss()
                onAddAudioMedia()
            },
            modifier = Modifier.testTag("timeline_add_menu_audio")
        )
        DropdownMenuItem(
            text = { Text("Text", maxLines = 1, softWrap = false) },
            leadingIcon = { Icon(Icons.Filled.TextFields, contentDescription = null, tint = VioletFx) },
            onClick = {
                onDismiss()
                onAddTextLayer()
            },
            modifier = Modifier.testTag("timeline_add_menu_text")
        )
    }
}

@Composable
private fun TimelineLaneContainer(
    accent: Color,
    height: Dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.08f))
    ) {
        content()
    }
}

@Composable
private fun TimelineOverlayClipBox(
    xDp: Dp,
    wDp: Dp,
    accent: Color,
    isSelected: Boolean,
    badgeText: String,
    labelText: String,
    deleteTag: String,
    pxPerMsPx: Float,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onDragDeltaMs: (Long) -> Unit,
    onResizeDeltaMs: (Long) -> Unit,
    onDelete: () -> Unit
) {
    Box(
        modifier = Modifier
            .offset(x = xDp)
            .width(wDp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = if (isSelected) 0.45f else 0.25f))
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = accent,
                shape = RoundedCornerShape(6.dp)
            )
            .pointerInput(deleteTag, pxPerMsPx) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (pxPerMsPx > 0f) {
                            onDragDeltaMs((dragAmount.x / pxPerMsPx).toLong())
                        }
                    }
                )
            }
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 5.dp, end = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    color = Color.Black
                )
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
                .size(18.dp)
                .testTag(deleteTag)
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Delete $labelText",
                tint = Color.White,
                modifier = Modifier.size(11.dp)
            )
        }
        DurationResizeHandle(
            color = accent,
            onDragStart = onDragStart,
            onResizeDeltaMs = onResizeDeltaMs,
            pxPerMsPx = pxPerMsPx,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun DurationResizeHandle(
    color: Color,
    onDragStart: () -> Unit,
    onResizeDeltaMs: (Long) -> Unit,
    pxPerMsPx: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(10.dp)
            .fillMaxHeight()
            .background(color)
            .pointerInput(pxPerMsPx) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (pxPerMsPx > 0f) {
                            onResizeDeltaMs((dragAmount.x / pxPerMsPx).toLong())
                        }
                    }
                )
            }
    )
}

@Composable
private fun VideoClipTimelineBlock(
    clip: VideoClipItem,
    filmstrip: List<String>,
    clipStartDp: Float,
    widthDp: Dp,
    viewportStartDp: Float,
    viewportEndDp: Float,
    pxPerMsPx: Float,
    isSelected: Boolean,
    isDragging: Boolean,
    dragOffsetPx: Float,
    dropTargetLabel: String?,
    canReorder: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onTrimStart: () -> Unit,
    onTrimDelta: (Long, Long) -> Unit,
    onReorderDragStart: () -> Unit,
    onReorderDragDelta: (Float) -> Unit,
    onReorderDragEnd: () -> Unit,
    onReorderDragCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cornerShape = RoundedCornerShape(if (widthDp >= 16.dp) 6.dp else 2.dp)
    val tileWidthDp = 64f
    val latestCanReorder by rememberUpdatedState(canReorder)
    val latestOnDragStart by rememberUpdatedState(onReorderDragStart)
    val latestOnDragDelta by rememberUpdatedState(onReorderDragDelta)
    val latestOnDragEnd by rememberUpdatedState(onReorderDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onReorderDragCancel)
    Box(
        modifier = modifier
            .width(widthDp)
            .fillMaxHeight()
            .graphicsLayer {
                if (isDragging) {
                    translationX = dragOffsetPx
                    scaleX = 1.05f
                    scaleY = 1.05f
                    alpha = 0.92f
                }
            }
            .clip(cornerShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = if (isDragging) 2.5.dp else if (isSelected) 2.dp else 1.dp,
                color = if (isSelected || isDragging) CyanElectric else MaterialTheme.colorScheme.outline,
                shape = cornerShape
            )
            .pointerInput(clip.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        if (latestCanReorder) latestOnDragStart()
                    },
                    onDrag = { change, dragAmount ->
                        if (latestCanReorder) {
                            change.consume()
                            latestOnDragDelta(dragAmount.x)
                        }
                    },
                    onDragEnd = {
                        if (latestCanReorder) latestOnDragEnd()
                    },
                    onDragCancel = {
                        if (latestCanReorder) latestOnDragCancel()
                    }
                )
            }
            .clickable(onClick = onSelect)
    ) {
        if (filmstrip.isNotEmpty()) {
            val totalTiles = ceil((widthDp.value / tileWidthDp).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
            val visibleTiles = TimelineRangeGuards.computeVisibleFilmstripTiles(
                clipStartDp = clipStartDp,
                clipWidthDp = widthDp.value,
                tileWidthDp = tileWidthDp,
                viewportStartDp = viewportStartDp,
                viewportEndDp = viewportEndDp,
                bufferTiles = 2
            )
            Box(modifier = Modifier.fillMaxSize()) {
                for (tileIdx in visibleTiles) {
                    val frameIdx = ((tileIdx + 0.5f) / totalTiles.toFloat() * filmstrip.size)
                        .toInt()
                        .coerceIn(0, filmstrip.lastIndex)
                    val path = filmstrip[frameIdx]
                    AsyncImage(
                        model = File(path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .offset(x = (tileIdx * tileWidthDp).dp)
                            .width(tileWidthDp.dp)
                            .fillMaxHeight()
                    )
                }
            }
        } else if (!clip.thumbnailPath.isNullOrBlank()) {
            val totalTiles = ceil((widthDp.value / tileWidthDp).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
            if (totalTiles <= 1) {
                AsyncImage(
                    model = File(clip.thumbnailPath),
                    contentDescription = clip.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val visibleTiles = TimelineRangeGuards.computeVisibleFilmstripTiles(
                    clipStartDp = clipStartDp,
                    clipWidthDp = widthDp.value,
                    tileWidthDp = tileWidthDp,
                    viewportStartDp = viewportStartDp,
                    viewportEndDp = viewportEndDp,
                    bufferTiles = 2
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    for (tileIdx in visibleTiles) {
                        AsyncImage(
                            model = File(clip.thumbnailPath),
                            contentDescription = if (tileIdx == visibleTiles.first) clip.displayName else null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .offset(x = (tileIdx * tileWidthDp).dp)
                                .width(tileWidthDp.dp)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        if (widthDp >= 38.dp) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = if (isSelected) 14.dp else 4.dp, top = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (clip.isReversed) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(CyanElectric)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "REV",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            color = Color.Black
                        )
                    }
                }
                if (clip.effectiveMasks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaskLime)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "MSK",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            color = Color.Black
                        )
                    }
                }
            }
        }

        if (isSelected && widthDp >= 40.dp) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 13.dp, top = 2.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color(0xCCDC2626))
                    .testTag("timeline_delete_video_${clip.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Delete ${clip.displayName}",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }

        if (isDragging && dropTargetLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CyanElectric)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = dropTargetLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = Color.Black,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (widthDp >= 32.dp) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .background(Color(0xAA0B0D14))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (clip.isMuted) {
                        Icon(
                            imageVector = Icons.Filled.VolumeOff,
                            contentDescription = "Muted",
                            tint = CoralStudio,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    if (clip.keyframes.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Filled.Diamond,
                            contentDescription = "Keyframes",
                            tint = EffectAmber,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                    Text(
                        text = TimeFormatter.formatDuration(clip.effectiveDurationMs),
                        style = MonoTimeStyle.copy(fontSize = 10.sp),
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }

        if (isSelected && widthDp >= 30.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(12.dp)
                    .fillMaxHeight()
                    .background(CyanElectric)
                    .pointerInput(clip.id, pxPerMsPx) {
                        detectDragGestures(
                            onDragStart = { onTrimStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val deltaMs = if (pxPerMsPx > 0f) (dragAmount.x / pxPerMsPx).toLong() else 0L
                                onTrimDelta(deltaMs, 0L)
                            }
                        )
                    }
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(12.dp)
                    .fillMaxHeight()
                    .background(CyanElectric)
                    .pointerInput(clip.id, pxPerMsPx) {
                        detectDragGestures(
                            onDragStart = { onTrimStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val deltaMs = if (pxPerMsPx > 0f) (dragAmount.x / pxPerMsPx).toLong() else 0L
                                onTrimDelta(0L, deltaMs)
                            }
                        )
                    }
            )
        }
    }
}

@Composable
private fun AudioClipTimelineBlock(
    clip: AudioClipItem,
    widthDp: Dp,
    isSelected: Boolean,
    isDragging: Boolean,
    dragOffsetPx: Float,
    dropTargetLabel: String?,
    canReorderInLane: Boolean,
    pxPerMsPx: Float,
    onClick: () -> Unit,
    onDragStart: () -> Unit,
    onDragMoveMs: (Float) -> Unit,
    onReorderDragStart: () -> Unit,
    onReorderDragDelta: (Float) -> Unit,
    onReorderDragEnd: () -> Unit,
    onReorderDragCancel: () -> Unit,
    onResizeDurationMs: (Long) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = audioAccentColor(clip)
    val latestCanReorder by rememberUpdatedState(canReorderInLane)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragMoveMs by rememberUpdatedState(onDragMoveMs)
    val latestOnReorderStart by rememberUpdatedState(onReorderDragStart)
    val latestOnReorderDelta by rememberUpdatedState(onReorderDragDelta)
    val latestOnReorderEnd by rememberUpdatedState(onReorderDragEnd)
    val latestOnReorderCancel by rememberUpdatedState(onReorderDragCancel)
    Box(
        modifier = modifier
            .width(widthDp)
            .fillMaxHeight()
            .graphicsLayer {
                if (isDragging) {
                    translationX = dragOffsetPx
                    scaleX = 1.04f
                    scaleY = 1.06f
                    alpha = 0.92f
                }
            }
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = if (isSelected || isDragging) 0.44f else 0.2f))
            .border(
                width = if (isDragging) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                color = accent,
                shape = RoundedCornerShape(6.dp)
            )
            .pointerInput(clip.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        if (latestCanReorder) latestOnReorderStart() else latestOnDragStart()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (latestCanReorder) {
                            latestOnReorderDelta(dragAmount.x)
                        } else {
                            latestOnDragMoveMs(dragAmount.x)
                        }
                    },
                    onDragEnd = {
                        if (latestCanReorder) latestOnReorderEnd()
                    },
                    onDragCancel = {
                        if (latestCanReorder) latestOnReorderCancel()
                    }
                )
            }
            .clickable(onClick = onClick)
    ) {
        val peaks = clip.waveformPeaks.ifEmpty { List(24) { 0.4f } }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val barWidth = (size.width / peaks.size).coerceAtLeast(2f)
            peaks.forEachIndexed { idx, amp ->
                val x = idx * barWidth + barWidth * 0.5f
                val h = (size.height * amp.coerceIn(0.15f, 1f))
                drawLine(
                    color = accent.copy(alpha = if (clip.isMuted) 0.3f else 0.85f),
                    start = Offset(x, (size.height - h) / 2f),
                    end = Offset(x, (size.height + h) / 2f),
                    strokeWidth = (barWidth * 0.55f).coerceIn(1.5f, 5f)
                )
            }
        }
        val tag = when {
            clip.isSoundEffect -> "SFX: "
            clip.isVoiceover -> "MIC: "
            else -> "AUD: "
        }
        Text(
            text = "$tag${clip.displayName}",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, end = 28.dp, top = 2.dp)
        )
        if (isDragging && dropTargetLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = dropTargetLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = Color.Black,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
                .size(18.dp)
                .testTag("timeline_delete_audio_${clip.id}")
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Delete ${clip.displayName}",
                tint = Color.White,
                modifier = Modifier.size(11.dp)
            )
        }
        if (isSelected) {
            DurationResizeHandle(
                color = accent,
                onDragStart = onDragStart,
                onResizeDeltaMs = onResizeDurationMs,
                pxPerMsPx = pxPerMsPx,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}
