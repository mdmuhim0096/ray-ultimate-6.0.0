package com.example.feature.editor

import com.example.domain.model.TimelineProjectData
import com.example.domain.model.VideoEffectPreset
import com.example.domain.model.VideoFilterPreset
import com.example.domain.model.VideoMaskPreset

data class TimelineSelectionState(
    val activeTarget: ActiveLayerTarget = ActiveLayerTarget.NONE,
    val selectedVideoClipId: String? = null,
    val selectedAudioClipId: String? = null,
    val selectedTextId: String? = null,
    val selectedStickerId: String? = null,
    val selectedImageOverlayId: String? = null,
    val selectedEffectLayerId: String? = null,
    val selectedFilterLayerId: String? = null,
    val selectedMaskLayerId: String? = null,
    val isEffectPresetEditMode: Boolean = false,
    val isFilterPresetEditMode: Boolean = false,
    val isMaskPresetEditMode: Boolean = false
)

object TimelineSelectionReducer {

    fun clear(): TimelineSelectionState = TimelineSelectionState()

    fun selectVideoClip(clipId: String?): TimelineSelectionState =
        if (clipId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.VIDEO_CLIP,
            selectedVideoClipId = clipId
        )

    fun selectAudioClip(audioId: String?): TimelineSelectionState =
        if (audioId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.AUDIO_CLIP,
            selectedAudioClipId = audioId
        )

    fun selectTextLayer(textId: String?): TimelineSelectionState =
        if (textId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.TEXT_LAYER,
            selectedTextId = textId
        )

    fun selectStickerLayer(stickerId: String?): TimelineSelectionState =
        if (stickerId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.STICKER_LAYER,
            selectedStickerId = stickerId
        )

    fun selectImageOverlay(overlayId: String?): TimelineSelectionState =
        if (overlayId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.IMAGE_OVERLAY,
            selectedImageOverlayId = overlayId
        )

    fun selectEffectForClip(
        clipId: String?,
        effectId: String? = null,
        editPresetMode: Boolean = effectId != null
    ): TimelineSelectionState =
        if (clipId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.EFFECT,
            selectedVideoClipId = clipId,
            selectedEffectLayerId = effectId,
            isEffectPresetEditMode = effectId != null && editPresetMode
        )

    fun selectFilterForClip(
        clipId: String?,
        filterId: String? = null,
        editPresetMode: Boolean = filterId != null
    ): TimelineSelectionState =
        if (clipId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.FILTER,
            selectedVideoClipId = clipId,
            selectedFilterLayerId = filterId,
            isFilterPresetEditMode = filterId != null && editPresetMode
        )

    fun selectMaskForClip(
        clipId: String?,
        maskId: String? = null,
        editPresetMode: Boolean = maskId != null
    ): TimelineSelectionState =
        if (clipId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.MASK,
            selectedVideoClipId = clipId,
            selectedMaskLayerId = maskId,
            isMaskPresetEditMode = maskId != null && editPresetMode
        )

    fun selectTransitionForClip(clipId: String?): TimelineSelectionState =
        if (clipId == null) clear()
        else TimelineSelectionState(
            activeTarget = ActiveLayerTarget.TRANSITION,
            selectedVideoClipId = clipId
        )

    fun resolveVideoClipId(
        current: TimelineSelectionState,
        timeline: TimelineProjectData,
        playheadMs: Long
    ): String? {
        val currentValid = current.selectedVideoClipId?.takeIf { id ->
            timeline.videoClips.any { it.id == id }
        }
        if (currentValid != null) return currentValid
        val atPlayhead = timeline.clipStartOffsets().firstOrNull { (clip, start) ->
            playheadMs >= start && playheadMs <= start + clip.effectiveDurationMs
        }?.first?.id
        return atPlayhead ?: timeline.videoClips.firstOrNull()?.id
    }

