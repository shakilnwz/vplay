package com.snxz.vplay.gl

import com.snxz.vplay.model.ViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class CameraControllerTest {

    @Test
    fun pinchZoom_clampsFovBetweenMinAndMax() {
        val controller = CameraController()
        assertEquals(CameraController.DEFAULT_FOV_DEG, controller.currentFovDeg, 1e-3f)

        // Zoom in aggressively -> clamped to MIN_FOV_DEG (30)
        var target = controller.onPinchZoom(10f)
        assertEquals(CameraController.MIN_FOV_DEG, target, 1e-3f)
        repeat(40) { controller.step(0.05f, ViewMode.VR360) }
        assertEquals(CameraController.MIN_FOV_DEG, controller.currentFovDeg, 0.2f)

        // Zoom out aggressively -> clamped to MAX_FOV_DEG (110)
        target = controller.onPinchZoom(0.01f)
        assertEquals(CameraController.MAX_FOV_DEG, target, 1e-3f)
        repeat(40) { controller.step(0.05f, ViewMode.VR360) }
        assertEquals(CameraController.MAX_FOV_DEG, controller.currentFovDeg, 0.2f)
    }

    @Test
    fun drag_clampsPitchAndYawPerViewMode() {
        val controller = CameraController()

        // Huge drag in VR180 -> yaw clamped to +/- 95, pitch clamped to +/- 85
        controller.onDrag(dxPx = 5000f, dyPx = 5000f, viewportHeightPx = 1000, viewMode = ViewMode.VR180)
        repeat(60) { controller.step(0.05f, ViewMode.VR180) }
        assertEquals(CameraController.MAX_180_YAW_DEG, controller.yawDeg, 0.5f)
        assertEquals(CameraController.MAX_PITCH_DEG, controller.pitchDeg, 0.5f)

        // Switch to FLAT -> clamps yaw to +/- 45
        controller.clampForMode(ViewMode.FLAT)
        assertEquals(CameraController.MAX_FLAT_YAW_DEG, controller.yawDeg, 0.5f)

        // VR360 allows yaw > 180
        controller.recenter()
        repeat(60) { controller.step(0.05f, ViewMode.VR360) }
        controller.onDrag(dxPx = 4000f, dyPx = 0f, viewportHeightPx = 1000, viewMode = ViewMode.VR360)
        repeat(60) { controller.step(0.05f, ViewMode.VR360) }
        assertTrue("Expected yaw > 180 in VR360, got ${controller.yawDeg}", controller.yawDeg > 180f)
    }

    @Test
    fun recenter_resetsAnglesAndFov() {
        val controller = CameraController()
        controller.onDrag(dxPx = 800f, dyPx = -400f, viewportHeightPx = 1000, viewMode = ViewMode.VR360)
        controller.onPinchZoom(1.8f)
        controller.onTwistRoll(25f)
        repeat(40) { controller.step(0.05f, ViewMode.VR360) }

        controller.recenter()
        repeat(60) { controller.step(0.05f, ViewMode.VR360) }

        assertEquals(0f, controller.yawDeg, 0.2f)
        assertEquals(0f, controller.pitchDeg, 0.2f)
        assertEquals(0f, controller.rollDeg, 0.2f)
        assertEquals(CameraController.DEFAULT_FOV_DEG, controller.currentFovDeg, 0.2f)
    }

    @Test
    fun buildViewMatrix_rotatesLeftObjectToCenterOnPositiveYaw() {
        val controller = CameraController()
        // Move yaw to +90 deg (camera turns left toward -X)
        controller.applyGyroDelta(deltaYawDeg = 90f, deltaPitchDeg = 0f, deltaRollDeg = 0f, viewMode = ViewMode.VR360)
        repeat(80) { controller.step(0.05f, ViewMode.VR360) }

        val m = FloatArray(16)
        controller.buildViewMatrix(m)

        // Transform world point (-10, 0, 0, 1) -> should become (0, 0, -10) in view space
        val x = -10f
        val y = 0f
        val z = 0f
        val vx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val vy = m[1] * x + m[5] * y + m[9] * z + m[13]
        val vz = m[2] * x + m[6] * y + m[10] * z + m[14]

        assertEquals(0f, vx, 0.2f)
        assertEquals(0f, vy, 0.2f)
        assertEquals(-10f, vz, 0.2f)
    }

    @Test
    fun gyroDelta_respectsDragBaseAndModeBounds() {
        val controller = CameraController()
        controller.onDrag(dxPx = 200f, dyPx = 0f, viewportHeightPx = 1000, viewMode = ViewMode.VR180)
        repeat(50) { controller.step(0.05f, ViewMode.VR180) }
        val baseYaw = controller.yawDeg

        controller.applyGyroDelta(deltaYawDeg = 10f, deltaPitchDeg = -5f, deltaRollDeg = 2f, viewMode = ViewMode.VR180)
        repeat(50) { controller.step(0.05f, ViewMode.VR180) }

        assertEquals(baseYaw + 10f, controller.yawDeg, 0.5f)
        assertEquals(-5f, controller.pitchDeg, 0.5f)
        assertEquals(2f, controller.rollDeg, 0.5f)
    }

    @Test
    fun isSettled_tracksMotionAndConvergence() {
        val controller = CameraController()
        assertTrue(controller.isSettled())

        controller.onDrag(dxPx = 300f, dyPx = 0f, viewportHeightPx = 1000, viewMode = ViewMode.VR360)
        controller.onFling(vxPxPerSec = 800f, vyPxPerSec = 0f, viewportHeightPx = 1000)
        assertFalse(controller.isSettled())

        repeat(200) { controller.step(0.05f, ViewMode.VR360) }
        assertTrue("Expected controller to settle after convergence", controller.isSettled())

        controller.recenter()
        assertFalse(controller.isSettled())
        repeat(200) { controller.step(0.05f, ViewMode.VR360) }
        assertTrue(controller.isSettled())
    }

    @Test
    fun buildViewMatrix_matchesExplicitMatrixMultiplicationAcrossAllAxes() {
        val controller = CameraController()
        controller.applyGyroDelta(
            deltaYawDeg = 37f,
            deltaPitchDeg = -22f,
            deltaRollDeg = 14f,
            viewMode = ViewMode.VR360
        )

        val closedForm = FloatArray(16)
        var settled = false
        repeat(200) {
            settled = controller.stepAndBuildViewMatrix(0.05f, ViewMode.VR360, closedForm)
        }
        assertTrue(settled)

        val degToRad = (PI / 180.0).toFloat()
        val cy = cos(-controller.yawDeg * degToRad)
        val sy = sin(-controller.yawDeg * degToRad)
        val cp = cos(-controller.pitchDeg * degToRad)
        val sp = sin(-controller.pitchDeg * degToRad)
        val cr = cos(-controller.rollDeg * degToRad)
        val sr = sin(-controller.rollDeg * degToRad)

        val ry = floatArrayOf(
            cy, 0f, -sy, 0f,
            0f, 1f, 0f, 0f,
            sy, 0f, cy, 0f,
            0f, 0f, 0f, 1f
        )
        val rx = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, cp, sp, 0f,
            0f, -sp, cp, 0f,
            0f, 0f, 0f, 1f
        )
        val rz = floatArrayOf(
            cr, sr, 0f, 0f,
            -sr, cr, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )

        val rxRy = FloatArray(16)
        val expected = FloatArray(16)
        CameraController.multiplyColumnMajor(rxRy, rx, ry)
        CameraController.multiplyColumnMajor(expected, rz, rxRy)

        for (i in 0 until 16) {
            assertEquals("Mismatch at index $i", expected[i], closedForm[i], 1e-5f)
        }
    }
}
