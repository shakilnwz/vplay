package com.snxz.vplay.gl

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import com.snxz.vplay.model.PortraitScaleMode
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

@SuppressLint("ViewConstructor")
class PortraitGlSurfaceView(
    context: Context,
    onSurfaceReady: (Surface) -> Unit,
    onRenderError: (String) -> Unit
) : GLSurfaceView(context) {

    val renderer: PortraitRenderer = PortraitRenderer(
        onSurfaceReady = onSurfaceReady,
        onRenderError = onRenderError
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val vsyncRenderPosted = AtomicBoolean(false)
    private val vsyncFrameCallback = Choreographer.FrameCallback {
        vsyncRenderPosted.set(false)
        requestRender()
    }

    private var videoFrameRate: Float = 0f
    private var isUserInteracting: Boolean = false
    private var lastAppliedSurfaceFps: Float = -1f

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        holder.setFormat(PixelFormat.RGBX_8888)
        preserveEGLContextOnPause = true
        renderer.requestRenderCallback = { requestRender() }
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

    fun updateState(
        scaleMode: PortraitScaleMode,
        zoomScale: Float,
        offsetXPx: Float,
        offsetYPx: Float,
        videoWidth: Int,
        videoHeight: Int,
        sharpness: Float,
        vividColor: Boolean,
        frameRate: Float,
        userInteracting: Boolean
    ) {
        val transformChanged = renderer.scaleMode != scaleMode ||
            renderer.zoomScale != zoomScale ||
            renderer.offsetXPx != offsetXPx ||
            renderer.offsetYPx != offsetYPx ||
            renderer.videoWidth != videoWidth ||
            renderer.videoHeight != videoHeight ||
            renderer.sharpness != sharpness ||
            renderer.vividColor != vividColor

        renderer.scaleMode = scaleMode
        renderer.zoomScale = zoomScale
        renderer.offsetXPx = offsetXPx
        renderer.offsetYPx = offsetYPx
        renderer.videoWidth = videoWidth
        renderer.videoHeight = videoHeight
        renderer.sharpness = sharpness
        renderer.vividColor = vividColor

        val cleanFps = if (frameRate.isFinite() && frameRate > 1f) frameRate else 0f
        if (abs(videoFrameRate - cleanFps) >= 0.1f || isUserInteracting != userInteracting) {
            videoFrameRate = cleanFps
            isUserInteracting = userInteracting
            syncSurfaceFrameRate()
        }

        if (transformChanged) {
            scheduleVsyncRender()
        }
    }

    fun releaseRenderer() {
        cancelVsyncRender()
        mainHandler.removeCallbacksAndMessages(null)
        queueEvent { renderer.releaseGlResources() }
        renderer.release()
    }

    private fun scheduleVsyncRender() {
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

    private fun syncSurfaceFrameRate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val surface = holder.surface
        if (surface == null || !surface.isValid) return

        val desiredFps = if (isUserInteracting || videoFrameRate <= 1f) 0f else videoFrameRate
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
}
