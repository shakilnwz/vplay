package com.snxz.vplay.gl

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.view.Surface
import com.snxz.vplay.model.SbsFormat
import com.snxz.vplay.model.ViewMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class VrRenderer(
    val cameraController: CameraController,
    private val onSurfaceReady: (Surface) -> Unit,
    private val onRenderError: (String) -> Unit
) : GLSurfaceView.Renderer {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    @Volatile
    var viewMode: ViewMode = ViewMode.VR180
        set(value) {
            if (field != value) {
                field = value
                cameraController.clampForMode(value)
                meshDirty = true
            }
        }

    @Volatile
    var isSbs: Boolean = true

    @Volatile
    var sbsFormat: SbsFormat = SbsFormat.HORIZONTAL

    @Volatile
    var invertStereo: Boolean = false

    @Volatile
    var videoAspectRatio: Float = 16f / 9f
        set(value) {
            val safe = if (value.isFinite() && value > 0.1f) value else 16f / 9f
            if (kotlin.math.abs(field - safe) > 0.01f) {
                field = safe
                if (viewMode == ViewMode.FLAT) {
                    meshDirty = true
                }
            }
        }

    @Volatile
    private var meshDirty: Boolean = true

    @Volatile
    private var frameAvailable: Boolean = false

    private var shader: VrShader? = null
    private var oesTextureId: Int = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null

    private var vboId: Int = 0
    private var iboId: Int = 0
    private var indexCount: Int = 0

    private var viewportWidth: Int = 1
    private var viewportHeight: Int = 1
    private var lastFrameTimeNs: Long = 0L

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val stMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)

        try {
            shader = VrShader()
        } catch (t: Throwable) {
            mainHandler.post {
                onRenderError(t.message ?: "Failed to initialize OpenGL ES 3.0 VR shader")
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

        val buffers = IntArray(2)
        GLES30.glGenBuffers(2, buffers, 0)
        vboId = buffers[0]
        iboId = buffers[1]

        synchronized(stateLock) {
            videoSurface?.release()
            surfaceTexture?.release()

            val st = SurfaceTexture(oesTextureId).apply {
                setOnFrameAvailableListener {
                    frameAvailable = true
                }
            }
            val surface = Surface(st)
            surfaceTexture = st
            videoSurface = surface
            frameAvailable = false
            meshDirty = true
            lastFrameTimeNs = System.nanoTime()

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

        val nowNs = System.nanoTime()
        val dtSec = if (lastFrameTimeNs == 0L) 0.016f else (nowNs - lastFrameTimeNs) / 1_000_000_000f
        lastFrameTimeNs = nowNs

        synchronized(stateLock) {
            if (frameAvailable) {
                frameAvailable = false
                runCatching {
                    surfaceTexture?.updateTexImage()
                    surfaceTexture?.getTransformMatrix(stMatrix)
                }
            }
        }

        if (meshDirty) {
            meshDirty = false
            uploadCurrentMesh()
        }
        if (indexCount <= 0) return

        val mode = viewMode
        cameraController.step(dtSec, mode)

        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        Matrix.perspectiveM(
            projectionMatrix,
            0,
            cameraController.currentFovDeg,
            aspect,
            0.05f,
            100f
        )
        cameraController.buildViewMatrix(viewMatrix)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        GLES30.glUseProgram(activeShader.programId)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glUniform1i(activeShader.uTextureLoc, 0)
        GLES30.glUniformMatrix4fv(activeShader.uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(activeShader.uTexMatrixLoc, 1, false, stMatrix, 0)

        GLES30.glUniform1f(activeShader.uIsSbsLoc, if (isSbs) 1f else 0f)
        GLES30.glUniform1f(
            activeShader.uSbsFormatLoc,
            if (sbsFormat == SbsFormat.HORIZONTAL) 0f else 1f
        )
        GLES30.glUniform1f(activeShader.uInvertStereoLoc, if (invertStereo) 1f else 0f)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)

        GLES30.glEnableVertexAttribArray(activeShader.aPositionLoc)
        GLES30.glVertexAttribPointer(
            activeShader.aPositionLoc,
            VrMesh.POSITION_SIZE,
            GLES30.GL_FLOAT,
            false,
            VrMesh.STRIDE_BYTES,
            0
        )

        GLES30.glEnableVertexAttribArray(activeShader.aTexCoordLoc)
        GLES30.glVertexAttribPointer(
            activeShader.aTexCoordLoc,
            VrMesh.UV_SIZE,
            GLES30.GL_FLOAT,
            false,
            VrMesh.STRIDE_BYTES,
            VrMesh.POSITION_SIZE * 4
        )

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(activeShader.aPositionLoc)
        GLES30.glDisableVertexAttribArray(activeShader.aTexCoordLoc)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun release() {
        synchronized(stateLock) {
            videoSurface?.release()
            videoSurface = null
            surfaceTexture?.release()
            surfaceTexture = null
        }
    }

    private fun uploadCurrentMesh() {
        val mesh = when (viewMode) {
            ViewMode.VR360 -> VrMesh.createSphere360()
            ViewMode.VR180 -> VrMesh.createDome180()
            ViewMode.FLAT -> VrMesh.createFlatPlane(videoAspectRatio)
        }

        val vertexBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(mesh.vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(mesh.vertices)
                position(0)
            }

        val indexBuffer: ShortBuffer = ByteBuffer
            .allocateDirect(mesh.indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .apply {
                put(mesh.indices)
                position(0)
            }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            mesh.vertices.size * 4,
            vertexBuffer,
            GLES30.GL_STATIC_DRAW
        )

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            mesh.indices.size * 2,
            indexBuffer,
            GLES30.GL_STATIC_DRAW
        )

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        indexCount = mesh.indices.size
    }
}