    fun resolveClipIdAtPlayhead(
        timeline: TimelineProjectData,
        playheadMs: Long,
        fallbackClipId: String? = null
    ): String? {
        val atPlayhead = timeline.clipStartOffsets().firstOrNull { (clip, start) ->
            playheadMs >= start && playheadMs < start + clip.effectiveDurationMs
        }?.first?.id
            ?: timeline.clipStartOffsets().firstOrNull { (clip, start) ->
                playheadMs >= start && playheadMs <= start + clip.effectiveDurationMs
            }?.first?.id
        if (atPlayhead != null) return atPlayhead
        val validFallback = fallbackClipId?.takeIf { id ->
            timeline.videoClips.any { it.id == id }
        }
        return validFallback ?: timeline.videoClips.firstOrNull()?.id
    }

    fun forTool(
        current: TimelineSelectionState,
        tool: EditorToolTab,
        timeline: TimelineProjectData,
        playheadMs: Long,
        preserveLayerSelection: Boolean = false
    ): TimelineSelectionState {
        return when (tool) {
            EditorToolTab.EDIT,
            EditorToolTab.ADJUST -> selectVideoClip(resolveVideoClipId(current, timeline, playheadMs))

            EditorToolTab.EFFECTS -> {
                val selectedClip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                val existingId = current.selectedEffectLayerId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.EFFECT &&
                        selectedClip?.effectiveEffects?.any { it.id == id } == true
                }
                if (preserveLayerSelection && existingId != null && selectedClip != null) {
                    selectEffectForClip(
                        clipId = selectedClip.id,
                        effectId = existingId,
                        editPresetMode = current.isEffectPresetEditMode
                    )
                } else {
                    val clipId = resolveClipIdAtPlayhead(timeline, playheadMs, current.selectedVideoClipId)
                    selectEffectForClip(clipId = clipId, effectId = null, editPresetMode = false)
                }
            }

            EditorToolTab.FILTERS -> {
                val selectedClip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                val existingId = current.selectedFilterLayerId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.FILTER &&
                        selectedClip?.effectiveFilters?.any { it.id == id } == true
                }
                if (preserveLayerSelection && existingId != null && selectedClip != null) {
                    selectFilterForClip(
                        clipId = selectedClip.id,
                        filterId = existingId,
                        editPresetMode = current.isFilterPresetEditMode
                    )
                } else {
                    val clipId = resolveClipIdAtPlayhead(timeline, playheadMs, current.selectedVideoClipId)
                    selectFilterForClip(clipId = clipId, filterId = null, editPresetMode = false)
                }
            }

