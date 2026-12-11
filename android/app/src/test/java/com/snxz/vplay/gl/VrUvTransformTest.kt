package com.snxz.vplay.gl

import com.snxz.vplay.model.SbsFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VrUvTransformTest {

    private fun identityMatrix(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )

    private fun yFlipMatrix(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, -1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 1f, 0f, 1f
    )

    @Test
    fun monoIdentity_mapsFullRangeAndUnitTexelSteps() {
        val transform = VrUvTransform()
        transform.compute(
            stMatrix = identityMatrix(),
            isSbs = false,
            sbsFormat = SbsFormat.HORIZONTAL,
            invertStereo = false,
            videoWidth = 1920,
            videoHeight = 1080
        )

        assertEquals(1f, transform.basis0X, 1e-6f)
        assertEquals(0f, transform.basis0Y, 1e-6f)
        assertEquals(0f, transform.basis1X, 1e-6f)
        assertEquals(1f, transform.basis1Y, 1e-6f)
        assertEquals(0f, transform.offsetX, 1e-6f)
        assertEquals(0f, transform.offsetY, 1e-6f)

        assertEquals(0.0005f, transform.uvMinX, 1e-6f)
        assertEquals(0.0005f, transform.uvMinY, 1e-6f)
        assertEquals(0.9995f, transform.uvMaxX, 1e-6f)
        assertEquals(0.9995f, transform.uvMaxY, 1e-6f)

        assertEquals(1f / 1920f, transform.stepXX, 1e-6f)
        assertEquals(0f, transform.stepXY, 1e-6f)
        assertEquals(0f, transform.stepYX, 1e-6f)
        assertEquals(1f / 1080f, transform.stepYY, 1e-6f)
    }

    @Test
    fun horizontalSbs_yFlip_keepsEyeBoundsStrictlyInsideOwnHalf() {
        val transform = VrUvTransform()

        // Left eye (invertStereo = false)
        transform.compute(
            stMatrix = yFlipMatrix(),
            isSbs = true,
            sbsFormat = SbsFormat.HORIZONTAL,
            invertStereo = false,
            videoWidth = 3840,
            videoHeight = 1920
        )

        assertEquals(0.5f, transform.basis0X, 1e-6f)
        assertEquals(-1f, transform.basis1Y, 1e-6f)
        assertEquals(0f, transform.offsetX, 1e-6f)
        assertEquals(1f, transform.offsetY, 1e-6f)

        assertEquals(0.00025f, transform.uvMinX, 1e-6f)
        assertEquals(0.49975f, transform.uvMaxX, 1e-6f)
        assertTrue(transform.uvMaxX < 0.5f)
        assertEquals(0.0005f, transform.uvMinY, 1e-6f)
        assertEquals(0.9995f, transform.uvMaxY, 1e-6f)

        // Step X in half-width eye = (0.5 / 1920) = 1 / 3840
        assertEquals(1f / 3840f, transform.stepXX, 1e-6f)
        assertEquals(0f, transform.stepXY, 1e-6f)
        assertEquals(0f, transform.stepYX, 1e-6f)
        assertEquals(-1f / 1920f, transform.stepYY, 1e-6f)

        // Swapped right eye (invertStereo = true)
        transform.compute(
            stMatrix = yFlipMatrix(),
            isSbs = true,
            sbsFormat = SbsFormat.HORIZONTAL,
            invertStereo = true,
            videoWidth = 3840,
            videoHeight = 1920
        )

        assertEquals(0.50025f, transform.uvMinX, 1e-6f)
        assertEquals(0.99975f, transform.uvMaxX, 1e-6f)
        assertTrue(transform.uvMinX > 0.5f)
        assertEquals(1f / 3840f, transform.stepXX, 1e-6f)
        assertEquals(-1f / 1920f, transform.stepYY, 1e-6f)
    }

    @Test
    fun verticalSbs_yFlip_mapsTopAndBottomEyeBoundsCorrectly() {
        val transform = VrUvTransform()

        // Non-swapped (eye v in [0, 1] -> [0, 0.5] before Y-flip -> [0.5, 1.0] after Y-flip)
        transform.compute(
            stMatrix = yFlipMatrix(),
            isSbs = true,
            sbsFormat = SbsFormat.VERTICAL,
            invertStereo = false,
            videoWidth = 2880,
            videoHeight = 2880
        )

        assertEquals(0.0005f, transform.uvMinX, 1e-6f)
        assertEquals(0.9995f, transform.uvMaxX, 1e-6f)
        assertEquals(0.50025f, transform.uvMinY, 1e-6f)
        assertEquals(0.99975f, transform.uvMaxY, 1e-6f)
        assertTrue(transform.uvMinY > 0.5f)
        assertEquals(1f / 2880f, transform.stepXX, 1e-6f)
        assertEquals(-1f / 2880f, transform.stepYY, 1e-6f)

        // Swapped (eye v in [0, 1] -> [0.5, 1.0] before Y-flip -> [0, 0.5] after Y-flip)
        transform.compute(
            stMatrix = yFlipMatrix(),
            isSbs = true,
            sbsFormat = SbsFormat.VERTICAL,
            invertStereo = true,
            videoWidth = 2880,
            videoHeight = 2880
        )

        assertEquals(0.00025f, transform.uvMinY, 1e-6f)
        assertEquals(0.49975f, transform.uvMaxY, 1e-6f)
        assertTrue(transform.uvMaxY < 0.5f)
        assertEquals(-1f / 2880f, transform.stepYY, 1e-6f)
    }

    @Test
    fun rotatedStMatrixWithCrop_producesValidBoundsAndRotatedSteps() {
        // 90-degree rotation in column-major stMatrix:
        // col 0 = (0, 1), col 1 = (-1, 0), trans = (1, 0)
        // Plus slight symmetric crop: scale = 0.9, offset shifts inside [0.05..0.95]
        val rot90Crop = floatArrayOf(
            0f, 0.9f, 0f, 0f,
            -0.9f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0.95f, 0.05f, 0f, 1f
        )

        val transform = VrUvTransform()
        transform.compute(
            stMatrix = rot90Crop,
            isSbs = true,
            sbsFormat = SbsFormat.HORIZONTAL,
            invertStereo = false,
            videoWidth = 1000,
            videoHeight = 500
        )

        assertTrue(transform.uvMinX <= transform.uvMaxX)
        assertTrue(transform.uvMinY <= transform.uvMaxY)

        // Corner (0.0005, 0.0005) -> tx = 0.95 - 0.9*0.0005, ty = 0.05 + 0.9*0.5*0.0005
        // Corner (0.9995, 0.9995) -> tx = 0.95 - 0.9*0.9995, ty = 0.05 + 0.9*0.5*0.9995
        assertEquals(0.95f - 0.9f * 0.9995f, transform.uvMinX, 1e-5f)
        assertEquals(0.95f - 0.9f * 0.0005f, transform.uvMaxX, 1e-5f)
        assertEquals(0.05f + 0.45f * 0.0005f, transform.uvMinY, 1e-5f)
        assertEquals(0.05f + 0.45f * 0.9995f, transform.uvMaxY, 1e-5f)

        // Rotated steps match directional corner deltas divided by eye size (500 x 500)
        assertEquals(0f, transform.stepXX, 1e-6f)
        assertEquals(0.45f / 500f, transform.stepXY, 1e-6f)
        assertEquals(-0.9f / 500f, transform.stepYX, 1e-6f)
        assertEquals(0f, transform.stepYY, 1e-6f)
    }
}
