package com.snxz.vplay.player

import com.snxz.vplay.model.DecoderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderSelectionUtilsTest {

    @Test
    fun isSoftwareCodecName_recognizesAndroidAndGoogleCodecs() {
        assertTrue(DecoderSelectionUtils.isSoftwareCodecName("c2.android.avc.decoder"))
        assertTrue(DecoderSelectionUtils.isSoftwareCodecName("OMX.google.h264.decoder"))
        assertTrue(DecoderSelectionUtils.isSoftwareCodecName("c2.sec.sw.hevc.decoder"))
        assertTrue(DecoderSelectionUtils.isSoftwareCodecName("OMX.ffmpeg.avc.decoder"))

        assertFalse(DecoderSelectionUtils.isSoftwareCodecName("OMX.qcom.video.decoder.avc"))
        assertFalse(DecoderSelectionUtils.isSoftwareCodecName("c2.mtk.avc.decoder"))
    }

    @Test
    fun selectVideoDecoderIndices_ordersAndFiltersByDecoderMode() {
        // index 0 = HW, index 1 = SW, index 2 = HW2, index 3 = SW2
        val flags = listOf(false, true, false, true)

        assertEquals(
            listOf(0, 2, 1, 3),
            DecoderSelectionUtils.selectVideoDecoderIndices(flags, DecoderMode.AUTO, forceSoftwareFallback = false)
        )
        assertEquals(
            listOf(1, 3),
            DecoderSelectionUtils.selectVideoDecoderIndices(flags, DecoderMode.AUTO, forceSoftwareFallback = true)
        )
        assertEquals(
            listOf(1, 3),
            DecoderSelectionUtils.selectVideoDecoderIndices(flags, DecoderMode.SOFTWARE, forceSoftwareFallback = false)
        )
        assertEquals(
            listOf(0, 2),
            DecoderSelectionUtils.selectVideoDecoderIndices(flags, DecoderMode.HARDWARE, forceSoftwareFallback = false)
        )
    }

    @Test
    fun selectVideoDecoderIndices_fallsBackToAllWhenPreferredCategoryMissing() {
        val hwOnly = listOf(false, false)
        assertEquals(
            listOf(0, 1),
            DecoderSelectionUtils.selectVideoDecoderIndices(hwOnly, DecoderMode.SOFTWARE, forceSoftwareFallback = true)
        )

        val swOnly = listOf(true)
        assertEquals(
            listOf(0),
            DecoderSelectionUtils.selectVideoDecoderIndices(swOnly, DecoderMode.HARDWARE, forceSoftwareFallback = false)
        )
    }

    @Test
    fun isVideoDecoderFailure_detectsErrorCodesAndCapabilityMessages() {
        assertTrue(DecoderSelectionUtils.isVideoDecoderFailure(4001, null))
        assertTrue(DecoderSelectionUtils.isVideoDecoderFailure(4004, null))
        assertTrue(
            DecoderSelectionUtils.isVideoDecoderFailure(
                1000,
                "MediaCodecVideoRenderer error, index=0, format_supported=NO_EXCEEDS_CAPABILITIES"
            )
        )
        assertFalse(DecoderSelectionUtils.isVideoDecoderFailure(2001, "Source error: File not found"))
    }
}
