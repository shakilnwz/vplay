package com.snxz.vplay.player

import com.snxz.vplay.model.DecoderMode

object DecoderSelectionUtils {
    private val DECODER_ERROR_CODES = setOf(
        4001, // PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
        4002, // PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED
        4003, // PlaybackException.ERROR_CODE_DECODING_FAILED
        4004, // PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
        4005  // PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
    )

    fun isSoftwareCodecName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("c2.android.") ||
            lower.startsWith("omx.google.") ||
            lower.contains(".sw.") ||
            lower.contains("ffmpeg")
    }

    /**
     * Selects and orders indices into the available codec list according to [mode] and
     * [forceSoftwareFallback]. Never drops all decoders if the preferred category is absent.
     */
    fun selectVideoDecoderIndices(
        isSoftwareList: List<Boolean>,
        mode: DecoderMode,
        forceSoftwareFallback: Boolean
    ): List<Int> {
        if (isSoftwareList.isEmpty()) return emptyList()

        val swIndices = isSoftwareList.indices.filter { isSoftwareList[it] }
        val hwIndices = isSoftwareList.indices.filter { !isSoftwareList[it] }

        return when {
            forceSoftwareFallback || mode == DecoderMode.SOFTWARE -> {
                swIndices.ifEmpty { isSoftwareList.indices.toList() }
            }
            mode == DecoderMode.HARDWARE -> {
                hwIndices.ifEmpty { isSoftwareList.indices.toList() }
            }
            else -> {
                // AUTO: try hardware decoders first, then software fallback decoders
                hwIndices + swIndices
            }
        }
    }

    fun isVideoDecoderFailure(errorCode: Int, message: String?): Boolean {
        if (errorCode in DECODER_ERROR_CODES) return true
        if (message.isNullOrBlank()) return false
        return message.contains("NO_EXCEEDS_CAPABILITIES", ignoreCase = true) ||
            message.contains("EXCEEDS_CAPABILITIES", ignoreCase = true) ||
            message.contains("MediaCodecVideoRenderer", ignoreCase = true) ||
            message.contains("DecoderInitializationException", ignoreCase = true)
    }
}
