package com.snxz.vplay.gl

import com.snxz.vplay.model.SbsFormat
import kotlin.math.max
import kotlin.math.min

/**
 * Pre-composes SBS eye cropping, stereo eye swap, [SurfaceTexture] transform matrix,
 * eye-boundary clamp rectangle, and texel step vectors on the CPU so the fragment
 * shader can sample directly without per-pixel matrix multiplies or branches.
 */
class VrUvTransform {
    var basis0X: Float = 1f
        private set
    var basis0Y: Float = 0f
        private set
    var basis1X: Float = 0f
        private set
    var basis1Y: Float = 1f
        private set
    var offsetX: Float = 0f
        private set
    var offsetY: Float = 0f
        private set

    var uvMinX: Float = EDGE_EPSILON
        private set
    var uvMinY: Float = EDGE_EPSILON
        private set
    var uvMaxX: Float = 1f - EDGE_EPSILON
        private set
    var uvMaxY: Float = 1f - EDGE_EPSILON
        private set

    var stepXX: Float = 1f / 1920f
        private set
    var stepXY: Float = 0f
        private set
    var stepYX: Float = 0f
        private set
    var stepYY: Float = 1f / 1080f
        private set

    fun compute(
        stMatrix: FloatArray,
        isSbs: Boolean,
        sbsFormat: SbsFormat,
        invertStereo: Boolean,
        videoWidth: Int,
        videoHeight: Int
    ) {
        require(stMatrix.size >= 16) { "stMatrix must have at least 16 elements" }

        val sbsScaleX = if (isSbs && sbsFormat == SbsFormat.HORIZONTAL) 0.5f else 1f
        val sbsScaleY = if (isSbs && sbsFormat == SbsFormat.VERTICAL) 0.5f else 1f
        val sbsOffsetX = if (isSbs && sbsFormat == SbsFormat.HORIZONTAL && invertStereo) 0.5f else 0f
        val sbsOffsetY = if (isSbs && sbsFormat == SbsFormat.VERTICAL && invertStereo) 0.5f else 0f

        // Column-major 4x4 stMatrix affine terms applied after SBS eye crop.
        val m0 = stMatrix[0]
        val m1 = stMatrix[1]
        val m4 = stMatrix[4]
        val m5 = stMatrix[5]
        val m12 = stMatrix[12]
        val m13 = stMatrix[13]

        basis0X = m0 * sbsScaleX
        basis0Y = m1 * sbsScaleX
        basis1X = m4 * sbsScaleY
        basis1Y = m5 * sbsScaleY
        offsetX = m0 * sbsOffsetX + m4 * sbsOffsetY + m12
        offsetY = m1 * sbsOffsetX + m5 * sbsOffsetY + m13

        val lo = EDGE_EPSILON
        val hi = 1f - EDGE_EPSILON

        val tx00 = basis0X * lo + basis1X * lo + offsetX
        val ty00 = basis0Y * lo + basis1Y * lo + offsetY

        val tx10 = basis0X * hi + basis1X * lo + offsetX
        val ty10 = basis0Y * hi + basis1Y * lo + offsetY

        val tx01 = basis0X * lo + basis1X * hi + offsetX
        val ty01 = basis0Y * lo + basis1Y * hi + offsetY

        val tx11 = basis0X * hi + basis1X * hi + offsetX
        val ty11 = basis0Y * hi + basis1Y * hi + offsetY

        uvMinX = min(min(tx00, tx10), min(tx01, tx11))
        uvMinY = min(min(ty00, ty10), min(ty01, ty11))
        uvMaxX = max(max(tx00, tx10), max(tx01, tx11))
        uvMaxY = max(max(ty00, ty10), max(ty01, ty11))

        val rawW = if (videoWidth > 0) videoWidth.toFloat() else DEFAULT_WIDTH
        val rawH = if (videoHeight > 0) videoHeight.toFloat() else DEFAULT_HEIGHT
        val eyeW = if (isSbs && sbsFormat == SbsFormat.HORIZONTAL) (rawW * 0.5f).coerceAtLeast(1f) else rawW
        val eyeH = if (isSbs && sbsFormat == SbsFormat.VERTICAL) (rawH * 0.5f).coerceAtLeast(1f) else rawH

        val invEyeW = 1f / eyeW
        val invEyeH = 1f / eyeH

        stepXX = basis0X * invEyeW
        stepXY = basis0Y * invEyeW
        stepYX = basis1X * invEyeH
        stepYY = basis1Y * invEyeH
    }

    companion object {
        const val EDGE_EPSILON = 0.0005f
        private const val DEFAULT_WIDTH = 1920f
        private const val DEFAULT_HEIGHT = 1080f
    }
}
