package com.example

import com.example.core.model.MediaType
import com.example.core.util.CrashReportStore
import com.example.core.util.MediaSampleFlagMapper
import com.example.data.media.MediaImportValidator
import com.example.data.media.MediaStorageManager
import com.example.domain.model.AudioClipItem
import com.example.domain.model.CanvasFitMode
import com.example.domain.model.ChromaKeySettings
import com.example.domain.model.TimelineProjectData
import com.example.domain.model.TimelineRangeGuards
import com.example.domain.model.VideoClipItem
import com.example.engine.audio.NoiseReductionFilter
import com.example.engine.media.MediaUrlResolver
import com.example.engine.video.ChromaKeyMath
import com.example.engine.video.FrameSanityGuard
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorSafetyGuardsTest {

    @Test
    fun `resolveEffectBounds handles clips longer than 30 seconds without inverted range`() {
        val longClipMs = 220_770L // 3:40 video clip
        val edgeStart = TimelineRangeGuards.resolveEffectBounds(
            clipDurationMs = longClipMs,
            requestedStartMs = 220_570L,
            requestedDurationMs = 2_000L
        )
        assertTrue(edgeStart.minEndMs < edgeStart.maxEndMs)
        assertTrue(edgeStart.startMs in 0L..edgeStart.maxStartMs)
        assertTrue(edgeStart.endMs in edgeStart.minEndMs..edgeStart.maxEndMs)
        assertTrue(edgeStart.durationMs >= 300L)

        val midStart = TimelineRangeGuards.resolveEffectBounds(
            clipDurationMs = longClipMs,
            requestedStartMs = 60_000L,
            requestedDurationMs = 90_000L
        )
        assertEquals(60_000L, midStart.startMs)
        assertEquals(150_000L, midStart.endMs)
        assertTrue(midStart.maxEndMs >= longClipMs)
    }

    @Test
    fun `resolveEffectBounds handles zero and short clip durations safely`() {
        listOf(0L, 100L, 450L, 500L, 1_200L).forEach { dur ->
            val bounds = TimelineRangeGuards.resolveEffectBounds(
                clipDurationMs = dur,
                requestedStartMs = 999L,
                requestedDurationMs = 5_000L
            )
            assertTrue("Expected positive maxStartMs for $dur", bounds.maxStartMs >= 100L)
            assertTrue("Expected minEndMs < maxEndMs for $dur", bounds.minEndMs < bounds.maxEndMs)
            assertTrue(bounds.startMs in 0L..bounds.maxStartMs)
            assertTrue(bounds.endMs in bounds.minEndMs..bounds.maxEndMs)
        }
    }

    @Test
    fun `resolveTrimBounds recovers from inverted or undersized clip bounds`() {
        val inverted = TimelineRangeGuards.resolveTrimBounds(
            originalDurationMs = 400L,
            trimStartMs = 9_000L,
            trimEndMs = 100L
        )
        assertTrue(inverted.maxStartMs >= 100L)
        assertTrue(inverted.startMs in 0L..inverted.maxStartMs)
        assertTrue(inverted.endMs >= inverted.minEndMs)
        assertTrue(inverted.minEndMs < inverted.maxDurationMs)
    }

    @Test
    fun `resolveSourceSplitPoint handles slow motion and too-short clips without throwing`() {
        val tooShort = TimelineRangeGuards.resolveSourceSplitPoint(
            trimStartMs = 1_000L,
            trimEndMs = 1_350L,
            localOffsetMs = 175L,
            speed = 1f,
            minSegmentMs = 200L
        )
        assertNull(tooShort)

        val slowMo = TimelineRangeGuards.resolveSourceSplitPoint(
            trimStartMs = 0L,
            trimEndMs = 2_000L,
            localOffsetMs = 4_000L,
            speed = 0.25f,
            minSegmentMs = 200L
        )
        assertNotNull(slowMo)
        assertTrue(slowMo!! in 200L..1_800L)
    }

    @Test
    fun `resolveTimelineLayout caps max width and bounds ruler labels for very long videos`() {
        val oneHourMetrics = TimelineRangeGuards.resolveTimelineLayout(
            totalDurationMs = 3_600_000L,
            zoom = 4.0f
        )
        assertTrue(oneHourMetrics.widthDp <= 40_000f)
        assertTrue(oneHourMetrics.widthDp >= 360f)
        assertTrue(oneHourMetrics.pxPerMs > 0f)
        assertTrue(oneHourMetrics.maxSeconds / oneHourMetrics.labelStepSec <= 180)
        assertTrue(oneHourMetrics.maxSeconds / oneHourMetrics.tickStepSec <= 600)

        val shortMetrics = TimelineRangeGuards.resolveTimelineLayout(
            totalDurationMs = 1_500L,
            zoom = 1.0f
        )
        assertEquals(6_000L, shortMetrics.totalMs)
        assertTrue(shortMetrics.widthDp >= 360f)
    }

    @Test
    fun `sanitizeExtension strips unsafe characters and falls back by media type`() {
        assertEquals("mp4", MediaStorageManager.sanitizeExtension("mp4", "clip.mov", MediaType.VIDEO))
        assertEquals("mov", MediaStorageManager.sanitizeExtension(null, "vacation.mov?token=123", MediaType.VIDEO))
        assertEquals("mp4", MediaStorageManager.sanitizeExtension("///", "no_extension", MediaType.VIDEO))
        assertEquals("jpg", MediaStorageManager.sanitizeExtension("", "photo", MediaType.IMAGE))
        assertEquals("m4a", MediaStorageManager.sanitizeExtension(null, "audio..!!!", MediaType.AUDIO))
    }

    @Test
    fun `MediaImportValidator rejects empty inaccessible and malformed containers`() {
        assertTrue(MediaImportValidator.isAllowedScheme("content"))
        assertTrue(MediaImportValidator.isAllowedScheme("file"))
        assertFalse(MediaImportValidator.isAllowedScheme("http"))
        assertFalse(MediaImportValidator.isAllowedScheme(null))

        assertTrue(MediaImportValidator.validateLocalFileState(true, true, true, 1024L).isSuccess)
        assertTrue(MediaImportValidator.validateLocalFileState(true, true, true, 0L).isFailure)
        assertTrue(MediaImportValidator.validateLocalFileState(false, true, true, 1024L).isFailure)
        assertTrue(MediaImportValidator.validateLocalFileState(true, false, true, 1024L).isFailure)
        assertTrue(MediaImportValidator.validateLocalFileState(true, true, false, 1024L).isFailure)

        assertTrue(MediaImportValidator.validateVideoContainerMetadata(true, 3200L, 1920, 1080).isSuccess)
        assertTrue(MediaImportValidator.validateVideoContainerMetadata(false, 3200L, 0, 0).isFailure)
        assertTrue(MediaImportValidator.validateVideoContainerMetadata(true, 0L, 0, 0).isFailure)
        assertTrue(MediaImportValidator.validateVideoContainerMetadata(true, 1000L, 0, 0).isSuccess)
        assertTrue(MediaImportValidator.validateVideoContainerMetadata(true, 0L, 1280, 720).isSuccess)

        assertTrue(MediaImportValidator.validateImageDimensions(1080, 1920).isSuccess)
        assertTrue(MediaImportValidator.validateImageDimensions(0, 1920).isFailure)
        assertTrue(MediaImportValidator.validateImageDimensions(1080, 0).isFailure)
    }

    @Test
    fun `MediaSampleFlagMapper translates sync and partial flags without leaking encrypted or EOS bits`() {
        val sampleSync = 1
        val sampleEncrypted = 2
        val samplePartial = 4
        val bufferKeyFrame = 1
        val bufferPartial = 8

        assertEquals(
            0,
            MediaSampleFlagMapper.mapFlags(sampleEncrypted, sampleSync, samplePartial, bufferKeyFrame, bufferPartial)
        )
        assertEquals(
            bufferKeyFrame,
            MediaSampleFlagMapper.mapFlags(sampleSync, sampleSync, samplePartial, bufferKeyFrame, bufferPartial)
        )
        assertEquals(
            bufferPartial,
            MediaSampleFlagMapper.mapFlags(samplePartial, sampleSync, samplePartial, bufferKeyFrame, bufferPartial)
        )
        assertEquals(
            bufferKeyFrame or bufferPartial,
            MediaSampleFlagMapper.mapFlags(
                sampleSync or sampleEncrypted or samplePartial,
                sampleSync,
                samplePartial,
                bufferKeyFrame,
                bufferPartial
            )
        )
    }

    @Test
    fun `CrashReportStore formatErrorSummary unwraps nested causes and ignores @UNSET`() {
        val root = IllegalArgumentException("width and height must be > 0")
        val wrapped = RuntimeException("@UNSET", root)
        val top = IllegalStateException("   ", wrapped)

        val summary = CrashReportStore.formatErrorSummary(top, "Fallback")
        assertEquals("width and height must be > 0 (IllegalArgumentException)", summary)

        val unsetOnly = RuntimeException("@UNSET")
        assertEquals("Export fallback", CrashReportStore.formatErrorSummary(unsetOnly, "Export fallback"))

        val exportMsg = CrashReportStore.formatExportError("ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED", wrapped)
        assertEquals(
            "width and height must be > 0 (IllegalArgumentException) (ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED)",
            exportMsg
        )
        assertFalse(exportMsg.startsWith("@UNSET"))
    }

    @Test
    fun `resolveFilmstripSampleTimes stays inside trim range and orders monotonically`() {
        val times = TimelineRangeGuards.resolveFilmstripSampleTimes(
            trimStartMs = 90_000L,
            trimEndMs = 120_000L,
            frameCount = 8
        )
        assertEquals(8, times.size)
        assertTrue(times.all { it in 90_000L..120_000L })
        assertTrue(times.zipWithNext().all { (a, b) -> a <= b })
        assertEquals(1, TimelineRangeGuards.resolveFilmstripSampleTimes(5_000L, 5_000L, 1).size)
    }

    @Test
    fun `computeVisibleFilmstripTiles culls offscreen tiles cleanly`() {
        val visible = TimelineRangeGuards.computeVisibleFilmstripTiles(
            clipStartDp = 100f,
            clipWidthDp = 6400f, // 100 tiles of 64dp
            tileWidthDp = 64f,
            viewportStartDp = 1000f,
            viewportEndDp = 1320f,
            bufferTiles = 2
        )
        assertFalse(visible.isEmpty())
        assertTrue(visible.first >= 0)
        assertTrue(visible.last <= 99)
        assertTrue(visible.count() < 20)

        val offscreen = TimelineRangeGuards.computeVisibleFilmstripTiles(
            clipStartDp = 0f,
            clipWidthDp = 320f,
            tileWidthDp = 64f,
            viewportStartDp = 900f,
            viewportEndDp = 1200f,
            bufferTiles = 1
        )
        assertTrue(offscreen.isEmpty())
    }

    @Test
    fun `ChromaKeyMath mapBackgroundUv preserves aspect ratio for FILL and FIT`() {
        val fillPortraitInLandscape = ChromaKeyMath.mapBackgroundUv(
            u = 0.5f,
            v = 0.0f,
            inputAspect = 16f / 9f,
            bgAspect = 9f / 16f,
            fillMode = CanvasFitMode.FILL
        )
        assertEquals(0.5f, fillPortraitInLandscape.first, 0.001f)
        // Center-crop crops top/bottom of portrait image when placed in 16:9 frame
        assertTrue(fillPortraitInLandscape.second > 0.25f)

        val fitPortraitInLandscape = ChromaKeyMath.mapBackgroundUv(
            u = 0.0f,
            v = 0.5f,
            inputAspect = 16f / 9f,
            bgAspect = 9f / 16f,
            fillMode = CanvasFitMode.FIT
        )
        assertEquals(0.5f, fitPortraitInLandscape.second, 0.001f)
        // Letterbox maps left edge outside [0..1]
        assertTrue(fitPortraitInLandscape.first < 0f)
    }

    @Test
    fun `ChromaKeySettings JSON round-trip preserves VFX background fields and defaults legacy payloads`() {
        val clip = VideoClipItem(
            id = "c1",
            assetId = "a1",
            sourceUri = "file:///tmp/green.mp4",
            displayName = "green.mp4",
            mediaType = MediaType.VIDEO,
            originalDurationMs = 5_000L,
            trimStartMs = 0L,
            trimEndMs = 5_000L,
            chromaKey = ChromaKeySettings(
                enabled = true,
                keyColorArgb = 0xFF18A842L,
                tolerance = 0.34f,
                softness = 0.16f,
                backgroundImageUri = "file:///data/user/0/bg.jpg",
                backgroundImagePath = "/data/user/0/bg.jpg",
                backgroundFitMode = CanvasFitMode.FIT
            )
        )
        val encoded = TimelineProjectData.toJson(TimelineProjectData(videoClips = listOf(clip)))
        val decoded = TimelineProjectData.fromJson(encoded).videoClips.single().chromaKey
        assertTrue(decoded.enabled)
        assertTrue(decoded.hasBackgroundImage)
        assertEquals("/data/user/0/bg.jpg", decoded.backgroundImagePath)
        assertEquals("file:///data/user/0/bg.jpg", decoded.backgroundImageUri)
        assertEquals(CanvasFitMode.FIT, decoded.backgroundFitMode)

        val legacyJson = """{"videoClips":[{"id":"c1","assetId":"a1","sourceUri":"file:///tmp/a.mp4","displayName":"a.mp4","mediaType":"VIDEO","originalDurationMs":4000,"trimStartMs":0,"trimEndMs":4000,"chromaKey":{"enabled":true,"keyColorArgb":4278255360,"tolerance":0.25,"softness":0.1}}]}"""
        val legacyDecoded = TimelineProjectData.fromJson(legacyJson).videoClips.single().chromaKey
        assertTrue(legacyDecoded.enabled)
        assertFalse(legacyDecoded.hasBackgroundImage)
        assertNull(legacyDecoded.backgroundImagePath)
        assertEquals(CanvasFitMode.FILL, legacyDecoded.backgroundFitMode)
    }

    @Test
    fun `resolveDropInsertIndex moves clip 3 to 1 and clip 1 to 3 accurately`() {
        val spans = listOf(0f to 100f, 100f to 200f, 200f to 300f)
        // Drag clip 3 (index 2) left past clip 1 midpoint (50f)
        assertEquals(0, TimelineRangeGuards.resolveDropInsertIndex(draggedCenterDp = 30f, itemSpansDp = spans, fromIndex = 2))
        // Drag clip 3 left between clip 1 and clip 2 midpoints
        assertEquals(1, TimelineRangeGuards.resolveDropInsertIndex(draggedCenterDp = 120f, itemSpansDp = spans, fromIndex = 2))
        // Drag clip 3 slightly left (not past clip 2 midpoint 150f)
        assertEquals(2, TimelineRangeGuards.resolveDropInsertIndex(draggedCenterDp = 180f, itemSpansDp = spans, fromIndex = 2))
        // Drag clip 1 (index 0) right past clip 3 midpoint (250f)
        assertEquals(2, TimelineRangeGuards.resolveDropInsertIndex(draggedCenterDp = 280f, itemSpansDp = spans, fromIndex = 0))
    }

    @Test
    fun `reorderList moves element from index 2 to 0 without losing elements`() {
        val result = TimelineRangeGuards.reorderList(listOf("A", "B", "C"), fromIndex = 2, toIndex = 0)
        assertEquals(listOf("C", "A", "B"), result)
        val same = TimelineRangeGuards.reorderList(listOf("A", "B", "C"), fromIndex = 1, toIndex = 1)
        assertEquals(listOf("A", "B", "C"), same)
    }

    @Test
    fun `reorderAudioLaneBySequence moves split audio part 3 to start without overlap`() {
        val lane = listOf(
            AudioClipItem(id = "p1", assetId = "a1", displayName = "Part 1", sourceUri = "file:///a.m4a", originalDurationMs = 2_000L, startTimeMs = 1_000L),
            AudioClipItem(id = "p2", assetId = "a2", displayName = "Part 2", sourceUri = "file:///a.m4a", originalDurationMs = 3_000L, startTimeMs = 3_000L),
            AudioClipItem(id = "p3", assetId = "a3", displayName = "Part 3", sourceUri = "file:///a.m4a", originalDurationMs = 1_500L, startTimeMs = 6_000L)
        )
        val reordered = TimelineRangeGuards.reorderAudioLaneBySequence(laneClips = lane, fromId = "p3", toIndex = 0)
        assertEquals(listOf("p3", "p1", "p2"), reordered.map { it.id })
        assertEquals(1_000L, reordered[0].startTimeMs)
        assertEquals(2_500L, reordered[1].startTimeMs)
        assertEquals(4_500L, reordered[2].startTimeMs)
    }

    @Test
    fun `MediaUrlResolver blocks restricted platforms and allows direct media URLs`() {
        assertEquals("YouTube", MediaUrlResolver.detectRestrictedPlatform("https://youtu.be/abc123"))
        assertEquals("YouTube", MediaUrlResolver.detectRestrictedPlatform("https://www.youtube.com/watch?v=abc"))
        assertEquals("Instagram", MediaUrlResolver.detectRestrictedPlatform("https://www.instagram.com/reel/xyz/"))
        assertEquals("TikTok", MediaUrlResolver.detectRestrictedPlatform("https://www.tiktok.com/@u/video/1"))
        assertNull(MediaUrlResolver.detectRestrictedPlatform("https://example.com/media/sample.mp4"))
    }

    @Test
    fun `NoiseReductionFilter bypasses when disabled and attenuates low-level hiss while keeping speech`() {
        val sr = 44_100
        val filter = NoiseReductionFilter(sampleRate = sr, channelCount = 2)

        // Bypass at strength 0f leaves samples untouched
        val bypassFrame = floatArrayOf(1234f, -5678f)
        filter.processFrameInPlace(bypassFrame, 0f)
        assertEquals(1234f, bypassFrame[0], 0.001f)
        assertEquals(-5678f, bypassFrame[1], 0.001f)

        // Low-level steady hiss (~600 amplitude) should be significantly attenuated at strength 0.8f
        val noiseFilter = NoiseReductionFilter(sampleRate = sr, channelCount = 2)
        var rawNoiseSum = 0.0
        var outNoiseSum = 0.0
        val frame = FloatArray(2)
        for (i in 0 until sr / 2) {
            val sample = (sin(2.0 * PI * 300.0 * i / sr) * 600.0).toFloat()
            frame[0] = sample
            frame[1] = sample
            noiseFilter.processFrameInPlace(frame, 0.8f)
            if (i >= sr / 4) {
                rawNoiseSum += abs(sample.toDouble())
                outNoiseSum += abs(frame[0].toDouble())
            }
        }
        assertTrue("Expected noise to be attenuated by at least 50%, got ${outNoiseSum / rawNoiseSum}", outNoiseSum < rawNoiseSum * 0.5)

        // Loud voice-band tone (1 kHz at ~16000 amplitude) should stay strong (> 80%)
        val speechFilter = NoiseReductionFilter(sampleRate = sr, channelCount = 2)
        var rawSpeechSum = 0.0
        var outSpeechSum = 0.0
        for (i in 0 until sr / 2) {
            val sample = (sin(2.0 * PI * 1000.0 * i / sr) * 16_000.0).toFloat()
            frame[0] = sample
            frame[1] = sample
            speechFilter.processFrameInPlace(frame, 0.8f)
            if (i >= sr / 4) {
                rawSpeechSum += abs(sample.toDouble())
                outSpeechSum += abs(frame[0].toDouble())
            }
        }
        assertTrue("Expected speech signal to remain > 80%, got ${outSpeechSum / rawSpeechSum}", outSpeechSum > rawSpeechSum * 0.8)
    }

    @Test
    fun `VideoClipItem JSON round-trip preserves noise reduction settings with legacy defaults`() {
        val clip = VideoClipItem(
            id = "c_nr",
            assetId = "a1",
            sourceUri = "file:///tmp/talk.mp4",
            displayName = "talk.mp4",
            mediaType = MediaType.VIDEO,
            originalDurationMs = 5_000L,
            trimStartMs = 0L,
            trimEndMs = 5_000L,
            noiseReductionEnabled = true,
            noiseReductionStrength = 0.75f
        )
        val decoded = TimelineProjectData.fromJson(
            TimelineProjectData.toJson(TimelineProjectData(videoClips = listOf(clip)))
        ).videoClips.single()
        assertTrue(decoded.noiseReductionEnabled)
        assertEquals(0.75f, decoded.noiseReductionStrength, 0.001f)

        val legacyJson = """{"videoClips":[{"id":"c1","assetId":"a1","sourceUri":"file:///tmp/a.mp4","displayName":"a.mp4","mediaType":"VIDEO","originalDurationMs":4000,"trimStartMs":0,"trimEndMs":4000}]}"""
        val legacyDecoded = TimelineProjectData.fromJson(legacyJson).videoClips.single()
        assertFalse(legacyDecoded.noiseReductionEnabled)
        assertEquals(0.5f, legacyDecoded.noiseReductionStrength, 0.001f)
    }

    @Test
    fun `FrameSanityGuard rejects pink and neon-green corrupt buffers while accepting real video frames`() {
        val pastelPink = IntArray(144) { 0xFFFFB5FF.toInt() }
        assertTrue(FrameSanityGuard.isLikelyCorruptFrame(pastelPink))

        val hotMagenta = IntArray(144) { 0xFFFF00FF.toInt() }
        assertTrue(FrameSanityGuard.isLikelyCorruptFrame(hotMagenta))

        val neonGreen = IntArray(144) { 0xFF00FF00.toInt() }
        assertTrue(FrameSanityGuard.isLikelyCorruptFrame(neonGreen))

        val transparent = IntArray(144) { 0x00000000 }
        assertTrue(FrameSanityGuard.isLikelyCorruptFrame(transparent))

        val realScene = IntArray(144) { i ->
            when {
                i % 3 == 0 -> 0xFF2C3E50.toInt()
                i % 3 == 1 -> 0xFFD9B89C.toInt()
                else -> 0xFF6B8E9F.toInt()
            }
        }
        assertFalse(FrameSanityGuard.isLikelyCorruptFrame(realScene))

        // Green screen with a foreground subject should still be accepted
        val greenScreenWithSubject = IntArray(144) { i ->
            if (i in 45..95) 0xFFD9A688.toInt() else 0xFF00E600.toInt()
        }
        assertFalse(FrameSanityGuard.isLikelyCorruptFrame(greenScreenWithSubject))
    }

    @Test
    fun `resolveLayerSpan and isLayerActiveAt support legacy full-clip and timed windows`() {
        // Legacy default (durationMs = 0L) covers the entire clip
        assertEquals(0L to 5_000L, TimelineRangeGuards.resolveLayerSpan(5_000L, 0L, 0L))
        assertTrue(TimelineRangeGuards.isLayerActiveAt(5_000L, 0L, 0L, 0L))
        assertTrue(TimelineRangeGuards.isLayerActiveAt(5_000L, 0L, 0L, 2_500L))
        assertTrue(TimelineRangeGuards.isLayerActiveAt(5_000L, 0L, 0L, 5_000L))

        // Timed window [1250, 3250) inside a 5000ms clip
        assertEquals(1_250L to 2_000L, TimelineRangeGuards.resolveLayerSpan(5_000L, 1_250L, 2_000L))
        assertFalse(TimelineRangeGuards.isLayerActiveAt(5_000L, 1_250L, 2_000L, 1_249L))
        assertTrue(TimelineRangeGuards.isLayerActiveAt(5_000L, 1_250L, 2_000L, 1_250L))
        assertTrue(TimelineRangeGuards.isLayerActiveAt(5_000L, 1_250L, 2_000L, 3_249L))
        assertFalse(TimelineRangeGuards.isLayerActiveAt(5_000L, 1_250L, 2_000L, 3_250L))

        // Overflowing window clamps cleanly to clip duration and stays active at clip end boundary
        assertEquals(4_000L to 1_000L, TimelineRangeGuards.resolveLayerSpan(5_000L, 4_000L, 3_000L))
        assertTrue(TimelineRangeGuards.isLayerActiveAt(5_000L, 4_000L, 3_000L, 5_000L))
    }

    @Test
    fun `FilterSettings and MaskSettings JSON round-trip preserves timing and legacy defaults`() {
        val clip = VideoClipItem(
            id = "c_timed",
            assetId = "a1",
            sourceUri = "file:///tmp/demo.mp4",
            displayName = "demo.mp4",
            mediaType = MediaType.VIDEO,
            originalDurationMs = 8_000L,
            trimStartMs = 0L,
            trimEndMs = 8_000L,
            filter = com.example.domain.model.FilterSettings(
                preset = com.example.domain.model.VideoFilterPreset.WARM,
                intensity = 0.8f,
                startOffsetMs = 1_250L,
                durationMs = 2_400L
            ),
            mask = com.example.domain.model.MaskSettings(
                preset = com.example.domain.model.VideoMaskPreset.LINEAR,
                startOffsetMs = 2_000L,
                durationMs = 3_000L
            )
        )
        val decoded = TimelineProjectData.fromJson(
            TimelineProjectData.toJson(TimelineProjectData(videoClips = listOf(clip)))
        ).videoClips.single()
        assertEquals(1_250L, decoded.filter.startOffsetMs)
        assertEquals(2_400L, decoded.filter.durationMs)
        assertEquals(2_000L, decoded.mask.startOffsetMs)
        assertEquals(3_000L, decoded.mask.durationMs)

        // Legacy JSON missing startOffsetMs / durationMs defaults to 0L (full clip)
        val legacyJson = """{"videoClips":[{"id":"c_old","assetId":"a1","sourceUri":"file:///tmp/a.mp4","displayName":"a.mp4","mediaType":"VIDEO","originalDurationMs":4000,"trimStartMs":0,"trimEndMs":4000,"filter":{"preset":"WARM","intensity":0.9},"mask":{"preset":"LINEAR"}}]}"""
        val legacyDecoded = TimelineProjectData.fromJson(legacyJson).videoClips.single()
        assertEquals(0L, legacyDecoded.filter.startOffsetMs)
        assertEquals(0L, legacyDecoded.filter.durationMs)
        assertEquals(0L, legacyDecoded.mask.startOffsetMs)
        assertEquals(0L, legacyDecoded.mask.durationMs)
    }

    @Test
    fun `multi-layer filters masks and effects coexist independently and round-trip JSON`() {
        val baseClip = VideoClipItem(
            id = "clip_multi",
            assetId = "a1",
            sourceUri = "file:///tmp/multi.mp4",
            displayName = "multi.mp4",
            mediaType = MediaType.VIDEO,
            originalDurationMs = 12_000L,
            trimStartMs = 0L,
            trimEndMs = 12_000L
        )
        val clipWithLayers = baseClip
            .withFilters(
                listOf(
                    com.example.domain.model.FilterSettings(
                        id = "flt_1",
                        preset = com.example.domain.model.VideoFilterPreset.WARM,
                        intensity = 0.7f,
                        startOffsetMs = 1_000L,
                        durationMs = 3_000L
                    ),
                    com.example.domain.model.FilterSettings(
                        id = "flt_2",
                        preset = com.example.domain.model.VideoFilterPreset.VIVID,
                        intensity = 0.5f,
                        startOffsetMs = 2_500L,
                        durationMs = 4_000L
                    )
                )
            )
            .withMasks(
                listOf(
                    com.example.domain.model.MaskSettings(
                        id = "msk_1",
                        preset = com.example.domain.model.VideoMaskPreset.CIRCLE,
                        startOffsetMs = 0L,
                        durationMs = 4_000L
                    ),
                    com.example.domain.model.MaskSettings(
                        id = "msk_2",
                        preset = com.example.domain.model.VideoMaskPreset.LINEAR,
                        startOffsetMs = 5_000L,
                        durationMs = 3_000L
                    )
                )
            )
            .withEffects(
                listOf(
                    com.example.domain.model.EffectSettings(
                        id = "fx_1",
                        preset = com.example.domain.model.VideoEffectPreset.GLOW,
                        intensity = 0.6f,
                        startOffsetMs = 2_000L,
                        durationMs = 2_000L
                    ),
                    com.example.domain.model.EffectSettings(
                        id = "fx_2",
                        preset = com.example.domain.model.VideoEffectPreset.GLITCH,
                        intensity = 0.8f,
                        startOffsetMs = 6_000L,
                        durationMs = 3_000L
                    )
                )
            )

        assertEquals(2, clipWithLayers.effectiveFilters.size)
        assertEquals(2, clipWithLayers.effectiveMasks.size)
        assertEquals(2, clipWithLayers.effectiveEffects.size)

        // Check active time queries
        assertEquals(listOf("flt_1"), clipWithLayers.activeFiltersAt(1_500L).map { it.id })
        assertEquals(listOf("flt_1", "flt_2"), clipWithLayers.activeFiltersAt(3_000L).map { it.id })
        assertEquals(listOf("flt_2"), clipWithLayers.activeFiltersAt(5_000L).map { it.id })
        assertTrue(clipWithLayers.activeFiltersAt(8_000L).isEmpty())

        assertEquals(listOf("msk_1"), clipWithLayers.activeMasksAt(1_000L).map { it.id })
        assertTrue(clipWithLayers.activeMasksAt(4_500L).isEmpty())
        assertEquals(listOf("msk_2"), clipWithLayers.activeMasksAt(6_000L).map { it.id })

        assertEquals(listOf("fx_1"), clipWithLayers.activeEffectsAt(2_500L).map { it.id })
        assertEquals(listOf("fx_2"), clipWithLayers.activeEffectsAt(7_000L).map { it.id })

        // JSON round-trip preserves all layers with exact IDs and windows
        val decoded = TimelineProjectData.fromJson(
            TimelineProjectData.toJson(TimelineProjectData(videoClips = listOf(clipWithLayers)))
        ).videoClips.single()
        assertEquals(listOf("flt_1", "flt_2"), decoded.effectiveFilters.map { it.id })
        assertEquals(listOf("msk_1", "msk_2"), decoded.effectiveMasks.map { it.id })
        assertEquals(listOf("fx_1", "fx_2"), decoded.effectiveEffects.map { it.id })
        assertEquals(6_000L, decoded.effectiveEffects[1].startOffsetMs)

        // Legacy singular JSON migrates cleanly to 1-element lists with stable fallback IDs
        val legacyJson = """{"videoClips":[{"id":"leg","assetId":"a1","sourceUri":"file:///tmp/a.mp4","displayName":"a.mp4","mediaType":"VIDEO","originalDurationMs":6000,"trimStartMs":0,"trimEndMs":6000,"filter":{"preset":"COOL","intensity":0.7},"mask":{"preset":"CIRCLE"},"effect":{"preset":"GLOW","intensity":0.6,"startOffsetMs":1000,"durationMs":2000}}]}"""
        val legacyClip = TimelineProjectData.fromJson(legacyJson).videoClips.single()
        assertEquals(1, legacyClip.effectiveFilters.size)
        assertTrue(legacyClip.effectiveFilters.single().id.isNotBlank())
        assertEquals(com.example.domain.model.VideoFilterPreset.COOL, legacyClip.effectiveFilters.single().preset)
        assertEquals(1, legacyClip.effectiveMasks.size)
        assertTrue(legacyClip.effectiveMasks.single().id.isNotBlank())
        assertEquals(1, legacyClip.effectiveEffects.size)
        assertEquals(1_000L, legacyClip.effectiveEffects.single().startOffsetMs)
    }

    @Test
    fun `TimelineSelectionReducer enters Add Mode from bottom bar and targets clip at playhead`() {
        val clip1 = VideoClipItem(
            id = "c1",
            assetId = "a1",
            sourceUri = "file:///tmp/v1.mp4",
            displayName = "v1.mp4",
            mediaType = MediaType.VIDEO,
            originalDurationMs = 10_000L,
            trimStartMs = 0L,
            trimEndMs = 10_000L
        ).withEffects(
            listOf(
                com.example.domain.model.EffectSettings(
                    preset = com.example.domain.model.VideoEffectPreset.GLOW,
                    intensity = 0.65f,
                    startOffsetMs = 1_000L,
                    durationMs = 2_000L,
                    id = "fx_1"
                )
            )
        )
        val clip2 = VideoClipItem(
            id = "c2",
            assetId = "a2",
            sourceUri = "file:///tmp/v2.mp4",
            displayName = "v2.mp4",
            mediaType = MediaType.VIDEO,
            originalDurationMs = 8_000L,
            trimStartMs = 0L,
            trimEndMs = 8_000L
        )
        val timeline = TimelineProjectData(videoClips = listOf(clip1, clip2))
        val selectedFx1 = com.example.feature.editor.TimelineSelectionReducer.selectEffectForClip("c1", "fx_1", editPresetMode = true)

        // Playhead moved outside [1000..3000) -> bottom toolbar enters Add Mode (null layer ID)
        val outside = com.example.feature.editor.TimelineSelectionReducer.forTool(
            current = selectedFx1,
            tool = com.example.feature.editor.EditorToolTab.EFFECTS,
            timeline = timeline,
            playheadMs = 6_000L,
            preserveLayerSelection = false
        )
        assertEquals("c1", outside.selectedVideoClipId)
        assertNull(outside.selectedEffectLayerId)
        assertFalse(outside.isEffectPresetEditMode)

        // Playhead INSIDE [1000..3000) -> bottom toolbar STILL enters Add Mode so users can stack multiple effects
        val inside = com.example.feature.editor.TimelineSelectionReducer.forTool(
            current = selectedFx1,
            tool = com.example.feature.editor.EditorToolTab.EFFECTS,
            timeline = timeline,
            playheadMs = 2_000L,
            preserveLayerSelection = false
        )
        assertEquals("c1", inside.selectedVideoClipId)
        assertNull(inside.selectedEffectLayerId)
        assertFalse(inside.isEffectPresetEditMode)

        // Playhead moved into clip2 (12_500ms) -> targets clip2 instead of stale clip1
        val inClip2 = com.example.feature.editor.TimelineSelectionReducer.forTool(
            current = selectedFx1,
            tool = com.example.feature.editor.EditorToolTab.EFFECTS,
            timeline = timeline,
            playheadMs = 12_500L,
            preserveLayerSelection = false
        )
        assertEquals("c2", inClip2.selectedVideoClipId)
        assertNull(inClip2.selectedEffectLayerId)
        assertFalse(inClip2.isEffectPresetEditMode)

        // Quick-strip preserveLayerSelection keeps explicitly selected fx_1 and Edit Mode
        val preserved = com.example.feature.editor.TimelineSelectionReducer.forTool(
            current = selectedFx1,
            tool = com.example.feature.editor.EditorToolTab.EFFECTS,
            timeline = timeline,
            playheadMs = 6_000L,
            preserveLayerSelection = true
        )
        assertEquals("c1", preserved.selectedVideoClipId)
        assertEquals("fx_1", preserved.selectedEffectLayerId)
        assertTrue(preserved.isEffectPresetEditMode)

        // Just-added layer with editPresetMode = false stays in Add Mode when sliders adjust
        val justAdded = com.example.feature.editor.TimelineSelectionReducer.selectEffectForClip("c2", "fx_new", editPresetMode = false)
        assertEquals("fx_new", justAdded.selectedEffectLayerId)
        assertFalse(justAdded.isEffectPresetEditMode)
    }
}
