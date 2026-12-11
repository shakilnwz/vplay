package com.snxz.vplay.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Display
import android.view.Surface
import com.snxz.vplay.gl.CameraController
import com.snxz.vplay.model.ViewMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

class GyroTracker(
    context: Context,
    private val cameraController: CameraController
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    @Volatile
    var viewMode: ViewMode = ViewMode.VR180

    @Volatile
    var isPausedByUserInteraction: Boolean = false

    @Volatile
    var onPoseUpdated: (() -> Unit)? = null

    @Volatile
    private var isActive = false

    @Volatile
    private var cachedDisplayRotation: Int = Surface.ROTATION_0

    private var hasReference = false
    private var hasEmittedPose = false
    private var lastEmittedYawDeg = 0f
    private var lastEmittedPitchDeg = 0f
    private var lastEmittedRollDeg = 0f

    private var sensorThread: HandlerThread? = null
    private var sensorHandler: Handler? = null

    private val rawMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val refMatrix = FloatArray(9)
    private val relMatrix = FloatArray(9)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                updateDisplayRotation()
            }
        }
    }

    val isAvailable: Boolean
        get() = rotationSensor != null

    fun start() {
        val sensor = rotationSensor ?: return
        if (isActive) return

        val thread = HandlerThread("VPlay-Gyro", Process.THREAD_PRIORITY_MORE_FAVORABLE).apply {
            start()
        }
        val handler = Handler(thread.looper)
        sensorThread = thread
        sensorHandler = handler

        updateDisplayRotation()
        hasReference = false
        hasEmittedPose = false
        cameraController.requestGyroRecalibrate()
        displayManager.registerDisplayListener(displayListener, handler)
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME, handler)
        isActive = true
    }

    fun stop() {
        if (!isActive) return
        isActive = false
        sensorManager.unregisterListener(this)
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        sensorThread?.quitSafely()
        sensorThread = null
        sensorHandler = null
        hasReference = false
        hasEmittedPose = false
    }

    fun resetReference() {
        hasReference = false
        hasEmittedPose = false
        cameraController.requestGyroRecalibrate()
    }

    private fun updateDisplayRotation() {
        cachedDisplayRotation = runCatching {
            displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        }.getOrDefault(Surface.ROTATION_0)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!isActive || isPausedByUserInteraction) return
        if (event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR &&
            event.sensor.type != Sensor.TYPE_ROTATION_VECTOR
        ) {
            return
        }

        SensorManager.getRotationMatrixFromVector(rawMatrix, event.values)

        when (cachedDisplayRotation) {
            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
                rawMatrix,
                SensorManager.AXIS_Y,
                SensorManager.AXIS_MINUS_X,
                remappedMatrix
            )
            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
                rawMatrix,
                SensorManager.AXIS_MINUS_X,
                SensorManager.AXIS_MINUS_Y,
                remappedMatrix
            )
            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
                rawMatrix,
                SensorManager.AXIS_MINUS_Y,
                SensorManager.AXIS_X,
                remappedMatrix
            )
            else -> System.arraycopy(rawMatrix, 0, remappedMatrix, 0, 9)
        }

        if (!hasReference) {
            System.arraycopy(remappedMatrix, 0, refMatrix, 0, 9)
            hasReference = true
            hasEmittedPose = false
            return
        }

        // Compute relative rotation M = R_ref^T * R_curr (row-major 3x3)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                relMatrix[row * 3 + col] =
                    refMatrix[0 * 3 + row] * remappedMatrix[0 * 3 + col] +
                    refMatrix[1 * 3 + row] * remappedMatrix[1 * 3 + col] +
                    refMatrix[2 * 3 + row] * remappedMatrix[2 * 3 + col]
            }
        }

        // Extract YXZ Euler angles (M = Ry(yaw) * Rx(pitch) * Rz(roll))
        val sinPitch = (-relMatrix[5]).coerceIn(-1f, 1f)
        val pitchRad = asin(sinPitch)
        val cosPitch = sqrt((1f - sinPitch * sinPitch).coerceAtLeast(0f))

        val yawRad: Float
        val rollRad: Float
        if (abs(cosPitch) > 1e-3f) {
            yawRad = atan2(relMatrix[2], relMatrix[8])
            rollRad = atan2(relMatrix[3], relMatrix[4])
        } else {
            yawRad = atan2(-relMatrix[6], relMatrix[0])
            rollRad = 0f
        }

        val yawDeg = yawRad * RAD_TO_DEG
        val pitchDeg = pitchRad * RAD_TO_DEG
        val rollDeg = rollRad * RAD_TO_DEG

        if (hasEmittedPose &&
            abs(yawDeg - lastEmittedYawDeg) < DEADBAND_DEG &&
            abs(pitchDeg - lastEmittedPitchDeg) < DEADBAND_DEG &&
            abs(rollDeg - lastEmittedRollDeg) < DEADBAND_DEG
        ) {
            return
        }

        hasEmittedPose = true
        lastEmittedYawDeg = yawDeg
        lastEmittedPitchDeg = pitchDeg
        lastEmittedRollDeg = rollDeg

        cameraController.applyGyroDelta(
            deltaYawDeg = yawDeg,
            deltaPitchDeg = pitchDeg,
            deltaRollDeg = rollDeg,
            viewMode = viewMode
        )
        onPoseUpdated?.invoke()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
        private const val DEADBAND_DEG = 0.02f
    }
}
