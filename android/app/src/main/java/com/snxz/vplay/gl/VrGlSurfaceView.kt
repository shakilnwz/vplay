package com.snxz.vplay.gl

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.Surface
import android.view.VelocityTracker
import android.view.ViewConfiguration
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.ViewMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

@SuppressLint("ViewConstructor")
class VrGlSurfaceView(
    context: Context,
    val cameraController: CameraController,
    onSurfaceReady: (Surface) -> Unit,
    onRenderError: (String) -> Unit
) : GLSurfaceView(context) {

    val renderer: VrRenderer = VrRenderer(
        cameraController = cameraController,
        onSurfaceReady = onSurfaceReady,
        onRenderError = onRenderError
    )

    var isUiLocked: Boolean = false
    var onSingleTap: (() -> Unit)? = null
    var onDoubleTapSeek: ((Long) -> Unit)? = null
    var onDoubleTapCenter: (() -> Unit)? = null
    var onFovChanged: ((Float) -> Unit)? = null
    var onUserDragStarted: (() -> Unit)? = null
    var onUserDragEnded: (() -> Unit)? = null

    private var velocityTracker: VelocityTracker? = null
    private var isDragging = false
    private var isTwoFingerGesture = false
    private var prevX = 0f
    private var prevY = 0f
    private var prevPinchDist = 0f
    private var prevPinchAngleDeg = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap?.invoke()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isUiLocked) return false
                val w = width.coerceAtLeast(1).toFloat()
                val relX = e.x / w
                when {
                    relX <= 0.22f -> onDoubleTapSeek?.invoke(-15_000L)
                    relX >= 0.78f -> onDoubleTapSeek?.invoke(15_000L)
                    else -> onDoubleTapCenter?.invoke()
                }
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        renderer.requestRenderCallback = { requestRender() }
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun updateSettings(
        viewMode: ViewMode,
        isSbs: Boolean,
        sbsFormat: SbsFormat,
        invertStereo: Boolean,
        videoWidth: Int,
        videoHeight: Int,
        sharpness: Float,
        vividColor: Boolean
    ) {
        val changed = renderer.viewMode != viewMode ||
            renderer.isSbs != isSbs ||
            renderer.sbsFormat != sbsFormat ||
            renderer.invertStereo != invertStereo ||
            renderer.videoWidth != videoWidth ||
            renderer.videoHeight != videoHeight ||
            renderer.sharpness != sharpness ||
            renderer.vividColor != vividColor

        renderer.viewMode = viewMode
        renderer.isSbs = isSbs
        renderer.sbsFormat = sbsFormat
        renderer.invertStereo = invertStereo
        renderer.videoWidth = videoWidth
        renderer.videoHeight = videoHeight
        renderer.sharpness = sharpness
        renderer.vividColor = vividColor

        if (changed) {
            requestRender()
        }
    }

    fun recenterView() {
        cameraController.recenter()
        requestRender()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isUiLocked) {
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                onSingleTap?.invoke()
            }
            return true
        }

        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                isDragging = false
                isTwoFingerGesture = false
                prevX = event.x
                prevY = event.y
                onUserDragStarted?.invoke()
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    isTwoFingerGesture = true
                    isDragging = false
                    prevPinchDist = fingerDistance(event)
                    prevPinchAngleDeg = fingerAngleDeg(event)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)

                if (event.pointerCount >= 2) {
                    isTwoFingerGesture = true
                    val dist = fingerDistance(event)
                    val angle = fingerAngleDeg(event)
                    if (prevPinchDist > 10f && dist > 10f) {
                        val scale = dist / prevPinchDist
                        val newFov = cameraController.onPinchZoom(scale)
                        onFovChanged?.invoke(newFov)
                    }
                    var deltaAngle = angle - prevPinchAngleDeg
                    if (deltaAngle > 180f) deltaAngle -= 360f
                    if (deltaAngle < -180f) deltaAngle += 360f
                    cameraController.onTwistRoll(deltaAngle)
                    requestRender()

                    prevPinchDist = dist
                    prevPinchAngleDeg = angle
                } else if (!isTwoFingerGesture && event.pointerCount == 1) {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        isDragging = true
                    }
                    if (isDragging) {
                        cameraController.onDrag(dx, dy, height, renderer.viewMode)
                        requestRender()
                        prevX = event.x
                        prevY = event.y
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) {
                    // Transition smoothly back to 1 finger
                    val remainingIdx = if (event.actionIndex == 0) 1 else 0
                    prevX = event.getX(remainingIdx)
                    prevY = event.getY(remainingIdx)
                    isTwoFingerGesture = false
                }
            }

            MotionEvent.ACTION_UP -> {
                if (isDragging && !isTwoFingerGesture) {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val vy = velocityTracker?.yVelocity ?: 0f
                    if (hypot(vx.toDouble(), vy.toDouble()) > 120.0) {
                        cameraController.onFling(vx, vy, height)
                        requestRender()
                    }
                }
                velocityTracker?.recycle()
                velocityTracker = null
                isDragging = false
                isTwoFingerGesture = false
                onUserDragEnded?.invoke()
            }

            MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.recycle()
                velocityTracker = null
                isDragging = false
                isTwoFingerGesture = false
                onUserDragEnded?.invoke()
            }
        }

        return true
    }

    fun releaseRenderer() {
        velocityTracker?.recycle()
        velocityTracker = null
        renderer.release()
    }

    private fun fingerDistance(e: MotionEvent): Float {
        if (e.pointerCount < 2) return 0f
        return hypot((e.getX(1) - e.getX(0)).toDouble(), (e.getY(1) - e.getY(0)).toDouble()).toFloat()
    }

    private fun fingerAngleDeg(e: MotionEvent): Float {
        if (e.pointerCount < 2) return 0f
        val rad = atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())
        return (rad * 180.0 / PI).toFloat()
    }
}
