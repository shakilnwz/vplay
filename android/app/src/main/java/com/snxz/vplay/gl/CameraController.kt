package com.snxz.vplay.gl

import com.snxz.vplay.model.ViewMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

class CameraController {
    @Volatile
    var currentFovDeg: Float = DEFAULT_FOV_DEG
        private set

    var yawDeg: Float = 0f
        private set
    var pitchDeg: Float = 0f
        private set
    var rollDeg: Float = 0f
        private set

    private var targetYawDeg: Float = 0f
    private var targetPitchDeg: Float = 0f
    private var targetRollDeg: Float = 0f
    private var targetFovDeg: Float = DEFAULT_FOV_DEG

    private var velYawDegPerSec: Float = 0f
    private var velPitchDegPerSec: Float = 0f

    private var gyroBaseYawDeg: Float = 0f
    private var gyroBasePitchDeg: Float = 0f
    private var gyroBaseRollDeg: Float = 0f
    private var needsGyroBaseReset: Boolean = true

    @Synchronized
    fun onDrag(dxPx: Float, dyPx: Float, viewportHeightPx: Int, viewMode: ViewMode) {
        if (viewportHeightPx <= 0) return
        velYawDegPerSec = 0f
        velPitchDegPerSec = 0f

        val degreesPerPx = (currentFovDeg / viewportHeightPx.toFloat()) * DRAG_SENSITIVITY
        targetYawDeg += dxPx * degreesPerPx
        targetPitchDeg += dyPx * degreesPerPx
        clampTargets(viewMode)
        captureGyroBase()
    }

    @Synchronized
    fun onFling(vxPxPerSec: Float, vyPxPerSec: Float, viewportHeightPx: Int) {
        if (viewportHeightPx <= 0) return
        val degreesPerPx = (currentFovDeg / viewportHeightPx.toFloat()) * DRAG_SENSITIVITY
        velYawDegPerSec = (vxPxPerSec * degreesPerPx * 0.45f).coerceIn(-MAX_FLING_DEG_PER_SEC, MAX_FLING_DEG_PER_SEC)
        velPitchDegPerSec = (vyPxPerSec * degreesPerPx * 0.45f).coerceIn(-MAX_FLING_DEG_PER_SEC, MAX_FLING_DEG_PER_SEC)
    }

    @Synchronized
    fun onPinchZoom(scaleFactor: Float): Float {
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return targetFovDeg
        targetFovDeg = (targetFovDeg / scaleFactor).coerceIn(MIN_FOV_DEG, MAX_FOV_DEG)
        return targetFovDeg
    }

    @Synchronized
    fun onTwistRoll(deltaAngleDeg: Float) {
        if (!deltaAngleDeg.isFinite()) return
        targetRollDeg = normalizeAngle(targetRollDeg + deltaAngleDeg)
        captureGyroBase()
    }

    @Synchronized
    fun applyGyroDelta(deltaYawDeg: Float, deltaPitchDeg: Float, deltaRollDeg: Float, viewMode: ViewMode) {
        if (needsGyroBaseReset) {
            gyroBaseYawDeg = targetYawDeg
            gyroBasePitchDeg = targetPitchDeg
            gyroBaseRollDeg = targetRollDeg
            needsGyroBaseReset = false
        }
        targetYawDeg = gyroBaseYawDeg + deltaYawDeg
        targetPitchDeg = gyroBasePitchDeg + deltaPitchDeg
        targetRollDeg = gyroBaseRollDeg + deltaRollDeg
        clampTargets(viewMode)
    }

    @Synchronized
    fun requestGyroRecalibrate() {
        needsGyroBaseReset = true
    }

    @Synchronized
    fun clampForMode(viewMode: ViewMode) {
        clampTargets(viewMode)
        yawDeg = clampYawForMode(yawDeg, viewMode)
        pitchDeg = pitchDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
    }

    @Synchronized
    fun recenter() {
        velYawDegPerSec = 0f
        velPitchDegPerSec = 0f
        targetYawDeg = 0f
        targetPitchDeg = 0f
        targetRollDeg = 0f
        targetFovDeg = DEFAULT_FOV_DEG
        captureGyroBase()
    }

