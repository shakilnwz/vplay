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
    val uEyeTexelSizeLoc: Int
    val uSharpnessLoc: Int
    val uVividColorLoc: Int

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
        uEyeTexelSizeLoc = GLES30.glGetUniformLocation(programId, "uEyeTexelSize")
        uSharpnessLoc = GLES30.glGetUniformLocation(programId, "uSharpness")
        uVividColorLoc = GLES30.glGetUniformLocation(programId, "uVividColor")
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
        // uTexMatrix so hardware decoder Y-flip and crop rectangles map to the exact eye half
        // without bleeding across the center SBS seam during sharpening taps.
        private const val FRAGMENT_SHADER = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float;

            in vec2 vUv;

            uniform samplerExternalOES uTexture;
            uniform mat4 uTexMatrix;
            uniform float uIsSbs;
            uniform float uSbsFormat;
            uniform float uInvertStereo;
            uniform vec2 uEyeTexelSize;
            uniform float uSharpness;
            uniform float uVividColor;

            out vec4 fragColor;

            vec4 sampleEye(vec2 baseUv) {
                vec2 uv = clamp(baseUv, vec2(0.0005), vec2(0.9995));
                if (uIsSbs > 0.5) {
                    float offset = uInvertStereo > 0.5 ? 0.5 : 0.0;
                    if (uSbsFormat < 0.5) {
                        uv.x = uv.x * 0.5 + offset;
                    } else {
                        uv.y = uv.y * 0.5 + offset;
                    }
                }
                vec2 texCoord = (uTexMatrix * vec4(uv, 0.0, 1.0)).xy;
                return texture(uTexture, texCoord);
            }

            void main() {
                vec4 color = sampleEye(vUv);

                if (uSharpness > 0.01) {
                    vec2 e = uEyeTexelSize;
                    vec3 c = color.rgb;
                    vec3 n = sampleEye(vUv + vec2(0.0, e.y)).rgb;
                    vec3 s = sampleEye(vUv - vec2(0.0, e.y)).rgb;
                    vec3 w = sampleEye(vUv - vec2(e.x, 0.0)).rgb;
                    vec3 ea = sampleEye(vUv + vec2(e.x, 0.0)).rgb;

                    vec3 minRgb = min(c, min(min(n, s), min(w, ea)));
                    vec3 maxRgb = max(c, max(max(n, s), max(w, ea)));
                    vec3 avgNeighbors = (n + s + w + ea) * 0.25;
                    vec3 sharpened = c + (c - avgNeighbors) * (uSharpness * 1.4);
                    color.rgb = clamp(sharpened, minRgb * 0.96, maxRgb * 1.04);
                }

                if (uVividColor > 0.5) {
                    float luma = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
                    color.rgb = mix(vec3(luma), color.rgb, 1.14);
                    color.rgb = clamp((color.rgb - 0.5) * 1.06 + 0.5, 0.0, 1.0);
                }

                fragColor = color;
            }
        """
    }
}
