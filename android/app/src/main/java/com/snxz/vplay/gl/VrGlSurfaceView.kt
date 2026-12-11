package com.snxz.vplay.gl

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.VelocityTracker
import android.view.ViewConfiguration
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.ViewMode
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private val vsyncRenderPosted = AtomicBoolean(false)
    private val vsyncFrameCallback = Choreographer.FrameCallback {
        vsyncRenderPosted.set(false)
        requestRender()
    }

    private var velocityTracker: VelocityTracker? = null
    private var isDragging = false
    private var isTwoFingerGesture = false
    private var prevX = 0f
    private var prevY = 0f
    private var prevPinchDist = 0f
    private var prevPinchAngleDeg = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var videoFrameRate: Float = 0f
    private var gyroActive: Boolean = false
    private var isUserInteracting: Boolean = false
    private var lastAppliedSurfaceFps: Float = -1f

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
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        holder.setFormat(PixelFormat.RGBX_8888)
        preserveEGLContextOnPause = true
        renderer.requestRenderCallback = { requestRender() }
        renderer.requestNextVsyncRenderCallback = { scheduleVsyncRender() }
        renderer.onCameraSettledCallback = { mainHandler.post { syncSurfaceFrameRate() } }
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        super.surfaceCreated(holder)
        lastAppliedSurfaceFps = -1f
        syncSurfaceFrameRate()
    }

    override fun onPause() {
        cancelVsyncRender()
        super.onPause()
    }

    override fun onDetachedFromWindow() {
        cancelVsyncRender()
        super.onDetachedFromWindow()
    }

    fun scheduleVsyncRender() {
        if (!vsyncRenderPosted.compareAndSet(false, true)) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Choreographer.getInstance().postFrameCallback(vsyncFrameCallback)
        } else {
            mainHandler.post {
                if (vsyncRenderPosted.get()) {
                    Choreographer.getInstance().postFrameCallback(vsyncFrameCallback)
                }
            }
        }
    }

    private fun cancelVsyncRender() {
        vsyncRenderPosted.set(false)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Choreographer.getInstance().removeFrameCallback(vsyncFrameCallback)
        } else {
            mainHandler.post {
                Choreographer.getInstance().removeFrameCallback(vsyncFrameCallback)
            }
        }
    }

    fun updateVideoFrameRate(fps: Float) {
        val clean = if (fps.isFinite() && fps > 1f) fps else 0f
        if (abs(videoFrameRate - clean) >= 0.1f) {
            videoFrameRate = clean
            syncSurfaceFrameRate()
        }
    }

    fun setGyroActive(active: Boolean) {
        if (gyroActive != active) {
            gyroActive = active
            syncSurfaceFrameRate()
        }
    }

    private fun syncSurfaceFrameRate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val surface = holder.surface
        if (surface == null || !surface.isValid) return

        val desiredFps = if (
            isUserInteracting ||
            gyroActive ||
            !cameraController.isSettled() ||
            videoFrameRate <= 1f
        ) {
            0f
        } else {
            videoFrameRate
        }

        if (abs(desiredFps - lastAppliedSurfaceFps) < 0.1f) return
        lastAppliedSurfaceFps = desiredFps

        val compatibility = if (desiredFps > 0f) {
            Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
        } else {
            Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    desiredFps,
                    compatibility,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                )
            } else {
                @Suppress("DEPRECATION")
                surface.setFrameRate(desiredFps, compatibility)
            }
        }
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
        isUserInteracting = false
        cameraController.recenter()
        scheduleVsyncRender()
        syncSurfaceFrameRate()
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
                isUserInteracting = true
                prevX = event.x
                prevY = event.y
                syncSurfaceFrameRate()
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
                    scheduleVsyncRender()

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
                        scheduleVsyncRender()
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
                        scheduleVsyncRender()
                    }
                }
                velocityTracker?.recycle()
                velocityTracker = null
                isDragging = false
                isTwoFingerGesture = false
                isUserInteracting = false
                syncSurfaceFrameRate()
                onUserDragEnded?.invoke()
            }

            MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.recycle()
                velocityTracker = null
                isDragging = false
                isTwoFingerGesture = false
                isUserInteracting = false
                syncSurfaceFrameRate()
                onUserDragEnded?.invoke()
            }
        }

        return true
    }

    fun releaseRenderer() {
        cancelVsyncRender()
        mainHandler.removeCallbacksAndMessages(null)
        velocityTracker?.recycle()
        velocityTracker = null
        queueEvent { renderer.releaseGlResources() }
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