    @Synchronized
    fun step(dtSec: Float, viewMode: ViewMode) {
        val dt = dtSec.coerceIn(0f, 0.1f)
        if (dt <= 0f) return

        if (abs(velYawDegPerSec) > 0.05f || abs(velPitchDegPerSec) > 0.05f) {
            targetYawDeg += velYawDegPerSec * dt
            targetPitchDeg += velPitchDegPerSec * dt
            clampTargets(viewMode)
            val inertiaDecay = exp(-FLING_FRICTION * dt)
            velYawDegPerSec *= inertiaDecay
            velPitchDegPerSec *= inertiaDecay
            if (abs(velYawDegPerSec) < 0.1f) velYawDegPerSec = 0f
            if (abs(velPitchDegPerSec) < 0.1f) velPitchDegPerSec = 0f
            captureGyroBase()
        }

        val alpha = 1f - exp(-DAMPING_SPEED * dt)
        yawDeg += (targetYawDeg - yawDeg) * alpha
        pitchDeg += (targetPitchDeg - pitchDeg) * alpha
        rollDeg += shortestAngleDelta(rollDeg, targetRollDeg) * alpha
        currentFovDeg += (targetFovDeg - currentFovDeg) * alpha

        if (abs(targetYawDeg - yawDeg) < 0.001f) yawDeg = targetYawDeg
        if (abs(targetPitchDeg - pitchDeg) < 0.001f) pitchDeg = targetPitchDeg
        if (abs(shortestAngleDelta(rollDeg, targetRollDeg)) < 0.001f) rollDeg = targetRollDeg
        if (abs(targetFovDeg - currentFovDeg) < 0.001f) currentFovDeg = targetFovDeg
    }

    @Synchronized
    fun isSettled(): Boolean {
        return abs(velYawDegPerSec) < 0.05f &&
            abs(velPitchDegPerSec) < 0.05f &&
            abs(targetYawDeg - yawDeg) < 0.01f &&
            abs(targetPitchDeg - pitchDeg) < 0.01f &&
            abs(shortestAngleDelta(rollDeg, targetRollDeg)) < 0.01f &&
            abs(targetFovDeg - currentFovDeg) < 0.01f
    }

    /**
     * Builds the OpenGL column-major 4x4 View Matrix = Rz(-roll) * Rx(-pitch) * Ry(-yaw).
     */
    @Synchronized
    fun buildViewMatrix(outMatrix: FloatArray) {
        require(outMatrix.size >= 16)
        val yawRad = -yawDeg * DEG_TO_RAD
        val pitchRad = -pitchDeg * DEG_TO_RAD
        val rollRad = -rollDeg * DEG_TO_RAD

        val cy = cos(yawRad)
        val sy = sin(yawRad)
        val cp = cos(pitchRad)
        val sp = sin(pitchRad)
        val cr = cos(rollRad)
        val sr = sin(rollRad)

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
        multiplyColumnMajor(rxRy, rx, ry)
        multiplyColumnMajor(outMatrix, rz, rxRy)
    }

    private fun captureGyroBase() {
        gyroBaseYawDeg = targetYawDeg
        gyroBasePitchDeg = targetPitchDeg
        gyroBaseRollDeg = targetRollDeg
        needsGyroBaseReset = true
    }

    private fun clampTargets(viewMode: ViewMode) {
        targetPitchDeg = targetPitchDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
        targetYawDeg = clampYawForMode(targetYawDeg, viewMode)
    }

    private fun clampYawForMode(yaw: Float, viewMode: ViewMode): Float {
        return when (viewMode) {
            ViewMode.VR360 -> yaw
            ViewMode.VR180 -> yaw.coerceIn(-MAX_180_YAW_DEG, MAX_180_YAW_DEG)
            ViewMode.FLAT -> yaw.coerceIn(-MAX_FLAT_YAW_DEG, MAX_FLAT_YAW_DEG)
        }
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }

    private fun shortestAngleDelta(from: Float, to: Float): Float {
        return normalizeAngle(to - from)
    }

    companion object {
        const val DEFAULT_FOV_DEG = 75f
        const val MIN_FOV_DEG = 30f
        const val MAX_FOV_DEG = 110f
        const val MIN_PITCH_DEG = -85f
        const val MAX_PITCH_DEG = 85f
        const val MAX_180_YAW_DEG = 95f
        const val MAX_FLAT_YAW_DEG = 45f

        private const val DRAG_SENSITIVITY = 1.05f
        private const val DAMPING_SPEED = 14f
        private const val FLING_FRICTION = 5.5f
        private const val MAX_FLING_DEG_PER_SEC = 240f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()

        fun multiplyColumnMajor(out: FloatArray, lhs: FloatArray, rhs: FloatArray) {
            for (col in 0 until 4) {
                val c4 = col * 4
                val r0 = rhs[c4]
                val r1 = rhs[c4 + 1]
                val r2 = rhs[c4 + 2]
                val r3 = rhs[c4 + 3]

                out[c4] = lhs[0] * r0 + lhs[4] * r1 + lhs[8] * r2 + lhs[12] * r3
                out[c4 + 1] = lhs[1] * r0 + lhs[5] * r1 + lhs[9] * r2 + lhs[13] * r3
                out[c4 + 2] = lhs[2] * r0 + lhs[6] * r1 + lhs[10] * r2 + lhs[14] * r3
                out[c4 + 3] = lhs[3] * r0 + lhs[7] * r1 + lhs[11] * r2 + lhs[15] * r3
            }
        }
    }
}
