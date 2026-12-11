package com.snxz.vplay.gl

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.view.Surface
import com.snxz.vplay.model.PortraitScaleMode
import com.snxz.vplay.model.SbsFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Viewport-sized OpenGL ES 3.0 renderer for Portrait mode, avoiding offscreen oversized
 * TextureView allocations while supporting pan/zoom and CAS sharpness / vivid color.
 */
class PortraitRenderer(
    private val onSurfaceReady: (Surface) -> Unit,
    private val onRenderError: (String) -> Unit
) : GLSurfaceView.Renderer {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    @Volatile
    var requestRenderCallback: (() -> Unit)? = null

    @Volatile
    var scaleMode: PortraitScaleMode = PortraitScaleMode.FIT_HEIGHT

    @Volatile
    var zoomScale: Float = 1f

    @Volatile
    var offsetXPx: Float = 0f

    @Volatile
    var offsetYPx: Float = 0f

    @Volatile
    var videoWidth: Int = 0
        set(value) {
            if (field != value) {
                field = value
                uvTransformDirty = true
            }
        }

    @Volatile
    var videoHeight: Int = 0
        set(value) {
            if (field != value) {
                field = value
                uvTransformDirty = true
            }
        }

    @Volatile
    var sharpness: Float = 0.35f

    @Volatile
    var vividColor: Boolean = false

    @Volatile
    private var uvTransformDirty: Boolean = true

    @Volatile
    private var frameAvailable: Boolean = false

    private var shader: VrShader? = null
    private var oesTextureId: Int = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var frameThread: HandlerThread? = null
    private var frameHandler: Handler? = null
    private val uvTransform = VrUvTransform()

    private var vaoId: Int = 0
    private var vboId: Int = 0
    private var iboId: Int = 0

    private var viewportWidth: Int = 1
    private var viewportHeight: Int = 1

    private val mvpMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val stMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glFrontFace(GLES30.GL_CCW)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)

        try {
            shader = VrShader()
        } catch (t: Throwable) {
            mainHandler.post {
                onRenderError(t.message ?: "Failed to initialize OpenGL ES 3.0 portrait shader")
            }
            return
        }

        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        oesTextureId = texIds[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_MIN_FILTER,
            GLES30.GL_LINEAR
        )
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_MAG_FILTER,
            GLES30.GL_LINEAR
        )
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_WRAP_S,
            GLES30.GL_CLAMP_TO_EDGE
        )
        GLES30.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES30.GL_TEXTURE_WRAP_T,
            GLES30.GL_CLAMP_TO_EDGE
        )

        setupQuadVao()

        synchronized(stateLock) {
            surfaceTexture?.setOnFrameAvailableListener(null)
            videoSurface?.release()
            videoSurface = null
            surfaceTexture?.release()
            surfaceTexture = null

            val st = SurfaceTexture(oesTextureId).apply {
                setOnFrameAvailableListener(
                    {
                        frameAvailable = true
                        requestRenderCallback?.invoke()
                    },
                    ensureFrameHandlerLocked()
                )
            }
            val surface = Surface(st)
            surfaceTexture = st
            videoSurface = surface
            frameAvailable = false
            uvTransformDirty = true

            mainHandler.post {
                onSurfaceReady(surface)
            }
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val activeShader = shader ?: return
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        synchronized(stateLock) {
            if (frameAvailable) {
                frameAvailable = false
                runCatching {
                    surfaceTexture?.updateTexImage()
                    surfaceTexture?.getTransformMatrix(stMatrix)
                    uvTransformDirty = true
                }
            }
        }

        if (vaoId == 0) return

        val vidW = videoWidth
        val vidH = videoHeight
        if (uvTransformDirty) {
            uvTransformDirty = false
            uvTransform.compute(
                stMatrix = stMatrix,
                isSbs = false,
                sbsFormat = SbsFormat.HORIZONTAL,
                invertStereo = false,
                videoWidth = vidW,
                videoHeight = vidH
            )
        }

        updateMvpMatrix(vidW, vidH)

        val sharp = sharpness.coerceIn(0f, 1f)
        val vivid = vividColor
        val useEnhanced = sharp > 0.01f || vivid

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)

        if (useEnhanced) {
            GLES30.glUseProgram(activeShader.enhancedProgramId)
            GLES30.glUniform1i(activeShader.enhTextureLoc, 0)
            GLES30.glUniformMatrix4fv(activeShader.enhMvpMatrixLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniform4f(
                activeShader.enhUvBasisLoc,
                uvTransform.basis0X,
                uvTransform.basis0Y,
                uvTransform.basis1X,
                uvTransform.basis1Y
            )
            GLES30.glUniform2f(activeShader.enhUvOffsetLoc, uvTransform.offsetX, uvTransform.offsetY)
            GLES30.glUniform2f(activeShader.enhStepXLoc, uvTransform.stepXX, uvTransform.stepXY)
            GLES30.glUniform2f(activeShader.enhStepYLoc, uvTransform.stepYX, uvTransform.stepYY)
            GLES30.glUniform2f(activeShader.enhUvMinLoc, uvTransform.uvMinX, uvTransform.uvMinY)
            GLES30.glUniform2f(activeShader.enhUvMaxLoc, uvTransform.uvMaxX, uvTransform.uvMaxY)
            GLES30.glUniform1f(activeShader.enhSharpnessLoc, sharp)
            GLES30.glUniform1f(activeShader.enhVividColorLoc, if (vivid) 1f else 0f)
        } else {
            GLES30.glUseProgram(activeShader.passthroughProgramId)
            GLES30.glUniform1i(activeShader.passTextureLoc, 0)
            GLES30.glUniformMatrix4fv(activeShader.passMvpMatrixLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniform4f(
                activeShader.passUvBasisLoc,
                uvTransform.basis0X,
                uvTransform.basis0Y,
                uvTransform.basis1X,
                uvTransform.basis1Y
            )
            GLES30.glUniform2f(activeShader.passUvOffsetLoc, uvTransform.offsetX, uvTransform.offsetY)
        }

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, QUAD_INDEX_COUNT, GLES30.GL_UNSIGNED_SHORT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun releaseGlResources() {
        shader?.release()
        shader = null

        if (vaoId != 0) {
            GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
            vaoId = 0
        }
        val bufIds = IntArray(2)
        var bufCount = 0
        if (vboId != 0) {
            bufIds[bufCount++] = vboId
            vboId = 0
        }
        if (iboId != 0) {
            bufIds[bufCount++] = iboId
            iboId = 0
        }
        if (bufCount > 0) {
            GLES30.glDeleteBuffers(bufCount, bufIds, 0)
        }
        if (oesTextureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
        }
    }

    fun release() {
        synchronized(stateLock) {
            surfaceTexture?.setOnFrameAvailableListener(null)
            videoSurface?.release()
            videoSurface = null
            surfaceTexture?.release()
            surfaceTexture = null
            frameThread?.quitSafely()
            frameThread = null
            frameHandler = null
        }
    }

    private fun updateMvpMatrix(vidW: Int, vidH: Int) {
        val vpW = viewportWidth.toFloat()
        val vpH = viewportHeight.toFloat()
        val rawAspect = if (vidW > 0 && vidH > 0) vidW.toFloat() / vidH.toFloat() else (16f / 9f)
        val videoAspect = rawAspect.coerceIn(0.25f, 4f)
        val containerAspect = vpW / vpH

        val baseWpx: Float
        val baseHpx: Float
        when (scaleMode) {
            PortraitScaleMode.FIT_HEIGHT, PortraitScaleMode.CENTER_FOCUS -> {
                baseHpx = vpH
                baseWpx = vpH * videoAspect
            }
            PortraitScaleMode.FIT_SCREEN -> {
                if (videoAspect > containerAspect) {
                    baseWpx = vpW
                    baseHpx = vpW / videoAspect
                } else {
                    baseWpx = vpH * videoAspect
                    baseHpx = vpH
                }
            }
        }

        val scale = zoomScale
        mvpMatrix[0] = (baseWpx * scale) / vpW
        mvpMatrix[5] = (baseHpx * scale) / vpH
        mvpMatrix[12] = (2f * offsetXPx) / vpW
        mvpMatrix[13] = (-2f * offsetYPx) / vpH
    }

    private fun setupQuadVao() {
        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]

        val buffers = IntArray(2)
        GLES30.glGenBuffers(2, buffers, 0)
        vboId = buffers[0]
        iboId = buffers[1]

        val vertices = floatArrayOf(
            -1f, -1f, 0f, 0f, 0f,
            1f, -1f, 0f, 1f, 0f,
            1f, 1f, 0f, 1f, 1f,
            -1f, 1f, 0f, 0f, 1f
        )
        val indices = shortArrayOf(0, 1, 2, 0, 2, 3)

        val vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(vertices)
                position(0)
            }
        val indexBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .apply {
                put(indices)
                position(0)
            }

        GLES30.glBindVertexArray(vaoId)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vertexBuffer, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, indexBuffer, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(VrShader.POSITION_LOC)
        GLES30.glVertexAttribPointer(
            VrShader.POSITION_LOC,
            VrMesh.POSITION_SIZE,
            GLES30.GL_FLOAT,
            false,
            VrMesh.STRIDE_BYTES,
            0
        )

        GLES30.glEnableVertexAttribArray(VrShader.TEXCOORD_LOC)
        GLES30.glVertexAttribPointer(
            VrShader.TEXCOORD_LOC,
            VrMesh.UV_SIZE,
            GLES30.GL_FLOAT,
            false,
            VrMesh.STRIDE_BYTES,
            VrMesh.POSITION_SIZE * 4
        )

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun ensureFrameHandlerLocked(): Handler {
        val existingThread = frameThread
        val existingHandler = frameHandler
        if (existingThread != null && existingThread.isAlive && existingHandler != null) {
            return existingHandler
        }
        val thread = HandlerThread("VPlay-PortraitFrame", Process.THREAD_PRIORITY_DISPLAY).apply {
            start()
        }
        val handler = Handler(thread.looper)
        frameThread = thread
        frameHandler = handler
        return handler
    }

    companion object {
        private const val QUAD_INDEX_COUNT = 6
    }
}