            EditorToolTab.MASK -> {
                val selectedClip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                val existingId = current.selectedMaskLayerId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.MASK &&
                        selectedClip?.effectiveMasks?.any { it.id == id } == true
                }
                if (preserveLayerSelection && existingId != null && selectedClip != null) {
                    selectMaskForClip(
                        clipId = selectedClip.id,
                        maskId = existingId,
                        editPresetMode = current.isMaskPresetEditMode
                    )
                } else {
                    val clipId = resolveClipIdAtPlayhead(timeline, playheadMs, current.selectedVideoClipId)
                    selectMaskForClip(clipId = clipId, maskId = null, editPresetMode = false)
                }
            }

            EditorToolTab.TRANSITIONS -> selectTransitionForClip(resolveVideoClipId(current, timeline, playheadMs))

            EditorToolTab.AUDIO -> {
                val validExisting = current.selectedAudioClipId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.AUDIO_CLIP &&
                        timeline.audioClips.any { it.id == id }
                }
                val atPlayhead = timeline.audioClips.firstOrNull {
                    playheadMs in it.startTimeMs..(it.startTimeMs + it.effectiveDurationMs)
                }?.id
                val targetId = validExisting ?: atPlayhead ?: timeline.audioClips.firstOrNull()?.id
                selectAudioClip(targetId)
            }

            EditorToolTab.TEXT -> {
                val validExisting = current.selectedTextId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.TEXT_LAYER &&
                        timeline.textLayers.any { it.id == id }
                }
                val atPlayhead = timeline.textLayers.firstOrNull {
                    playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs)
                }?.id
                selectTextLayer(validExisting ?: atPlayhead)
            }

            EditorToolTab.STICKERS -> {
                val validExisting = current.selectedStickerId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.STICKER_LAYER &&
                        timeline.stickerLayers.any { it.id == id }
                }
                val atPlayhead = timeline.stickerLayers.firstOrNull {
                    playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs)
                }?.id
                selectStickerLayer(validExisting ?: atPlayhead)
            }

            EditorToolTab.OVERLAY -> {
                val validExisting = current.selectedImageOverlayId?.takeIf { id ->
                    current.activeTarget == ActiveLayerTarget.IMAGE_OVERLAY &&
                        timeline.imageOverlays.any { it.id == id }
                }
                val atPlayhead = timeline.imageOverlays.firstOrNull {
                    playheadMs in it.startTimeMs..(it.startTimeMs + it.durationMs)
                }?.id
                selectImageOverlay(validExisting ?: atPlayhead)
            }

            EditorToolTab.CANVAS -> clear()
        }
    }

    fun reconcile(
        current: TimelineSelectionState,
        timeline: TimelineProjectData
    ): TimelineSelectionState {
        return when (current.activeTarget) {
            ActiveLayerTarget.NONE -> clear()

            ActiveLayerTarget.VIDEO_CLIP -> {
                val validId = current.selectedVideoClipId?.takeIf { id ->
                    timeline.videoClips.any { it.id == id }
                } ?: timeline.videoClips.firstOrNull()?.id
                selectVideoClip(validId)
            }

            ActiveLayerTarget.AUDIO_CLIP -> {
                val validId = current.selectedAudioClipId?.takeIf { id ->
                    timeline.audioClips.any { it.id == id }
                }
                selectAudioClip(validId)
            }

            ActiveLayerTarget.TEXT_LAYER -> {
                val validId = current.selectedTextId?.takeIf { id ->
                    timeline.textLayers.any { it.id == id }
                }
                selectTextLayer(validId)
            }

            ActiveLayerTarget.STICKER_LAYER -> {
                val validId = current.selectedStickerId?.takeIf { id ->
                    timeline.stickerLayers.any { it.id == id }
                }
                selectStickerLayer(validId)
            }

            ActiveLayerTarget.IMAGE_OVERLAY -> {
                val validId = current.selectedImageOverlayId?.takeIf { id ->
                    timeline.imageOverlays.any { it.id == id }
                }
                selectImageOverlay(validId)
            }

            ActiveLayerTarget.EFFECT -> {
                val clip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                if (clip != null) {
                    val validId = current.selectedEffectLayerId?.takeIf { id ->
                        clip.effectiveEffects.any { it.id == id }
                    }
                    if (validId != null) selectEffectForClip(clip.id, validId, current.isEffectPresetEditMode)
                    else if (current.selectedEffectLayerId == null) selectEffectForClip(clip.id, null, false)
                    else clear()
                } else {
                    clear()
                }
            }

            ActiveLayerTarget.FILTER -> {
                val clip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                if (clip != null) {
                    val validId = current.selectedFilterLayerId?.takeIf { id ->
                        clip.effectiveFilters.any { it.id == id }
                    }
                    if (validId != null) selectFilterForClip(clip.id, validId, current.isFilterPresetEditMode)
                    else if (current.selectedFilterLayerId == null) selectFilterForClip(clip.id, null, false)
                    else clear()
                } else {
                    clear()
                }
            }

            ActiveLayerTarget.MASK -> {
                val clip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                if (clip != null) {
                    val validId = current.selectedMaskLayerId?.takeIf { id ->
                        clip.effectiveMasks.any { it.id == id }
                    }
                    if (validId != null) selectMaskForClip(clip.id, validId, current.isMaskPresetEditMode)
                    else if (current.selectedMaskLayerId == null) selectMaskForClip(clip.id, null, false)
                    else clear()
                } else {
                    clear()
                }
            }

            ActiveLayerTarget.TRANSITION -> {
                val clip = timeline.videoClips.firstOrNull { it.id == current.selectedVideoClipId }
                if (clip != null) {
                    selectTransitionForClip(clip.id)
                } else {
                    clear()
                }
            }
        }
    }
}
