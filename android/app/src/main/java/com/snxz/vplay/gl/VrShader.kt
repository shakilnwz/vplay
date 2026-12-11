package com.snxz.vplay.gl

import android.opengl.GLES30
import android.util.Log

class VrShader {
    val programId: Int
    val aPositionLoc: Int
    val aTexCoordLoc: Int
    val uMvpMatrixLoc: Int
    val uTexMatrixLoc: Int
    val uTextureLoc: Int
    val uIsSbsLoc: Int
    val uSbsFormatLoc: Int
    val uInvertStereoLoc: Int

    init {
        val vertexShader = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragmentShader = compileShader(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)

        programId = GLES30.glCreateProgram()
        GLES30.glAttachShader(programId, vertexShader)
        GLES30.glAttachShader(programId, fragmentShader)
        GLES30.glLinkProgram(programId)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(programId)
            GLES30.glDeleteProgram(programId)
            GLES30.glDeleteShader(vertexShader)
            GLES30.glDeleteShader(fragmentShader)
            throw IllegalStateException("Program link failed: $log")
        }

        GLES30.glDeleteShader(vertexShader)
        GLES30.glDeleteShader(fragmentShader)

        aPositionLoc = GLES30.glGetAttribLocation(programId, "aPosition")
        aTexCoordLoc = GLES30.glGetAttribLocation(programId, "aTexCoord")
        uMvpMatrixLoc = GLES30.glGetUniformLocation(programId, "uMvpMatrix")
        uTexMatrixLoc = GLES30.glGetUniformLocation(programId, "uTexMatrix")
        uTextureLoc = GLES30.glGetUniformLocation(programId, "uTexture")
        uIsSbsLoc = GLES30.glGetUniformLocation(programId, "uIsSbs")
        uSbsFormatLoc = GLES30.glGetUniformLocation(programId, "uSbsFormat")
        uInvertStereoLoc = GLES30.glGetUniformLocation(programId, "uInvertStereo")
    }

    fun release() {
        GLES30.glDeleteProgram(programId)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)

        val compileStatus = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compileStatus, 0)
        if (compileStatus[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compile error ($type): $log")
            GLES30.glDeleteShader(shader)
            throw IllegalStateException("Shader compile error: $log")
        }
        return shader
    }

    companion object {
        private const val TAG = "VrShader"

        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPosition;
            layout(location = 1) in vec2 aTexCoord;

            uniform mat4 uMvpMatrix;

            out vec2 vUv;

            void main() {
                vUv = aTexCoord;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        // SBS half-frame cropping runs in [0, 1] UV space BEFORE applying SurfaceTexture's
        // uTexMatrix so hardware decoder Y-flip and crop rectangles map to the exact eye half.
        private const val FRAGMENT_SHADER = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float;

            in vec2 vUv;

            uniform samplerExternalOES uTexture;
            uniform mat4 uTexMatrix;
            uniform float uIsSbs;
            uniform float uSbsFormat;
            uniform float uInvertStereo;

            out vec4 fragColor;

            void main() {
                vec2 uv = vUv;
                if (uIsSbs > 0.5) {
                    float offset = uInvertStereo > 0.5 ? 0.5 : 0.0;
                    if (uSbsFormat < 0.5) {
                        uv.x = uv.x * 0.5 + offset;
                    } else {
                        uv.y = uv.y * 0.5 + offset;
                    }
                }
                vec2 texCoord = (uTexMatrix * vec4(uv, 0.0, 1.0)).xy;
                fragColor = texture(uTexture, texCoord);
            }
        """
    }
}
