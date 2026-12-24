package com.example.feature.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.model.AspectRatioPreset
import com.example.core.model.MediaType
import com.example.core.util.IdGenerator
import com.example.data.media.MediaStorageManager
import com.example.domain.model.AdjustmentSettings
import com.example.domain.model.AudioClipItem
import com.example.domain.model.CanvasBackgroundMode
import com.example.domain.model.CanvasFitMode
import com.example.domain.model.ChromaKeySettings
import com.example.domain.model.CropRectData
import com.example.domain.model.EffectSettings
import com.example.domain.model.FilterSettings
import com.example.domain.model.ImageOverlayItem
import com.example.domain.model.KeyframeEasing
import com.example.domain.model.KeyframePoint
import com.example.domain.model.KeyframeProperty
import com.example.domain.model.LayerAnimationSettings
import com.example.domain.model.MaskSettings
import com.example.domain.model.MediaAsset
import com.example.domain.model.StickerOverlayItem
import com.example.domain.model.TextAnimationType
import com.example.domain.model.TextOverlayItem
import com.example.domain.model.TimelineProjectData
import com.example.domain.model.TimelineRangeGuards
import com.example.domain.model.TransitionPreset
import com.example.domain.model.TransitionSettings
import com.example.domain.model.VideoClipItem
import com.example.domain.model.VideoEffectPreset
import com.example.domain.model.VideoFilterPreset
import com.example.domain.model.VideoMaskPreset
import com.example.domain.model.VideoProject
import com.example.domain.model.VoiceEffectType
import com.example.domain.repository.PreferencesRepository
import com.example.domain.repository.ProjectRepository
import com.example.engine.audio.AudioExtractor
import com.example.engine.audio.AudioTrackMixer
import com.example.engine.audio.SoundEffectGenerator
import com.example.engine.audio.SoundEffectPreset
import com.example.engine.audio.VoiceoverRecorder
import com.example.engine.video.TimelinePlaybackEngine
import com.example.engine.video.VideoReverser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EditorToolTab(val label: String) {
    EDIT("Edit"),
    AUDIO("Audio"),
    TEXT("Text"),
    STICKERS("Stickers"),
    OVERLAY("Overlay"),
    FILTERS("Filters"),
    EFFECTS("Effects"),
    TRANSITIONS("Transitions"),
    MASK("Mask"),
    CANVAS("Canvas"),
    ADJUST("Adjust")
}

enum class TimelineTrackType {
    VIDEO, TEXT, OVERLAY, AUDIO
}

enum class ActiveLayerTarget {
    NONE, VIDEO_CLIP, AUDIO_CLIP, TEXT_LAYER, STICKER_LAYER, IMAGE_OVERLAY, EFFECT, FILTER, MASK, TRANSITION
}

data class EditorUiState(
    val project: VideoProject? = null,
    val timeline: TimelineProjectData = TimelineProjectData(),
    val mediaAssets: List<MediaAsset> = emptyList(),
    val filmstrips: Map<String, List<String>> = emptyMap(),
    val selectedTool: EditorToolTab = EditorToolTab.EDIT,
    val activePopupTool: EditorToolTab? = null,
    val selectedTrack: TimelineTrackType = TimelineTrackType.VIDEO,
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
    val isMaskPresetEditMode: Boolean = false,
    val isPlaying: Boolean = false,
    val playheadMillis: Long = 0L,
    val totalDurationMillis: Long = 0L,
    val timelineZoom: Float = 1.0f,
    val snappingEnabled: Boolean = true,
    val autoSaveEnabled: Boolean = true,
    val isFullscreen: Boolean = false,
    val isRecordingVoiceover: Boolean = false,
    val voiceoverElapsedMs: Long = 0L,
    val isProcessingClip: Boolean = false,
    val processingMessage: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isSaving: Boolean = false,
    val lastSavedMillis: Long = 0L,
    val isLoading: Boolean = true,
    val isChromaColorPickerActive: Boolean = false
) {
    val selectedVideoClip: VideoClipItem?
        get() {
            val explicit = selectedVideoClipId?.let { id -> timeline.videoClips.firstOrNull { it.id == id } }
            if (explicit != null) return explicit
            val offsets = timeline.clipStartOffsets()
            return offsets.firstOrNull { (clip, start) ->
                playheadMillis >= start && playheadMillis <= start + clip.effectiveDurationMs
            }?.first ?: timeline.videoClips.firstOrNull()
        }

    val selectedEffectLayer: EffectSettings?
        get() = selectedEffectLayerId?.let { id ->
            selectedVideoClip?.effectiveEffects?.firstOrNull { it.id == id }
        }

    val selectedFilterLayer: FilterSettings?
        get() = selectedFilterLayerId?.let { id ->
            selectedVideoClip?.effectiveFilters?.firstOrNull { it.id == id }
        }

    val selectedMaskLayer: MaskSettings?
        get() = selectedMaskLayerId?.let { id ->
            selectedVideoClip?.effectiveMasks?.firstOrNull { it.id == id }
        }

    val selectedAudioClip: AudioClipItem?
        get() = timeline.audioClips.firstOrNull { it.id == selectedAudioClipId }

    val selectedTextLayer: TextOverlayItem?
        get() = timeline.textLayers.firstOrNull { it.id == selectedTextId }

    val selectedStickerLayer: StickerOverlayItem?
        get() = timeline.stickerLayers.firstOrNull { it.id == selectedStickerId }

    val selectedImageOverlay: ImageOverlayItem?
        get() = timeline.imageOverlays.firstOrNull { it.id == selectedImageOverlayId }
}

private fun EditorUiState.selectionState(): TimelineSelectionState = TimelineSelectionState(
    activeTarget = activeTarget,
    selectedVideoClipId = selectedVideoClipId,
    selectedAudioClipId = selectedAudioClipId,
    selectedTextId = selectedTextId,
    selectedStickerId = selectedStickerId,
    selectedImageOverlayId = selectedImageOverlayId,
    selectedEffectLayerId = selectedEffectLayerId,
    selectedFilterLayerId = selectedFilterLayerId,
    selectedMaskLayerId = selectedMaskLayerId,
    isEffectPresetEditMode = isEffectPresetEditMode,
    isFilterPresetEditMode = isFilterPresetEditMode,
    isMaskPresetEditMode = isMaskPresetEditMode
)

private fun EditorUiState.withSelection(sel: TimelineSelectionState): EditorUiState = copy(
    activeTarget = sel.activeTarget,
    selectedVideoClipId = sel.selectedVideoClipId,
    selectedAudioClipId = sel.selectedAudioClipId,
    selectedTextId = sel.selectedTextId,
    selectedStickerId = sel.selectedStickerId,
    selectedImageOverlayId = sel.selectedImageOverlayId,
    selectedEffectLayerId = sel.selectedEffectLayerId,
    selectedFilterLayerId = sel.selectedFilterLayerId,
    selectedMaskLayerId = sel.selectedMaskLayerId,
    isEffectPresetEditMode = sel.isEffectPresetEditMode,
    isFilterPresetEditMode = sel.isFilterPresetEditMode,
    isMaskPresetEditMode = sel.isMaskPresetEditMode
)

sealed interface EditorEvent {
    data class ShowMessage(val message: String) : EditorEvent
}

class EditorViewModel(
    private val appContext: Context,
    private val projectId: String,
    private val projectRepository: ProjectRepository,
    private val preferencesRepository: PreferencesRepository,
    private val mediaStorageManager: MediaStorageManager,
    private val soundEffectGenerator: SoundEffectGenerator
) : ViewModel() {

    val playbackEngine = TimelinePlaybackEngine(appContext, viewModelScope)
    private val audioMixer = AudioTrackMixer(appContext)
    private val voiceoverRecorder = VoiceoverRecorder(appContext)

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<EditorEvent>()
    val events: SharedFlow<EditorEvent> = _events.asSharedFlow()

    private val undoStack = ArrayDeque<TimelineProjectData>()
    private val redoStack = ArrayDeque<TimelineProjectData>()
    private var autoSaveJob: Job? = null
    private var voiceoverTimerJob: Job? = null
    private var filmstripJob: Job? = null
    private val filmstripCacheKeys = mutableMapOf<String, String>()
    private var loadedInitial = false
    private var lastPersistedTimelineJson: String? = null

    init {
        viewModelScope.launch {
            preferencesRepository.userPreferences.collect { prefs ->
                _uiState.update {
                    it.copy(
                        snappingEnabled = prefs.timelineSnappingEnabled,
                        autoSaveEnabled = prefs.autoSaveEnabled
                    )
                }
            }
        }

        viewModelScope.launch {
            projectRepository.observeProject(projectId).collect { project ->
                if (project != null) {
                    val parsed = TimelineProjectData.fromJson(project.timelineJson)
                    val isOwnEcho = project.timelineJson == lastPersistedTimelineJson
                    val currentTimeline = _uiState.value.timeline
                    val shouldAdoptTimeline = !loadedInitial ||
                        (!isOwnEcho && (parsed.videoClips != currentTimeline.videoClips ||
                            parsed.audioClips != currentTimeline.audioClips))

                    if (shouldAdoptTimeline) {
                        loadedInitial = true
                        val resolvedCanvas = if (parsed.canvas.aspectRatio != project.aspectRatio && parsed.videoClips.isEmpty()) {
                            parsed.canvas.copy(aspectRatio = project.aspectRatio)
                        } else parsed.canvas
                        val timeline = parsed.copy(canvas = resolvedCanvas)
                        _uiState.update { state ->
                            val initialSelection = if (state.activeTarget == ActiveLayerTarget.NONE && state.selectedVideoClipId == null) {
                                TimelineSelectionReducer.selectVideoClip(timeline.videoClips.firstOrNull()?.id)
                            } else {
                                TimelineSelectionReducer.reconcile(state.selectionState(), timeline)
                            }
                            state.copy(
                                project = project,
                                timeline = timeline,
                                totalDurationMillis = timeline.totalDurationMillis(),
                                isLoading = false
                            ).withSelection(initialSelection)
                        }
                        playbackEngine.syncTimeline(timeline)
                        loadFilmstripsForClips(timeline.videoClips)
                    } else {
                        _uiState.update { it.copy(project = project, isLoading = false) }
                    }
                } else {
                    _uiState.update { it.copy(project = null, isLoading = false) }
                }
            }
        }

        viewModelScope.launch {
            projectRepository.observeMediaAssets(projectId).collect { assets ->
                _uiState.update { it.copy(mediaAssets = assets) }
            }
        }

        viewModelScope.launch {
            playbackEngine.isPlaying.collect { playing ->
                _uiState.update { it.copy(isPlaying = playing) }
                audioMixer.syncClips(
                    clips = _uiState.value.timeline.audioClips,
                    playheadMs = _uiState.value.playheadMillis,
                    isPlaying = playing
                )
            }
        }

        viewModelScope.launch {
            playbackEngine.playheadMs.collect { posMs ->
                _uiState.update { it.copy(playheadMillis = posMs) }
                audioMixer.syncClips(
                    clips = _uiState.value.timeline.audioClips,
                    playheadMs = posMs,
                    isPlaying = _uiState.value.isPlaying
                )
            }
        }

        viewModelScope.launch {
            playbackEngine.playerError.collect { err ->
                if (!err.isNullOrBlank()) {
                    _events.emit(EditorEvent.ShowMessage("Playback error: $err"))
                }
            }
        }
    }

    private fun loadFilmstripsForClips(clips: List<VideoClipItem>) {
        val activeIds = clips.mapTo(mutableSetOf()) { it.id }
        filmstripCacheKeys.keys.retainAll(activeIds)

        val pending = clips.mapNotNull { clip ->
            if (clip.mediaType != MediaType.VIDEO || clip.sourceUri.isBlank()) return@mapNotNull null
            val targetFrames = (clip.effectiveDurationMs / 1500L).toInt().coerceIn(6, 24)
            val cacheKey = "${clip.sourceUri}|${clip.trimStartMs}|${clip.trimEndMs}|$targetFrames"
            val hasFrames = _uiState.value.filmstrips.containsKey(clip.id)
            if (filmstripCacheKeys[clip.id] == cacheKey && hasFrames) {
                null
            } else {
                Triple(clip, targetFrames, cacheKey)
            }
        }
        if (pending.isEmpty()) return
        val hasExisting = _uiState.value.filmstrips.isNotEmpty()
        filmstripJob?.cancel()
        filmstripJob = viewModelScope.launch {
            // Give ExoPlayer time to acquire its decoder and render frame 0 on initial load
            delay(if (hasExisting) 250L else 700L)
            for ((clip, targetFrames, cacheKey) in pending) {
                if (filmstripCacheKeys[clip.id] == cacheKey && _uiState.value.filmstrips.containsKey(clip.id)) {
                    continue
                }
                if (!mediaStorageManager.isUriReadable(clip.sourceUri)) continue
                val frames = runCatching {
                    mediaStorageManager.extractClipFilmstrip(
                        sourceUri = clip.sourceUri,
                        trimStartMs = clip.trimStartMs,
                        trimEndMs = clip.trimEndMs,
                        frameCount = targetFrames
                    )
                }.getOrDefault(emptyList())
                if (frames.isNotEmpty()) {
                    filmstripCacheKeys[clip.id] = cacheKey
                    _uiState.update { state ->
                        state.copy(filmstrips = state.filmstrips + (clip.id to frames))
                    }
                }
            }
        }
    }

    fun selectTool(tool: EditorToolTab, openPopup: Boolean = tool != EditorToolTab.EDIT) {
        if (tool != EditorToolTab.EDIT) {
            playbackEngine.setChromaPreviewBypass(false)
        }
        _uiState.update { state ->
            val nextSelection = TimelineSelectionReducer.forTool(
                current = state.selectionState(),
                tool = tool,
                timeline = state.timeline,
                playheadMs = state.playheadMillis,
                preserveLayerSelection = false
            )
            state.copy(
                selectedTool = tool,
                activePopupTool = if (openPopup) tool else null,
                isChromaColorPickerActive = if (tool == EditorToolTab.EDIT) state.isChromaColorPickerActive else false
            ).withSelection(nextSelection)
        }
    }

    fun openFeaturePopup(tool: EditorToolTab) {
        if (tool != EditorToolTab.EDIT) {
            playbackEngine.setChromaPreviewBypass(false)
        }
        _uiState.update { state ->
            val nextSelection = TimelineSelectionReducer.forTool(
                current = state.selectionState(),
                tool = tool,
                timeline = state.timeline,
                playheadMs = state.playheadMillis,
                preserveLayerSelection = true
            )
            state.copy(
                selectedTool = tool,
                activePopupTool = tool,
                isChromaColorPickerActive = if (tool == EditorToolTab.EDIT) state.isChromaColorPickerActive else false
            ).withSelection(nextSelection)
        }
    }

    fun closeFeaturePopup() {
        _uiState.update { it.copy(activePopupTool = null) }
    }

    fun clearSelection() {
        playbackEngine.setChromaPreviewBypass(false)
        _uiState.update {
            it.copy(isChromaColorPickerActive = false)
                .withSelection(TimelineSelectionReducer.clear())
        }
    }

    fun selectVideoClip(clipId: String) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (state.activePopupTool == null) EditorToolTab.EDIT else state.selectedTool,
                selectedTrack = TimelineTrackType.VIDEO
            ).withSelection(TimelineSelectionReducer.selectVideoClip(clipId))
        }
    }

    fun selectTransitionForClip(clipId: String) {
        _uiState.update {
            it.copy(
                selectedTool = EditorToolTab.TRANSITIONS,
                activePopupTool = EditorToolTab.TRANSITIONS,
                selectedTrack = TimelineTrackType.VIDEO
            ).withSelection(TimelineSelectionReducer.selectTransitionForClip(clipId))
        }
    }

    fun selectEffectForClip(clipId: String, effectId: String? = null) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (state.activePopupTool == null) EditorToolTab.EFFECTS else state.selectedTool,
                selectedTrack = TimelineTrackType.VIDEO
            ).withSelection(TimelineSelectionReducer.selectEffectForClip(clipId, effectId, editPresetMode = effectId != null))
        }
    }

    fun selectFilterForClip(clipId: String, filterId: String? = null) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (state.activePopupTool == null) EditorToolTab.FILTERS else state.selectedTool,
                selectedTrack = TimelineTrackType.VIDEO
            ).withSelection(TimelineSelectionReducer.selectFilterForClip(clipId, filterId, editPresetMode = filterId != null))
        }
    }

    fun selectMaskForClip(clipId: String, maskId: String? = null) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (state.activePopupTool == null) EditorToolTab.MASK else state.selectedTool,
                selectedTrack = TimelineTrackType.VIDEO
            ).withSelection(TimelineSelectionReducer.selectMaskForClip(clipId, maskId, editPresetMode = maskId != null))
        }
    }

    fun selectAudioClip(clipId: String) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (state.activePopupTool == null) EditorToolTab.AUDIO else state.selectedTool,
                selectedTrack = TimelineTrackType.AUDIO
            ).withSelection(TimelineSelectionReducer.selectAudioClip(clipId))
        }
    }

    fun selectTextLayer(textId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (textId != null && state.activePopupTool == null) EditorToolTab.TEXT else state.selectedTool,
                selectedTrack = if (textId != null) TimelineTrackType.TEXT else state.selectedTrack
            ).withSelection(TimelineSelectionReducer.selectTextLayer(textId))
        }
    }

    fun selectStickerLayer(stickerId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (stickerId != null && state.activePopupTool == null) EditorToolTab.STICKERS else state.selectedTool,
                selectedTrack = if (stickerId != null) TimelineTrackType.OVERLAY else state.selectedTrack
            ).withSelection(TimelineSelectionReducer.selectStickerLayer(stickerId))
        }
    }

    fun selectImageOverlay(overlayId: String?) {
        _uiState.update { state ->
            state.copy(
                selectedTool = if (overlayId != null && state.activePopupTool == null) EditorToolTab.OVERLAY else state.selectedTool,
                selectedTrack = if (overlayId != null) TimelineTrackType.OVERLAY else state.selectedTrack
            ).withSelection(TimelineSelectionReducer.selectImageOverlay(overlayId))
        }
    }

    fun togglePlayPause() {
        playbackEngine.setChromaPreviewBypass(false)
        _uiState.update { it.copy(isChromaColorPickerActive = false) }
        playbackEngine.togglePlayPause()
    }

    fun seekTo(positionMs: Long) {
        val snapped = maybeSnap(positionMs)
        playbackEngine.seekTo(snapped)
    }

    fun stepFrame(forward: Boolean) = playbackEngine.stepFrame(forward)

    fun setTimelineZoom(zoom: Float) {
        _uiState.update { it.copy(timelineZoom = zoom.coerceIn(0.4f, 3.0f)) }
    }

    fun toggleSnappingQuick() {
        val next = !_uiState.value.snappingEnabled
        _uiState.update { it.copy(snappingEnabled = next) }
        viewModelScope.launch {
            preferencesRepository.setTimelineSnappingEnabled(next)
        }
    }

    fun toggleFullscreen() {
        _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun renameProject(newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            projectRepository.renameProject(projectId, clean)
            _events.emit(EditorEvent.ShowMessage("Renamed to \"$clean\""))
        }
    }

    fun captureUndoSnapshot() {
        undoStack.addLast(_uiState.value.timeline)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = _uiState.value.timeline
        redoStack.addLast(current)
        val previous = undoStack.removeLast()
        applyTimelineWithoutUndo(previous)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = _uiState.value.timeline
        undoStack.addLast(current)
        val next = redoStack.removeLast()
        applyTimelineWithoutUndo(next)
    }

    fun saveProjectNow() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            persistTimeline(_uiState.value.timeline)
            _events.emit(EditorEvent.ShowMessage("Project saved"))
        }
    }

    fun flushPendingSave() {
        val hadPendingAutoSave = autoSaveJob?.isActive == true
        autoSaveJob?.cancel()
        if (hadPendingAutoSave && loadedInitial) {
            val snapshot = _uiState.value.timeline
            viewModelScope.launch {
                runCatching { persistTimeline(snapshot) }
            }
        }
    }

    fun prepareForNavigationAway() {
        playbackEngine.pause()
        flushPendingSave()
    }

    fun moveAudioClipBy(audioId: String, deltaMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                audioClips = data.audioClips.map { clip ->
                    if (clip.id == audioId) {
                        val candidate = (clip.startTimeMs + deltaMs).coerceAtLeast(0L)
                        clip.copy(startTimeMs = maybeSnap(candidate))
                    } else clip
                }
            )
        }
    }

    fun reorderVideoClip(clipId: String, targetIndex: Int) {
        val currentClips = _uiState.value.timeline.videoClips
        val fromIndex = currentClips.indexOfFirst { it.id == clipId }
        if (fromIndex < 0 || currentClips.size <= 1) return
        val safeTarget = targetIndex.coerceIn(0, currentClips.lastIndex)
        if (fromIndex == safeTarget) return
        updateTimeline(recordUndo = true) { data ->
            val reordered = TimelineRangeGuards.reorderList(data.videoClips, fromIndex, safeTarget)
            data.copy(videoClips = reordered)
        }
        selectVideoClip(clipId)
        _events.tryEmit(EditorEvent.ShowMessage("Moved clip to position #${safeTarget + 1}"))
    }

    fun reorderAudioClipInLane(laneClipIds: List<String>, clipId: String, targetIndex: Int) {
        if (laneClipIds.size <= 1) return
        val idSet = laneClipIds.toSet()
        val laneClips = _uiState.value.timeline.audioClips
            .filter { it.id in idSet }
            .sortedBy { it.startTimeMs }
        val fromIndex = laneClips.indexOfFirst { it.id == clipId }
        if (fromIndex < 0 || laneClips.size <= 1) return
        val safeTarget = targetIndex.coerceIn(0, laneClips.lastIndex)
        if (fromIndex == safeTarget) return
        val reorderedLane = TimelineRangeGuards.reorderAudioLaneBySequence(
            laneClips = laneClips,
            fromId = clipId,
            toIndex = safeTarget
        ).associateBy { it.id }
        updateTimeline(recordUndo = true) { data ->
            data.copy(
                audioClips = data.audioClips.map { clip -> reorderedLane[clip.id] ?: clip }
                    .sortedBy { it.startTimeMs }
            )
        }
        selectAudioClip(clipId)
        _events.tryEmit(EditorEvent.ShowMessage("Moved audio to position #${safeTarget + 1}"))
    }

    fun resizeAudioDurationBy(audioId: String, deltaDurationMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                audioClips = data.audioClips.map { clip ->
                    if (clip.id == audioId) {
                        val nextDur = (clip.effectiveDurationMs + deltaDurationMs).coerceIn(300L, 120_000L)
                        clip.copy(targetDurationMs = nextDur)
                    } else clip
                }
            )
        }
    }

    fun setSelectedAudioDuration(durationMs: Long) {
        val clip = _uiState.value.selectedAudioClip ?: return
        updateTimeline { data ->
            data.copy(
                audioClips = data.audioClips.map {
                    if (it.id == clip.id) it.copy(targetDurationMs = durationMs.coerceIn(300L, 120_000L))
                    else it
                }
            )
        }
    }

    fun moveTextLayerBy(textId: String, deltaMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                textLayers = data.textLayers.map { item ->
                    if (item.id == textId) {
                        val candidate = (item.startTimeMs + deltaMs).coerceAtLeast(0L)
                        item.copy(startTimeMs = maybeSnap(candidate))
                    } else item
                }
            )
        }
    }

    fun resizeTextDurationBy(textId: String, deltaDurationMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                textLayers = data.textLayers.map { item ->
                    if (item.id == textId) {
                        item.copy(durationMs = (item.durationMs + deltaDurationMs).coerceIn(300L, 60_000L))
                    } else item
                }
            )
        }
    }

    fun moveStickerLayerBy(stickerId: String, deltaMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                stickerLayers = data.stickerLayers.map { item ->
                    if (item.id == stickerId) {
                        val candidate = (item.startTimeMs + deltaMs).coerceAtLeast(0L)
                        item.copy(startTimeMs = maybeSnap(candidate))
                    } else item
                }
            )
        }
    }

    fun resizeStickerDurationBy(stickerId: String, deltaDurationMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                stickerLayers = data.stickerLayers.map { item ->
                    if (item.id == stickerId) {
                        item.copy(durationMs = (item.durationMs + deltaDurationMs).coerceIn(300L, 60_000L))
                    } else item
                }
            )
        }
    }

    fun moveImageOverlayBy(overlayId: String, deltaMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                imageOverlays = data.imageOverlays.map { item ->
                    if (item.id == overlayId) {
                        val candidate = (item.startTimeMs + deltaMs).coerceAtLeast(0L)
                        item.copy(startTimeMs = maybeSnap(candidate))
                    } else item
                }
            )
        }
    }

    fun resizeImageOverlayDurationBy(overlayId: String, deltaDurationMs: Long) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                imageOverlays = data.imageOverlays.map { item ->
                    if (item.id == overlayId) {
                        item.copy(durationMs = (item.durationMs + deltaDurationMs).coerceIn(300L, 60_000L))
                    } else item
                }
            )
        }
    }

    fun moveEffectOffsetBy(clipId: String, deltaMs: Long, effectId: String? = null) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId && clip.effectiveEffects.isNotEmpty()) {
                        val list = clip.effectiveEffects
                        val targetId = effectId ?: _uiState.value.selectedEffectLayerId ?: list.first().id
                        val next = list.map { fx ->
                            if (fx.id == targetId) {
                                val bounds = TimelineRangeGuards.resolveEffectBounds(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    requestedStartMs = fx.startOffsetMs + deltaMs,
                                    requestedDurationMs = fx.durationMs
                                )
                                fx.copy(startOffsetMs = bounds.startMs, durationMs = bounds.durationMs)
                            } else fx
                        }
                        clip.withEffects(next)
                    } else clip
                }
            )
        }
    }

    fun resizeEffectDurationBy(clipId: String, deltaDurationMs: Long, effectId: String? = null) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId && clip.effectiveEffects.isNotEmpty()) {
                        val list = clip.effectiveEffects
                        val targetId = effectId ?: _uiState.value.selectedEffectLayerId ?: list.first().id
                        val next = list.map { fx ->
                            if (fx.id == targetId) {
                                val bounds = TimelineRangeGuards.resolveEffectBounds(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    requestedStartMs = fx.startOffsetMs,
                                    requestedDurationMs = fx.durationMs + deltaDurationMs
                                )
                                fx.copy(startOffsetMs = bounds.startMs, durationMs = bounds.durationMs)
                            } else fx
                        }
                        clip.withEffects(next)
                    } else clip
                }
            )
        }
    }

    fun moveFilterOffsetBy(clipId: String, deltaMs: Long, filterId: String? = null) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId && clip.effectiveFilters.isNotEmpty()) {
                        val list = clip.effectiveFilters
                        val targetId = filterId ?: _uiState.value.selectedFilterLayerId ?: list.first().id
                        val next = list.map { flt ->
                            if (flt.id == targetId) {
                                val (curStart, curDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = flt.startOffsetMs,
                                    durationMs = flt.durationMs
                                )
                                val (newStart, newDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = curStart + deltaMs,
                                    durationMs = curDur
                                )
                                flt.copy(startOffsetMs = newStart, durationMs = newDur)
                            } else flt
                        }
                        clip.withFilters(next)
                    } else clip
                }
            )
        }
    }

    fun resizeFilterDurationBy(clipId: String, deltaDurationMs: Long, filterId: String? = null) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId && clip.effectiveFilters.isNotEmpty()) {
                        val list = clip.effectiveFilters
                        val targetId = filterId ?: _uiState.value.selectedFilterLayerId ?: list.first().id
                        val next = list.map { flt ->
                            if (flt.id == targetId) {
                                val (curStart, curDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = flt.startOffsetMs,
                                    durationMs = flt.durationMs
                                )
                                val (newStart, newDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = curStart,
                                    durationMs = (curDur + deltaDurationMs).coerceAtLeast(300L)
                                )
                                flt.copy(startOffsetMs = newStart, durationMs = newDur)
                            } else flt
                        }
                        clip.withFilters(next)
                    } else clip
                }
            )
        }
    }

    fun moveMaskOffsetBy(clipId: String, deltaMs: Long, maskId: String? = null) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId && clip.effectiveMasks.isNotEmpty()) {
                        val list = clip.effectiveMasks
                        val targetId = maskId ?: _uiState.value.selectedMaskLayerId ?: list.first().id
                        val next = list.map { msk ->
                            if (msk.id == targetId) {
                                val (curStart, curDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = msk.startOffsetMs,
                                    durationMs = msk.durationMs
                                )
                                val (newStart, newDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = curStart + deltaMs,
                                    durationMs = curDur
                                )
                                msk.copy(startOffsetMs = newStart, durationMs = newDur)
                            } else msk
                        }
                        clip.withMasks(next)
                    } else clip
                }
            )
        }
    }

    fun resizeMaskDurationBy(clipId: String, deltaDurationMs: Long, maskId: String? = null) {
        updateTimeline(recordUndo = false) { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId && clip.effectiveMasks.isNotEmpty()) {
                        val list = clip.effectiveMasks
                        val targetId = maskId ?: _uiState.value.selectedMaskLayerId ?: list.first().id
                        val next = list.map { msk ->
                            if (msk.id == targetId) {
                                val (curStart, curDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = msk.startOffsetMs,
                                    durationMs = msk.durationMs
                                )
                                val (newStart, newDur) = TimelineRangeGuards.resolveLayerSpan(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    startOffsetMs = curStart,
                                    durationMs = (curDur + deltaDurationMs).coerceAtLeast(300L)
                                )
                                msk.copy(startOffsetMs = newStart, durationMs = newDur)
                            } else msk
                        }
                        clip.withMasks(next)
                    } else clip
                }
            )
        }
    }

    private fun resolveNewLayerBoundsAtPlayhead(clip: VideoClipItem): Pair<Long, Long> {
        val clipStart = _uiState.value.timeline.clipStartOffsets()
            .firstOrNull { it.first.id == clip.id }?.second ?: 0L
        val clipDur = clip.effectiveDurationMs.coerceAtLeast(300L)
        val playhead = _uiState.value.playheadMillis
        val maxStart = (clipDur - 300L).coerceAtLeast(0L)
        val rawLocalStart = if (playhead in clipStart..(clipStart + clipDur)) {
            (playhead - clipStart).coerceIn(0L, maxStart)
        } else {
            0L
        }
        val remainingDur = (clipDur - rawLocalStart).coerceAtLeast(300L)
        val defaultDur = minOf(3000L, remainingDur)
        return TimelineRangeGuards.resolveLayerSpan(
            clipDurationMs = clipDur,
            startOffsetMs = rawLocalStart,
            durationMs = defaultDur
        )
    }

    private fun updateTimeline(
        recordUndo: Boolean = true,
        transform: (TimelineProjectData) -> TimelineProjectData
    ) {
        val old = _uiState.value.timeline
        val updated = transform(old)
        if (updated == old) return
        if (recordUndo) {
            undoStack.addLast(old)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        applyTimelineWithoutUndo(updated)
    }

    private fun applyTimelineWithoutUndo(updated: TimelineProjectData) {
        val total = updated.totalDurationMillis()
        _uiState.update { state ->
            val reconciled = TimelineSelectionReducer.reconcile(state.selectionState(), updated)
            state.copy(
                timeline = updated,
                totalDurationMillis = total,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            ).withSelection(reconciled)
        }
        playbackEngine.syncTimeline(updated)
        audioMixer.syncClips(updated.audioClips, _uiState.value.playheadMillis, _uiState.value.isPlaying)
        loadFilmstripsForClips(updated.videoClips)

        if (_uiState.value.autoSaveEnabled) {
            autoSaveJob?.cancel()
            autoSaveJob = viewModelScope.launch {
                delay(450L)
                persistTimeline(updated)
            }
        }
    }

    private suspend fun persistTimeline(timeline: TimelineProjectData) {
        val project = projectRepository.getProject(projectId) ?: return
        _uiState.update { it.copy(isSaving = true) }
        val firstThumb = timeline.videoClips.firstOrNull { !it.thumbnailPath.isNullOrBlank() }?.thumbnailPath
            ?: project.thumbnailPath
        val serialized = TimelineProjectData.toJson(timeline)
        lastPersistedTimelineJson = serialized
        projectRepository.updateProject(
            project.copy(
                durationMillis = timeline.totalDurationMillis(),
                aspectRatio = timeline.canvas.aspectRatio,
                clipCount = timeline.videoClips.size + timeline.audioClips.size,
                thumbnailPath = firstThumb,
                timelineJson = serialized
            )
        )
        _uiState.update { it.copy(isSaving = false, lastSavedMillis = System.currentTimeMillis()) }
    }

    private fun maybeSnap(positionMs: Long): Long {
        if (!_uiState.value.snappingEnabled) return positionMs
        val thresholdMs = 180L
        val anchors = buildList {
            add(0L)
            _uiState.value.timeline.clipStartOffsets().forEach { (c, start) ->
                add(start)
                add(start + c.effectiveDurationMs)
            }
            _uiState.value.timeline.textLayers.forEach {
                add(it.startTimeMs)
                add(it.startTimeMs + it.durationMs)
            }
            _uiState.value.timeline.audioClips.forEach {
                add(it.startTimeMs)
                add(it.startTimeMs + it.effectiveDurationMs)
            }
        }
        return anchors.minByOrNull { kotlin.math.abs(it - positionMs) }
            ?.takeIf { kotlin.math.abs(it - positionMs) <= thresholdMs }
            ?: positionMs
    }

    // ---------- BASIC VIDEO EDITING ----------

    fun trimSelectedClip(trimStartMs: Long, trimEndMs: Long) {
        val clip = _uiState.value.selectedVideoClip ?: return
        val safeStart = trimStartMs.coerceIn(0L, (clip.originalDurationMs - 200L).coerceAtLeast(0L))
        val safeEnd = trimEndMs.coerceIn(safeStart + 200L, clip.originalDurationMs.coerceAtLeast(200L))
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map {
                    if (it.id == clip.id) {
                        it.copy(
                            trimStartMs = safeStart,
                            trimEndMs = safeEnd,
                            reversedFilePath = null,
                            isReversed = false
                        )
                    } else it
                }
            )
        }
    }

    fun splitClipAtPlayhead() {
        val playhead = _uiState.value.playheadMillis
        val offsets = _uiState.value.timeline.clipStartOffsets()
        val target = offsets.firstOrNull { (clip, start) ->
            playhead > start + 250L && playhead < start + clip.effectiveDurationMs - 250L
        } ?: run {
            viewModelScope.launch {
                _events.emit(EditorEvent.ShowMessage("Move playhead inside a clip to split"))
            }
            return
        }

        val (clip, startOffset) = target
        val localMs = playhead - startOffset
        val sourceSplitMs = if (clip.mediaType == MediaType.IMAGE || clip.isFrozen) {
            (clip.trimStartMs + localMs).coerceIn(clip.trimStartMs, maxOf(clip.trimStartMs, clip.trimEndMs))
        } else {
            TimelineRangeGuards.resolveSourceSplitPoint(
                trimStartMs = clip.trimStartMs,
                trimEndMs = clip.trimEndMs,
                localOffsetMs = localMs,
                speed = clip.speed,
                minSegmentMs = 200L
            ) ?: run {
                viewModelScope.launch {
                    _events.emit(EditorEvent.ShowMessage("Clip is too short to split"))
                }
                return
            }
        }

        // Keep the cut seam clean: clear transitionOut on the first half and keep the original
        // outgoing transition on the second half. Split all timed Filter / Mask / Effect layers across the cut.
        val clipDur = clip.effectiveDurationMs
        val splitFiltersFirst = clip.effectiveFilters.mapNotNull { flt ->
            if (flt.durationMs <= 0L) flt
            else {
                val (s, d) = TimelineRangeGuards.resolveLayerSpan(clipDur, flt.startOffsetMs, flt.durationMs)
                val e = s + d
                when {
                    s >= localMs -> null
                    e <= localMs -> flt.copy(startOffsetMs = s, durationMs = d)
                    else -> flt.copy(startOffsetMs = s, durationMs = (localMs - s).coerceAtLeast(300L))
                }
            }
        }
        val splitFiltersSecond = clip.effectiveFilters.mapNotNull { flt ->
            if (flt.durationMs <= 0L) flt.copy(id = IdGenerator.newId())
            else {
                val (s, d) = TimelineRangeGuards.resolveLayerSpan(clipDur, flt.startOffsetMs, flt.durationMs)
                val e = s + d
                when {
                    e <= localMs -> null
                    s >= localMs -> flt.copy(id = IdGenerator.newId(), startOffsetMs = (s - localMs).coerceAtLeast(0L), durationMs = d)
                    else -> flt.copy(id = IdGenerator.newId(), startOffsetMs = 0L, durationMs = (e - localMs).coerceAtLeast(300L))
                }
            }
        }
        val splitMasksFirst = clip.effectiveMasks.mapNotNull { msk ->
            if (msk.durationMs <= 0L) msk
            else {
                val (s, d) = TimelineRangeGuards.resolveLayerSpan(clipDur, msk.startOffsetMs, msk.durationMs)
                val e = s + d
                when {
                    s >= localMs -> null
                    e <= localMs -> msk.copy(startOffsetMs = s, durationMs = d)
                    else -> msk.copy(startOffsetMs = s, durationMs = (localMs - s).coerceAtLeast(300L))
                }
            }
        }
        val splitMasksSecond = clip.effectiveMasks.mapNotNull { msk ->
            if (msk.durationMs <= 0L) msk.copy(id = IdGenerator.newId())
            else {
                val (s, d) = TimelineRangeGuards.resolveLayerSpan(clipDur, msk.startOffsetMs, msk.durationMs)
                val e = s + d
                when {
                    e <= localMs -> null
                    s >= localMs -> msk.copy(id = IdGenerator.newId(), startOffsetMs = (s - localMs).coerceAtLeast(0L), durationMs = d)
                    else -> msk.copy(id = IdGenerator.newId(), startOffsetMs = 0L, durationMs = (e - localMs).coerceAtLeast(300L))
                }
            }
        }
        val splitEffectsFirst = clip.effectiveEffects.mapNotNull { fx ->
            val s = fx.startOffsetMs
            val e = s + fx.durationMs
            when {
                s >= localMs -> null
                e <= localMs -> fx
                else -> fx.copy(durationMs = (localMs - s).coerceAtLeast(300L))
            }
        }
        val splitEffectsSecond = clip.effectiveEffects.mapNotNull { fx ->
            val s = fx.startOffsetMs
            val e = s + fx.durationMs
            when {
                e <= localMs -> null
                s >= localMs -> fx.copy(id = IdGenerator.newId(), startOffsetMs = (s - localMs).coerceAtLeast(0L))
                else -> fx.copy(id = IdGenerator.newId(), startOffsetMs = 0L, durationMs = (e - localMs).coerceAtLeast(300L))
            }
        }

        val firstPart = (if (clip.isFrozen) {
            clip.copy(
                freezeDurationMs = localMs.coerceAtLeast(300L),
                transitionOut = TransitionSettings()
            )
        } else {
            clip.copy(
                trimEndMs = sourceSplitMs,
                transitionOut = TransitionSettings(),
                isReversed = false,
                reversedFilePath = null
            )
        }).withFilters(splitFiltersFirst).withMasks(splitMasksFirst).withEffects(splitEffectsFirst)

        val secondPart = (if (clip.isFrozen) {
            clip.copy(
                id = IdGenerator.newId(),
                freezeDurationMs = (clip.freezeDurationMs - localMs).coerceAtLeast(300L)
            )
        } else {
            clip.copy(
                id = IdGenerator.newId(),
                trimStartMs = sourceSplitMs,
                isReversed = false,
                reversedFilePath = null
            )
        }).withFilters(splitFiltersSecond).withMasks(splitMasksSecond).withEffects(splitEffectsSecond)

        updateTimeline { data ->
            val idx = data.videoClips.indexOfFirst { it.id == clip.id }
            if (idx < 0) return@updateTimeline data
            val mutable = data.videoClips.toMutableList()
            mutable[idx] = firstPart
            mutable.add(idx + 1, secondPart)
            data.copy(videoClips = mutable)
        }
    }

    fun mergeSelectedWithNext() {
        val clip = _uiState.value.selectedVideoClip ?: return
        val list = _uiState.value.timeline.videoClips
        val idx = list.indexOfFirst { it.id == clip.id }
        if (idx < 0 || idx >= list.lastIndex) {
            viewModelScope.launch { _events.emit(EditorEvent.ShowMessage("Select a clip before another clip to merge")) }
            return
        }
        val next = list[idx + 1]
        if (clip.sourceUri == next.sourceUri && clip.mediaType == MediaType.VIDEO && !clip.isFrozen && !next.isFrozen) {
            val merged = clip.copy(
                trimStartMs = minOf(clip.trimStartMs, next.trimStartMs),
                trimEndMs = maxOf(clip.trimEndMs, next.trimEndMs),
                transitionOut = next.transitionOut
            )
            updateTimeline { data ->
                val mutable = data.videoClips.toMutableList()
                mutable[idx] = merged
                mutable.removeAt(idx + 1)
                data.copy(videoClips = mutable)
            }
            viewModelScope.launch { _events.emit(EditorEvent.ShowMessage("Clips merged seamlessly")) }
        } else {
            // Sequential join: remove transition seam between adjacent clips
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.mapIndexed { i, item ->
                        if (i == idx) item.copy(transitionOut = item.transitionOut.copy(preset = TransitionPreset.NONE))
                        else item
                    }
                )
            }
            viewModelScope.launch { _events.emit(EditorEvent.ShowMessage("Joined clips cleanly in sequence")) }
        }
    }

    fun duplicateSelectedVideoClip() {
        val clip = _uiState.value.selectedVideoClip ?: return
        val copy = clip.copy(id = IdGenerator.newId())
        updateTimeline { data ->
            val idx = data.videoClips.indexOfFirst { it.id == clip.id }
            val mutable = data.videoClips.toMutableList()
            mutable.add((idx + 1).coerceAtMost(mutable.size), copy)
            data.copy(videoClips = mutable)
        }
        selectVideoClip(copy.id)
    }

    fun deleteVideoClip(clipId: String) {
        updateTimeline { data ->
            data.copy(videoClips = data.videoClips.filterNot { it.id == clipId })
        }
        val remainingFirstId = _uiState.value.timeline.videoClips.firstOrNull()?.id
        _uiState.update {
            it.withSelection(TimelineSelectionReducer.selectVideoClip(remainingFirstId))
        }
    }

    fun deleteSelectedVideoClip() {
        val clip = _uiState.value.selectedVideoClip ?: return
        deleteVideoClip(clip.id)
    }

    fun moveSelectedVideoClip(delta: Int) {
        val clip = _uiState.value.selectedVideoClip ?: return
        updateTimeline { data ->
            val mutable = data.videoClips.toMutableList()
            val idx = mutable.indexOfFirst { it.id == clip.id }
            val targetIdx = (idx + delta).coerceIn(0, mutable.lastIndex)
            if (idx >= 0 && idx != targetIdx) {
                val item = mutable.removeAt(idx)
                mutable.add(targetIdx, item)
            }
            data.copy(videoClips = mutable)
        }
    }

    fun freezeFrameAtPlayhead(capturedPreviewBitmap: Bitmap? = null) {
        val clip = _uiState.value.selectedVideoClip ?: return
        if (clip.isFrozen) {
            runCatching { capturedPreviewBitmap?.recycle() }
            val restoredName = clip.displayName.removeSuffix(" (Freeze)").ifBlank { clip.displayName }
            updateTimeline(recordUndo = true) { data ->
                data.copy(
                    videoClips = data.videoClips.map { item ->
                        if (item.id == clip.id) {
                            item.copy(
                                displayName = restoredName,
                                isFrozen = false
                            )
                        } else item
                    }
                )
            }
            _events.tryEmit(EditorEvent.ShowMessage("Clip unfrozen"))
            return
        }

        val offsets = _uiState.value.timeline.clipStartOffsets()
        val clipStart = offsets.firstOrNull { it.first.id == clip.id }?.second ?: 0L
        val clipDur = clip.effectiveDurationMs.coerceAtLeast(200L)
        val localMs = (_uiState.value.playheadMillis - clipStart).coerceIn(0L, clipDur)
        val sourceTsMs = if (clip.mediaType == MediaType.VIDEO) {
            (clip.trimStartMs + (localMs * clip.speed).toLong())
                .coerceIn(clip.trimStartMs, maxOf(clip.trimStartMs, clip.trimEndMs))
        } else 0L
        val filmstripFallback = _uiState.value.filmstrips[clip.id]
            ?.takeIf { it.isNotEmpty() }
            ?.let { strip ->
                val ratio = (localMs.toFloat() / clipDur.toFloat()).coerceIn(0f, 1f)
                val idx = (ratio * (strip.size - 1)).toInt().coerceIn(0, strip.lastIndex)
                strip[idx]
            }
            ?.takeIf { java.io.File(it).let { f -> f.exists() && f.length() > 128L } }

        viewModelScope.launch {
            playbackEngine.pause()
            _uiState.update { it.copy(isProcessingClip = true, processingMessage = "Freezing clip...") }
            val targetName = "freeze_${clip.id}_${System.currentTimeMillis()}"
            val capturedPath = if (capturedPreviewBitmap != null) {
                try {
                    VideoReverser.saveSoftwareFrameFile(
                        context = appContext,
                        bitmap = capturedPreviewBitmap,
                        targetName = targetName
                    )
                } finally {
                    runCatching { capturedPreviewBitmap.recycle() }
                }
            } else null

            val framePath = capturedPath
                ?: if (clip.mediaType == MediaType.VIDEO) {
                    VideoReverser.extractFrameFile(
                        context = appContext,
                        sourceUri = clip.sourceUri,
                        timestampMs = sourceTsMs,
                        targetName = targetName
                    )
                } else {
                    null
                }
                ?: filmstripFallback
                ?: clip.thumbnailPath
            _uiState.update { it.copy(isProcessingClip = false, processingMessage = null) }

            val frozenName = if (clip.displayName.endsWith(" (Freeze)")) {
                clip.displayName
            } else {
                "${clip.displayName} (Freeze)"
            }
            val frozen = clip.copy(
                displayName = frozenName,
                thumbnailPath = framePath,
                isFrozen = true,
                isReversed = false,
                reversedFilePath = null,
                freezeDurationMs = clip.effectiveDurationMs.coerceIn(300L, 120_000L)
            )
            updateTimeline(recordUndo = true) { data ->
                data.copy(
                    videoClips = data.videoClips.map { item ->
                        if (item.id == clip.id) frozen else item
                    }
                )
            }
            selectVideoClip(frozen.id)
            _events.tryEmit(EditorEvent.ShowMessage("Clip frozen in place"))
        }
    }

    fun updateSelectedVideoClip(transform: (VideoClipItem) -> VideoClipItem) {
        val clip = _uiState.value.selectedVideoClip ?: return
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { if (it.id == clip.id) transform(it) else it }
            )
        }
    }

    fun setClipSpeed(speed: Float) = updateSelectedVideoClip { it.copy(speed = speed.coerceIn(0.25f, 4f)) }

    fun toggleClipReverse() {
        val clip = _uiState.value.selectedVideoClip ?: return
        if (clip.mediaType != MediaType.VIDEO || clip.isFrozen) {
            viewModelScope.launch {
                _events.emit(EditorEvent.ShowMessage("Reverse applies to video clips only"))
            }
            return
        }
        if (clip.isReversed) {
            updateSelectedVideoClip { it.copy(isReversed = false) }
            return
        }

        val existingRev = clip.reversedFilePath?.let { java.io.File(it) }?.takeIf { it.exists() && it.length() > 512L }
        if (existingRev != null) {
            updateSelectedVideoClip { it.copy(isReversed = true) }
            return
        }

        viewModelScope.launch {
            playbackEngine.pause()
            _uiState.update { it.copy(isProcessingClip = true, processingMessage = "Reversing clip...") }
            val reversedFile = VideoReverser.reverseClipSegment(appContext, clip)
            _uiState.update { it.copy(isProcessingClip = false, processingMessage = null) }
            if (reversedFile != null) {
                updateTimeline { data ->
                    data.copy(
                        videoClips = data.videoClips.map { item ->
                            if (item.id == clip.id) {
                                item.copy(isReversed = true, reversedFilePath = reversedFile.absolutePath)
                            } else item
                        }
                    )
                }
                _events.emit(EditorEvent.ShowMessage("Video clip reversed"))
            } else {
                _events.emit(EditorEvent.ShowMessage("Could not reverse this video clip"))
            }
        }
    }

    fun rotateClip90() = updateSelectedVideoClip { it.copy(rotationDegrees = (it.rotationDegrees + 90f) % 360f) }
    fun flipClipHorizontal() = updateSelectedVideoClip { it.copy(flipHorizontal = !it.flipHorizontal) }
    fun flipClipVertical() = updateSelectedVideoClip { it.copy(flipVertical = !it.flipVertical) }
    fun setClipCrop(crop: CropRectData) = updateSelectedVideoClip { it.copy(cropRect = crop) }
    fun setClipTransform(posX: Float, posY: Float, scale: Float, opacity: Float) =
        updateSelectedVideoClip {
            it.copy(
                positionX = posX.coerceIn(-1f, 1f),
                positionY = posY.coerceIn(-1f, 1f),
                scale = scale.coerceIn(0.25f, 3f),
                opacity = opacity.coerceIn(0f, 1f)
            )
        }

    fun toggleClipMute() = updateSelectedVideoClip { it.copy(isMuted = !it.isMuted) }
    fun setClipVolume(vol: Float) = updateSelectedVideoClip { it.copy(volume = vol.coerceIn(0f, 1.5f)) }
    fun setClipVoiceEffect(voice: VoiceEffectType) = updateSelectedVideoClip { it.copy(voiceEffect = voice) }
    fun toggleClipNoiseReduction(enabled: Boolean) = updateSelectedVideoClip {
        it.copy(noiseReductionEnabled = enabled)
    }
    fun setClipNoiseReductionStrength(strength: Float) = updateSelectedVideoClip {
        it.copy(
            noiseReductionEnabled = true,
            noiseReductionStrength = strength.coerceIn(0f, 1f)
        )
    }
    fun setChromaColorPickerActive(active: Boolean) {
        if (active) {
            playbackEngine.pause()
        }
        playbackEngine.setChromaPreviewBypass(active)
        _uiState.update { it.copy(isChromaColorPickerActive = active) }
    }

    suspend fun extractFrameForChromaPicker(clip: VideoClipItem, localClipTimeMs: Long): Bitmap? {
        if (clip.mediaType != MediaType.VIDEO || clip.sourceUri.isBlank()) return null
        val sourceTsMs = (clip.trimStartMs + (localClipTimeMs * clip.speed).toLong())
            .coerceIn(clip.trimStartMs, maxOf(clip.trimStartMs, clip.trimEndMs))
        return mediaStorageManager.extractFrameBitmap(
            sourceUri = clip.sourceUri,
            timestampMs = sourceTsMs,
            maxDim = 360
        )
    }

    fun updateClipChromaKey(enabled: Boolean, colorArgb: Long, tolerance: Float, softness: Float) =
        updateSelectedVideoClip {
            it.copy(
                chromaKey = it.chromaKey.copy(
                    enabled = enabled,
                    keyColorArgb = colorArgb,
                    tolerance = tolerance.coerceIn(0f, 1f),
                    softness = softness.coerceIn(0f, 1f)
                )
            )
        }

    fun importChromaBackgroundImage(uri: Uri) {
        val selected = _uiState.value.selectedVideoClip ?: return
        viewModelScope.launch {
            try {
                val asset = mediaStorageManager.importUri(uri, projectId, MediaType.IMAGE)
                projectRepository.addMediaAssets(listOf(asset))
                val fullResPath = runCatching { Uri.parse(asset.uriString).path }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                updateTimeline { data ->
                    data.copy(
                        videoClips = data.videoClips.map { clip ->
                            if (clip.id == selected.id) {
                                clip.copy(
                                    chromaKey = clip.chromaKey.copy(
                                        enabled = true,
                                        backgroundImageUri = asset.uriString,
                                        backgroundImagePath = fullResPath
                                    )
                                )
                            } else clip
                        }
                    )
                }
                _events.emit(EditorEvent.ShowMessage("VFX background image applied"))
            } catch (t: Throwable) {
                _events.emit(EditorEvent.ShowMessage(t.localizedMessage ?: "Couldn't load background image"))
            }
        }
    }

    fun clearChromaBackgroundImage() = updateSelectedVideoClip {
        it.copy(
            chromaKey = it.chromaKey.copy(
                backgroundImageUri = null,
                backgroundImagePath = null
            )
        )
    }

    fun setChromaBackgroundFitMode(fitMode: CanvasFitMode) = updateSelectedVideoClip {
        it.copy(chromaKey = it.chromaKey.copy(backgroundFitMode = fitMode))
    }

    fun resetClipChromaKey() {
        playbackEngine.setChromaPreviewBypass(false)
        _uiState.update { it.copy(isChromaColorPickerActive = false) }
        updateSelectedVideoClip { it.copy(chromaKey = ChromaKeySettings()) }
    }

    // ---------- CANVAS & ASPECT RATIO ----------

    fun setAspectRatio(preset: AspectRatioPreset) {
        updateTimeline { it.copy(canvas = it.canvas.copy(aspectRatio = preset)) }
    }

    fun setCanvasBackground(mode: CanvasBackgroundMode, customColor: Long? = null) {
        updateTimeline {
            it.copy(
                canvas = it.canvas.copy(
                    backgroundMode = mode,
                    customColorArgb = customColor ?: it.canvas.customColorArgb
                )
            )
        }
    }

    fun setCanvasFitMode(fitMode: CanvasFitMode) {
        updateTimeline { it.copy(canvas = it.canvas.copy(fitMode = fitMode)) }
    }

    // ---------- FILTERS, ADJUSTMENTS, EFFECTS, TRANSITIONS ----------

    fun setClipFilter(preset: VideoFilterPreset, intensity: Float = 1f) {
        val state = _uiState.value
        val activeEditClip = state.selectedVideoClip
        val activeFilterId = if (state.isFilterPresetEditMode) {
            state.selectedFilterLayerId?.takeIf { id ->
                activeEditClip?.effectiveFilters?.any { it.id == id } == true
            }
        } else null
        if (preset == VideoFilterPreset.NONE) {
            val delId = state.selectedFilterLayerId
            if (activeEditClip != null && delId != null) {
                clearClipFilter(activeEditClip.id, delId)
            } else {
                val clipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
                    state.timeline, state.playheadMillis, state.selectedVideoClipId
                )
                _uiState.update { it.withSelection(TimelineSelectionReducer.selectFilterForClip(clipId, null, false)) }
            }
            return
        }
        if (activeEditClip != null && activeFilterId != null) {
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map { item ->
                        if (item.id == activeEditClip.id) {
                            val next = item.effectiveFilters.map { flt ->
                                if (flt.id == activeFilterId) flt.copy(preset = preset, intensity = intensity)
                                else flt
                            }
                            item.withFilters(next)
                        } else item
                    }
                )
            }
            _uiState.update {
                it.withSelection(TimelineSelectionReducer.selectFilterForClip(activeEditClip.id, activeFilterId, true))
            }
        } else {
            val targetClipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
                state.timeline, state.playheadMillis, state.selectedVideoClipId
            ) ?: return
            val targetClip = state.timeline.videoClips.firstOrNull { it.id == targetClipId } ?: return
            val (startMs, durMs) = resolveNewLayerBoundsAtPlayhead(targetClip)
            val newId = IdGenerator.newId()
            val newLayer = FilterSettings(
                preset = preset,
                intensity = intensity,
                startOffsetMs = startMs,
                durationMs = durMs,
                id = newId
            )
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map { item ->
                        if (item.id == targetClip.id) item.withFilters(item.effectiveFilters + newLayer)
                        else item
                    }
                )
            }
            // Keep editPresetMode = false so tapping another preset immediately stacks a new layer
            _uiState.update {
                it.withSelection(TimelineSelectionReducer.selectFilterForClip(targetClip.id, newId, editPresetMode = false))
            }
        }
    }

    fun updateSelectedFilterIntensity(intensity: Float) {
        val state = _uiState.value
        val clip = state.selectedVideoClip ?: return
        val filterId = state.selectedFilterLayerId?.takeIf { id ->
            clip.effectiveFilters.any { it.id == id }
        } ?: return
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { item ->
                    if (item.id == clip.id) {
                        val next = item.effectiveFilters.map { flt ->
                            if (flt.id == filterId) flt.copy(intensity = intensity.coerceIn(0f, 1f))
                            else flt
                        }
                        item.withFilters(next)
                    } else item
                }
            )
        }
    }

    fun startNewFilterLayer() {
        val state = _uiState.value
        val clipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
            state.timeline, state.playheadMillis, state.selectedVideoClipId
        ) ?: return
        _uiState.update {
            it.withSelection(TimelineSelectionReducer.selectFilterForClip(clipId, null, editPresetMode = false))
        }
    }

    fun clearClipFilter(clipId: String, filterId: String? = null) {
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { item ->
                    if (item.id == clipId) {
                        if (filterId == null) item.withFilters(emptyList())
                        else item.withFilters(item.effectiveFilters.filterNot { it.id == filterId })
                    } else item
                }
            )
        }
        _uiState.update { state ->
            if (state.selectedFilterLayerId == filterId || filterId == null) {
                state.withSelection(TimelineSelectionReducer.selectFilterForClip(clipId, null, editPresetMode = false))
            } else {
                state
            }
        }
    }

    fun updateClipAdjustments(transform: (AdjustmentSettings) -> AdjustmentSettings) {
        updateSelectedVideoClip { it.copy(adjustments = transform(it.adjustments)) }
    }

    fun resetClipAdjustments() {
        updateSelectedVideoClip { it.copy(adjustments = AdjustmentSettings()) }
    }

    fun setClipEffect(
        preset: VideoEffectPreset,
        intensity: Float,
        durationMs: Long,
        startOffsetMs: Long? = null
    ) {
        val state = _uiState.value
        val activeEditClip = state.selectedVideoClip
        val activeEffectId = if (state.isEffectPresetEditMode) {
            state.selectedEffectLayerId?.takeIf { id ->
                activeEditClip?.effectiveEffects?.any { it.id == id } == true
            }
        } else null
        if (preset == VideoEffectPreset.NONE) {
            val delId = state.selectedEffectLayerId
            if (activeEditClip != null && delId != null) {
                deleteEffectForClip(activeEditClip.id, delId)
            } else {
                val clipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
                    state.timeline, state.playheadMillis, state.selectedVideoClipId
                )
                _uiState.update { it.withSelection(TimelineSelectionReducer.selectEffectForClip(clipId, null, false)) }
            }
            return
        }
        if (activeEditClip != null && activeEffectId != null) {
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map { clip ->
                        if (clip.id == activeEditClip.id) {
                            val next = clip.effectiveEffects.map { fx ->
                                if (fx.id == activeEffectId) {
                                    val bounds = TimelineRangeGuards.resolveEffectBounds(
                                        clipDurationMs = clip.effectiveDurationMs,
                                        requestedStartMs = startOffsetMs ?: fx.startOffsetMs,
                                        requestedDurationMs = durationMs
                                    )
                                    fx.copy(
                                        preset = preset,
                                        intensity = intensity.coerceIn(0f, 1f),
                                        startOffsetMs = bounds.startMs,
                                        durationMs = bounds.durationMs
                                    )
                                } else fx
                            }
                            clip.withEffects(next)
                        } else clip
                    }
                )
            }
            _uiState.update {
                it.withSelection(TimelineSelectionReducer.selectEffectForClip(activeEditClip.id, activeEffectId, true))
            }
        } else {
            val targetClipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
                state.timeline, state.playheadMillis, state.selectedVideoClipId
            ) ?: return
            val targetClip = state.timeline.videoClips.firstOrNull { it.id == targetClipId } ?: return
            val (playheadStart, defaultDur) = resolveNewLayerBoundsAtPlayhead(targetClip)
            val resolvedStart = startOffsetMs ?: playheadStart
            val remaining = (targetClip.effectiveDurationMs - resolvedStart).coerceAtLeast(300L)
            val bounds = TimelineRangeGuards.resolveEffectBounds(
                clipDurationMs = targetClip.effectiveDurationMs,
                requestedStartMs = resolvedStart,
                requestedDurationMs = if (durationMs > 0L) minOf(durationMs, remaining).coerceAtLeast(300L) else defaultDur
            )
            val newId = IdGenerator.newId()
            val newLayer = EffectSettings(
                preset = preset,
                intensity = intensity.coerceIn(0f, 1f),
                startOffsetMs = bounds.startMs,
                durationMs = bounds.durationMs,
                id = newId
            )
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map { clip ->
                        if (clip.id == targetClip.id) clip.withEffects(clip.effectiveEffects + newLayer)
                        else clip
                    }
                )
            }
            // Keep editPresetMode = false so tapping another preset immediately stacks a new layer
            _uiState.update {
                it.withSelection(TimelineSelectionReducer.selectEffectForClip(targetClip.id, newId, editPresetMode = false))
            }
        }
    }

    fun updateSelectedEffect(
        intensity: Float,
        durationMs: Long,
        startOffsetMs: Long
    ) {
        val state = _uiState.value
        val targetClip = state.selectedVideoClip ?: return
        val effectId = state.selectedEffectLayerId?.takeIf { id ->
            targetClip.effectiveEffects.any { it.id == id }
        } ?: return
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == targetClip.id) {
                        val next = clip.effectiveEffects.map { fx ->
                            if (fx.id == effectId) {
                                val bounds = TimelineRangeGuards.resolveEffectBounds(
                                    clipDurationMs = clip.effectiveDurationMs,
                                    requestedStartMs = startOffsetMs,
                                    requestedDurationMs = durationMs
                                )
                                fx.copy(
                                    intensity = intensity.coerceIn(0f, 1f),
                                    startOffsetMs = bounds.startMs,
                                    durationMs = bounds.durationMs
                                )
                            } else fx
                        }
                        clip.withEffects(next)
                    } else clip
                }
            )
        }
    }

    fun startNewEffectLayer() {
        val state = _uiState.value
        val clipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
            state.timeline, state.playheadMillis, state.selectedVideoClipId
        ) ?: return
        _uiState.update {
            it.withSelection(TimelineSelectionReducer.selectEffectForClip(clipId, null, editPresetMode = false))
        }
    }

    fun deleteEffectForClip(clipId: String, effectId: String? = null) {
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == clipId) {
                        if (effectId == null) clip.withEffects(emptyList())
                        else clip.withEffects(clip.effectiveEffects.filterNot { it.id == effectId })
                    } else clip
                }
            )
        }
        _uiState.update { state ->
            if (state.selectedEffectLayerId == effectId || effectId == null) {
                state.withSelection(TimelineSelectionReducer.selectEffectForClip(clipId, null, editPresetMode = false))
            } else {
                state
            }
        }
    }

    fun deleteSelectedClipEffect() {
        val state = _uiState.value
        val targetClip = state.selectedVideoClip ?: return
        val effectId = state.selectedEffectLayerId ?: targetClip.effectiveEffects.firstOrNull()?.id
        deleteEffectForClip(targetClip.id, effectId)
    }

    fun previewSelectedClipEffect() {
        val state = _uiState.value
        val clip = state.selectedVideoClip ?: return
        val fx = state.selectedEffectLayer ?: clip.effectiveEffects.firstOrNull() ?: return
        val clipOffset = state.timeline.clipStartOffsets()
            .firstOrNull { it.first.id == clip.id }?.second ?: 0L
        val clipEnd = clipOffset + clip.effectiveDurationMs
        val fxStartGlobal = (clipOffset + fx.startOffsetMs)
            .coerceIn(clipOffset, (clipEnd - 200L).coerceAtLeast(clipOffset))
        val fxEndGlobal = (fxStartGlobal + fx.durationMs).coerceAtMost(clipEnd)
        val cur = state.playheadMillis
        val startTarget = if (cur in fxStartGlobal until (fxEndGlobal - 120L).coerceAtLeast(fxStartGlobal + 1L)) {
            cur
        } else {
            fxStartGlobal
        }
        playbackEngine.setChromaPreviewBypass(false)
        _uiState.update { it.copy(activePopupTool = null, isChromaColorPickerActive = false) }
        playbackEngine.playFrom(startTarget)
    }

    fun setClipTransition(preset: TransitionPreset, durationMs: Long) {
        val targetClip = _uiState.value.selectedVideoClip ?: return
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map {
                    if (it.id == targetClip.id) {
                        it.copy(
                            transitionOut = it.transitionOut.copy(
                                preset = preset,
                                durationMs = durationMs.coerceIn(200L, 2000L)
                            )
                        )
                    } else it
                }
            )
        }
        _uiState.update {
            val next = if (preset == TransitionPreset.NONE) {
                TimelineSelectionReducer.clear()
            } else {
                TimelineSelectionReducer.selectTransitionForClip(targetClip.id)
            }
            it.withSelection(next)
        }
    }

    fun clearClipTransition(clipId: String) {
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map {
                    if (it.id == clipId) {
                        it.copy(transitionOut = it.transitionOut.copy(preset = TransitionPreset.NONE))
                    } else it
                }
            )
        }
        _uiState.update { it.withSelection(TimelineSelectionReducer.clear()) }
    }

    fun previewSelectedClipTransition() {
        val clip = _uiState.value.selectedVideoClip ?: return
        val offset = _uiState.value.timeline.clipStartOffsets()
            .firstOrNull { it.first.id == clip.id }?.second ?: 0L
        val jumpPos = (offset + clip.effectiveDurationMs - clip.transitionOut.durationMs - 150L)
            .coerceAtLeast(offset)
        _uiState.update { it.copy(activePopupTool = null, isChromaColorPickerActive = false) }
        playbackEngine.playFrom(jumpPos)
    }

    fun selectMaskPreset(preset: VideoMaskPreset) {
        val state = _uiState.value
        val activeEditClip = state.selectedVideoClip
        val spec = com.example.engine.video.VideoMaskMath.resolveSpec(preset)
        val activeMaskId = if (state.isMaskPresetEditMode) {
            state.selectedMaskLayerId?.takeIf { id ->
                activeEditClip?.effectiveMasks?.any { it.id == id } == true
            }
        } else null
        if (preset == VideoMaskPreset.NONE) {
            val delId = state.selectedMaskLayerId
            if (activeEditClip != null && delId != null) {
                clearClipMask(activeEditClip.id, delId)
            } else {
                val clipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
                    state.timeline, state.playheadMillis, state.selectedVideoClipId
                )
                _uiState.update { it.withSelection(TimelineSelectionReducer.selectMaskForClip(clipId, null, false)) }
            }
            return
        }
        if (activeEditClip != null && activeMaskId != null) {
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map { clip ->
                        if (clip.id == activeEditClip.id) {
                            val next = clip.effectiveMasks.map { msk ->
                                if (msk.id == activeMaskId) {
                                    msk.copy(
                                        preset = preset,
                                        animateMotion = spec.animatedDefault
                                    )
                                } else msk
                            }
                            clip.withMasks(next)
                        } else clip
                    }
                )
            }
            _uiState.update {
                it.withSelection(TimelineSelectionReducer.selectMaskForClip(activeEditClip.id, activeMaskId, true))
            }
        } else {
            val targetClipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
                state.timeline, state.playheadMillis, state.selectedVideoClipId
            ) ?: return
            val targetClip = state.timeline.videoClips.firstOrNull { it.id == targetClipId } ?: return
            val (startMs, durMs) = resolveNewLayerBoundsAtPlayhead(targetClip)
            val newId = IdGenerator.newId()
            val newLayer = MaskSettings(
                preset = preset,
                animateMotion = spec.animatedDefault,
                startOffsetMs = startMs,
                durationMs = durMs,
                id = newId
            )
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map { clip ->
                        if (clip.id == targetClip.id) clip.withMasks(clip.effectiveMasks + newLayer)
                        else clip
                    }
                )
            }
            // Keep editPresetMode = false so tapping another preset immediately stacks a new layer
            _uiState.update {
                it.withSelection(TimelineSelectionReducer.selectMaskForClip(targetClip.id, newId, editPresetMode = false))
            }
        }
    }

    fun startNewMaskLayer() {
        val state = _uiState.value
        val clipId = TimelineSelectionReducer.resolveClipIdAtPlayhead(
            state.timeline, state.playheadMillis, state.selectedVideoClipId
        ) ?: return
        _uiState.update {
            it.withSelection(TimelineSelectionReducer.selectMaskForClip(clipId, null, editPresetMode = false))
        }
    }

    fun updateClipMask(transform: (MaskSettings) -> MaskSettings) {
        val state = _uiState.value
        val targetClip = state.selectedVideoClip ?: return
        val activeMaskId = state.selectedMaskLayerId?.takeIf { id ->
            targetClip.effectiveMasks.any { it.id == id }
        } ?: targetClip.effectiveMasks.firstOrNull()?.id ?: return
        val keepEditMode = state.isMaskPresetEditMode
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { clip ->
                    if (clip.id == targetClip.id) {
                        val next = clip.effectiveMasks.map { msk ->
                            if (msk.id == activeMaskId) transform(msk) else msk
                        }
                        clip.withMasks(next)
                    } else clip
                }
            )
        }
        _uiState.update { updated ->
            val exists = updated.selectedVideoClip?.effectiveMasks?.any { it.id == activeMaskId } == true
            val next = if (exists) {
                TimelineSelectionReducer.selectMaskForClip(targetClip.id, activeMaskId, editPresetMode = keepEditMode)
            } else {
                TimelineSelectionReducer.selectMaskForClip(targetClip.id, null, editPresetMode = false)
            }
            updated.withSelection(next)
        }
    }

    fun resetClipMask() {
        val state = _uiState.value
        val targetClip = state.selectedVideoClip ?: return
        val maskId = state.selectedMaskLayerId ?: targetClip.effectiveMasks.firstOrNull()?.id
        clearClipMask(targetClip.id, maskId)
    }

    fun clearClipMask(clipId: String, maskId: String? = null) {
        updateTimeline { data ->
            data.copy(
                videoClips = data.videoClips.map { item ->
                    if (item.id == clipId) {
                        if (maskId == null) item.withMasks(emptyList())
                        else item.withMasks(item.effectiveMasks.filterNot { it.id == maskId })
                    } else item
                }
            )
        }
        _uiState.update { state ->
            if (state.selectedMaskLayerId == maskId || maskId == null) {
                state.withSelection(TimelineSelectionReducer.selectMaskForClip(clipId, null, editPresetMode = false))
            } else {
                state
            }
        }
    }

    fun setClipAnimation(transform: (LayerAnimationSettings) -> LayerAnimationSettings) {
        updateSelectedVideoClip { clip ->
            clip.copy(clipAnimation = transform(clip.clipAnimation))
        }
    }

    fun previewSelectedClipAnimation(phase: String) {
        val clip = _uiState.value.selectedVideoClip ?: return
        val offset = _uiState.value.timeline.clipStartOffsets()
            .firstOrNull { it.first.id == clip.id }?.second ?: 0L
        val jumpPos = when (phase) {
            "OUT" -> (offset + clip.effectiveDurationMs - clip.clipAnimation.outDurationMs - 100L)
                .coerceAtLeast(offset)
            else -> offset
        }
        _uiState.update { it.copy(activePopupTool = null, isChromaColorPickerActive = false) }
        playbackEngine.playFrom(jumpPos)
    }

    fun previewLayerAnimation(
        startTimeMs: Long,
        durationMs: Long,
        outDurationMs: Long,
        phase: String
    ) {
        val jumpPos = when (phase) {
            "OUT" -> (startTimeMs + durationMs - outDurationMs - 100L).coerceAtLeast(startTimeMs)
            else -> startTimeMs
        }
        _uiState.update { it.copy(activePopupTool = null, isChromaColorPickerActive = false) }
        playbackEngine.playFrom(jumpPos)
    }

    // ---------- TEXT EDITOR ----------

    fun addTextLayer(initialText: String = "Double tap to edit") {
        val newText = TextOverlayItem(
            id = IdGenerator.newId(),
            text = initialText,
            startTimeMs = _uiState.value.playheadMillis,
            durationMs = 3000L,
            animation = TextAnimationType.NONE
        )
        updateTimeline { it.copy(textLayers = it.textLayers + newText) }
        selectTextLayer(newText.id)
    }

    fun updateSelectedTextLayer(transform: (TextOverlayItem) -> TextOverlayItem) {
        val targetId = _uiState.value.selectedTextId ?: return
        updateTimeline { data ->
            data.copy(
                textLayers = data.textLayers.map { if (it.id == targetId) transform(it) else it }
            )
        }
    }

    fun deleteTextLayer(textId: String) {
        updateTimeline { data ->
            data.copy(textLayers = data.textLayers.filterNot { it.id == textId })
        }
        if (_uiState.value.selectedTextId == textId) {
            selectTextLayer(null)
        }
    }

    fun deleteSelectedTextLayer() {
        val targetId = _uiState.value.selectedTextId ?: return
        deleteTextLayer(targetId)
    }

    // ---------- STICKERS & IMAGE OVERLAYS ----------

    fun addSticker(emoji: String, label: String) {
        val item = StickerOverlayItem(
            id = IdGenerator.newId(),
            emojiOrCode = emoji,
            label = label,
            startTimeMs = _uiState.value.playheadMillis,
            durationMs = 3000L
        )
        updateTimeline { it.copy(stickerLayers = it.stickerLayers + item) }
        selectStickerLayer(item.id)
    }

    fun updateSelectedSticker(transform: (StickerOverlayItem) -> StickerOverlayItem) {
        val id = _uiState.value.selectedStickerId ?: return
        updateTimeline { data ->
            data.copy(stickerLayers = data.stickerLayers.map { if (it.id == id) transform(it) else it })
        }
    }

    fun duplicateSelectedSticker() {
        val s = _uiState.value.selectedStickerLayer ?: return
        val copy = s.copy(id = IdGenerator.newId(), positionX = (s.positionX + 0.1f).coerceIn(-0.8f, 0.8f))
        updateTimeline { it.copy(stickerLayers = it.stickerLayers + copy) }
        selectStickerLayer(copy.id)
    }

    fun deleteStickerLayer(stickerId: String) {
        updateTimeline { data -> data.copy(stickerLayers = data.stickerLayers.filterNot { it.id == stickerId }) }
        if (_uiState.value.selectedStickerId == stickerId) {
            selectStickerLayer(null)
        }
    }

    fun deleteSelectedSticker() {
        val id = _uiState.value.selectedStickerId ?: return
        deleteStickerLayer(id)
    }

    fun importImageOverlay(uri: Uri) {
        viewModelScope.launch {
            try {
                val asset = mediaStorageManager.importUri(uri, projectId, MediaType.IMAGE)
                projectRepository.addMediaAssets(listOf(asset))
                val overlay = ImageOverlayItem(
                    id = IdGenerator.newId(),
                    sourceUri = asset.uriString,
                    thumbnailPath = asset.thumbnailPath,
                    displayName = asset.displayName,
                    startTimeMs = _uiState.value.playheadMillis,
                    durationMs = 3500L
                )
                updateTimeline { it.copy(imageOverlays = it.imageOverlays + overlay) }
                selectImageOverlay(overlay.id)
            } catch (t: Throwable) {
                _events.emit(EditorEvent.ShowMessage(t.localizedMessage ?: "Couldn't import image overlay"))
            }
        }
    }

    fun updateSelectedImageOverlay(transform: (ImageOverlayItem) -> ImageOverlayItem) {
        val id = _uiState.value.selectedImageOverlayId ?: return
        updateTimeline { data ->
            data.copy(imageOverlays = data.imageOverlays.map { if (it.id == id) transform(it) else it })
        }
    }

    fun duplicateSelectedImageOverlay() {
        val o = _uiState.value.selectedImageOverlay ?: return
        val copy = o.copy(id = IdGenerator.newId(), positionX = (o.positionX + 0.1f).coerceIn(-0.8f, 0.8f))
        updateTimeline { it.copy(imageOverlays = it.imageOverlays + copy) }
        selectImageOverlay(copy.id)
    }

    fun deleteImageOverlay(overlayId: String) {
        updateTimeline { data -> data.copy(imageOverlays = data.imageOverlays.filterNot { it.id == overlayId }) }
        if (_uiState.value.selectedImageOverlayId == overlayId) {
            selectImageOverlay(null)
        }
    }

    fun deleteSelectedImageOverlay() {
        val id = _uiState.value.selectedImageOverlayId ?: return
        deleteImageOverlay(id)
    }

    // ---------- AUDIO EDITING ----------

    fun importAudioFile(uri: Uri) {
        viewModelScope.launch {
            try {
                val asset = mediaStorageManager.importUri(uri, projectId, MediaType.AUDIO)
                projectRepository.addMediaAssets(listOf(asset))
                val peaks = mediaStorageManager.extractAudioWaveform(asset.uriString)
                val dur = asset.durationMillis.coerceAtLeast(1000L)
                val clip = AudioClipItem(
                    id = IdGenerator.newId(),
                    assetId = asset.id,
                    sourceUri = asset.uriString,
                    displayName = asset.displayName,
                    startTimeMs = _uiState.value.playheadMillis,
                    originalDurationMs = dur,
                    trimStartMs = 0L,
                    trimEndMs = dur,
                    waveformPeaks = peaks
                )
                updateTimeline { it.copy(audioClips = it.audioClips + clip) }
                selectAudioClip(clip.id)
            } catch (t: Throwable) {
                _events.emit(EditorEvent.ShowMessage(t.localizedMessage ?: "Couldn't import audio file"))
            }
        }
    }

    fun extractAudioFromSelectedVideo() {
        val videoClip = _uiState.value.selectedVideoClip ?: return
        viewModelScope.launch {
            val extracted = AudioExtractor.extractAudioFromVideo(
                context = appContext,
                videoUriString = videoClip.sourceUri,
                displayName = videoClip.displayName
            )
            if (extracted == null) {
                _events.emit(EditorEvent.ShowMessage("No audio track found in selected video"))
                return@launch
            }
            val (uri, durMs) = extracted
            val peaks = mediaStorageManager.extractAudioWaveform(uri.toString())
            val audioClip = AudioClipItem(
                id = IdGenerator.newId(),
                assetId = videoClip.assetId,
                sourceUri = uri.toString(),
                displayName = "${videoClip.displayName} (Audio)",
                startTimeMs = 0L,
                originalDurationMs = durMs,
                trimStartMs = 0L,
                trimEndMs = durMs,
                waveformPeaks = peaks
            )
            updateTimeline { data ->
                data.copy(
                    videoClips = data.videoClips.map {
                        if (it.id == videoClip.id) it.copy(isMuted = true) else it
                    },
                    audioClips = data.audioClips + audioClip
                )
            }
            selectAudioClip(audioClip.id)
            _events.emit(EditorEvent.ShowMessage("Extracted audio to separate track"))
        }
    }

    fun addSoundEffect(preset: SoundEffectPreset) {
        viewModelScope.launch {
            val (uri, peaks) = soundEffectGenerator.getOrCreateSoundEffect(preset)
            val clip = AudioClipItem(
                id = IdGenerator.newId(),
                assetId = "sfx_${preset.name}",
                sourceUri = uri.toString(),
                displayName = preset.label,
                startTimeMs = _uiState.value.playheadMillis,
                originalDurationMs = preset.durationMs,
                trimStartMs = 0L,
                trimEndMs = preset.durationMs,
                waveformPeaks = peaks,
                isSoundEffect = true
            )
            updateTimeline { it.copy(audioClips = it.audioClips + clip) }
            selectAudioClip(clip.id)
        }
    }

    fun startVoiceoverRecording() {
        playbackEngine.pause()
        val started = voiceoverRecorder.startRecording()
        if (!started) {
            viewModelScope.launch { _events.emit(EditorEvent.ShowMessage("Unable to start microphone recording")) }
            return
        }
        _uiState.update { it.copy(isRecordingVoiceover = true, voiceoverElapsedMs = 0L) }
        voiceoverTimerJob?.cancel()
        voiceoverTimerJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            while (true) {
                delay(100L)
                _uiState.update { it.copy(voiceoverElapsedMs = System.currentTimeMillis() - start) }
            }
        }
    }

    fun stopVoiceoverRecording() {
        voiceoverTimerJob?.cancel()
        voiceoverTimerJob = null
        val result = voiceoverRecorder.stopRecording()
        _uiState.update { it.copy(isRecordingVoiceover = false, voiceoverElapsedMs = 0L) }
        if (result == null) return
        val (file, durMs) = result
        viewModelScope.launch {
            val uriString = Uri.fromFile(file).toString()
            val peaks = mediaStorageManager.extractAudioWaveform(uriString)
            val clip = AudioClipItem(
                id = IdGenerator.newId(),
                assetId = "voice_${System.currentTimeMillis()}",
                sourceUri = uriString,
                displayName = "Voiceover",
                startTimeMs = _uiState.value.playheadMillis,
                originalDurationMs = durMs,
                trimStartMs = 0L,
                trimEndMs = durMs,
                waveformPeaks = peaks,
                isVoiceover = true
            )
            updateTimeline { it.copy(audioClips = it.audioClips + clip) }
            selectAudioClip(clip.id)
        }
    }

    fun updateSelectedAudioClip(transform: (AudioClipItem) -> AudioClipItem) {
        val clip = _uiState.value.selectedAudioClip ?: return
        updateTimeline { data ->
            data.copy(audioClips = data.audioClips.map { if (it.id == clip.id) transform(it) else it })
        }
    }

    fun splitSelectedAudioAtPlayhead() {
        val playhead = _uiState.value.playheadMillis
        val selected = _uiState.value.selectedAudioClip
        val clip = if (selected != null &&
            playhead > selected.startTimeMs + 200L &&
            playhead < selected.startTimeMs + selected.effectiveDurationMs - 200L
        ) {
            selected
        } else {
            _uiState.value.timeline.audioClips.firstOrNull { candidate ->
                playhead > candidate.startTimeMs + 200L &&
                    playhead < candidate.startTimeMs + candidate.effectiveDurationMs - 200L
            }
        }
        if (clip == null) {
            viewModelScope.launch { _events.emit(EditorEvent.ShowMessage("Move playhead inside an audio clip to split")) }
            return
        }
        val local = playhead - clip.startTimeMs
        val splitRatio = (local.toFloat() / clip.effectiveDurationMs.coerceAtLeast(1L).toFloat()).coerceIn(0.05f, 0.95f)
        val (firstPeaks, secondPeaks) = sliceWaveformPeaks(clip.waveformPeaks, splitRatio)
        val trimDur = clip.sourceTrimDurationMs
        val sourceSplit = TimelineRangeGuards.resolveSourceSplitPoint(
            trimStartMs = clip.trimStartMs,
            trimEndMs = clip.trimEndMs,
            localOffsetMs = local,
            speed = 1f,
            minSegmentMs = 100L
        )
        val (first, second) = if ((clip.targetDurationMs > 0L && local >= trimDur) || sourceSplit == null) {
            clip.copy(
                targetDurationMs = local.coerceAtLeast(250L),
                waveformPeaks = firstPeaks
            ) to clip.copy(
                id = IdGenerator.newId(),
                startTimeMs = playhead,
                targetDurationMs = (clip.effectiveDurationMs - local).coerceAtLeast(250L),
                waveformPeaks = secondPeaks
            )
        } else {
            clip.copy(
                trimEndMs = sourceSplit,
                targetDurationMs = 0L,
                waveformPeaks = firstPeaks
            ) to clip.copy(
                id = IdGenerator.newId(),
                startTimeMs = playhead,
                trimStartMs = sourceSplit,
                targetDurationMs = if (clip.targetDurationMs > 0L) {
                    (clip.effectiveDurationMs - local).coerceAtLeast(250L)
                } else 0L,
                waveformPeaks = secondPeaks
            )
        }
        updateTimeline { data ->
            val mutable = data.audioClips.toMutableList()
            val idx = mutable.indexOfFirst { it.id == clip.id }
            if (idx >= 0) {
                mutable[idx] = first
                mutable.add(idx + 1, second)
            }
            data.copy(audioClips = mutable)
        }
        selectAudioClip(second.id)
    }

    private fun sliceWaveformPeaks(peaks: List<Float>, ratio: Float): Pair<List<Float>, List<Float>> {
        if (peaks.isEmpty()) return emptyList<Float>() to emptyList()
        if (peaks.size == 1) return peaks to peaks
        val splitIdx = (peaks.size * ratio).toInt().coerceIn(1, peaks.size - 1)
        return peaks.subList(0, splitIdx).toList() to peaks.subList(splitIdx, peaks.size).toList()
    }

    fun deleteAudioClip(audioId: String) {
        val wasSelected = _uiState.value.selectedAudioClipId == audioId
        updateTimeline { data -> data.copy(audioClips = data.audioClips.filterNot { it.id == audioId }) }
        if (wasSelected) {
            _uiState.update { it.withSelection(TimelineSelectionReducer.clear()) }
        }
    }

    fun deleteSelectedAudioClip() {
        val clip = _uiState.value.selectedAudioClip ?: return
        deleteAudioClip(clip.id)
    }

    // ---------- KEYFRAMES ----------

    fun addOrUpdateKeyframeOnSelectedClip(
        property: KeyframeProperty,
        value: Float,
        easing: KeyframeEasing
    ) {
        val clip = _uiState.value.selectedVideoClip ?: return
        val offsets = _uiState.value.timeline.clipStartOffsets()
        val clipStart = offsets.firstOrNull { it.first.id == clip.id }?.second ?: 0L
        val localTime = (_uiState.value.playheadMillis - clipStart).coerceIn(0L, clip.effectiveDurationMs)

        updateSelectedVideoClip { current ->
            val filtered = current.keyframes.filterNot {
                it.property == property && kotlin.math.abs(it.timeOffsetMs - localTime) < 120L
            }
            val point = KeyframePoint(
                id = IdGenerator.newId(),
                timeOffsetMs = localTime,
                property = property,
                value = value,
                easing = easing
            )
            current.copy(keyframes = (filtered + point).sortedBy { it.timeOffsetMs })
        }
    }

    fun deleteKeyframe(keyframeId: String) {
        updateSelectedVideoClip { current ->
            current.copy(keyframes = current.keyframes.filterNot { it.id == keyframeId })
        }
    }

    override fun onCleared() {
        super.onCleared()
        filmstripJob?.cancel()
        autoSaveJob?.cancel()
        voiceoverTimerJob?.cancel()
        voiceoverRecorder.cancelRecording()
        audioMixer.release()
        playbackEngine.release()
    }

    class Factory(
        private val appContext: Context,
        private val projectId: String,
        private val projectRepository: ProjectRepository,
        private val preferencesRepository: PreferencesRepository,
        private val mediaStorageManager: MediaStorageManager,
        private val soundEffectGenerator: SoundEffectGenerator
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EditorViewModel(
                appContext = appContext,
                projectId = projectId,
                projectRepository = projectRepository,
                preferencesRepository = preferencesRepository,
                mediaStorageManager = mediaStorageManager,
                soundEffectGenerator = soundEffectGenerator
            ) as T
        }
    }
}
