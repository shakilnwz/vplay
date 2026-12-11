package com.snxz.vplay.gl

import android.opengl.GLES30
import android.util.Log

class VrShader {
    val passthroughProgramId: Int
    val passMvpMatrixLoc: Int
    val passUvBasisLoc: Int
    val passUvOffsetLoc: Int
    val passTextureLoc: Int

    val enhancedProgramId: Int
    val enhMvpMatrixLoc: Int
    val enhUvBasisLoc: Int
    val enhUvOffsetLoc: Int
    val enhTextureLoc: Int
    val enhStepXLoc: Int
    val enhStepYLoc: Int
    val enhUvMinLoc: Int
    val enhUvMaxLoc: Int
    val enhSharpnessLoc: Int
    val enhVividColorLoc: Int

    init {
        val vertexShader = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val passthroughFragment = try {
            compileShader(GLES30.GL_FRAGMENT_SHADER, PASSTHROUGH_FRAGMENT_SHADER)
        } catch (t: Throwable) {
            GLES30.glDeleteShader(vertexShader)
            throw t
        }
        val enhancedFragment = try {
            compileShader(GLES30.GL_FRAGMENT_SHADER, ENHANCED_FRAGMENT_SHADER)
        } catch (t: Throwable) {
            GLES30.glDeleteShader(vertexShader)
            GLES30.glDeleteShader(passthroughFragment)
            throw t
        }

        passthroughProgramId = try {
            linkProgram(vertexShader, passthroughFragment)
        } catch (t: Throwable) {
            GLES30.glDeleteShader(vertexShader)
            GLES30.glDeleteShader(passthroughFragment)
            GLES30.glDeleteShader(enhancedFragment)
            throw t
        }

        enhancedProgramId = try {
            linkProgram(vertexShader, enhancedFragment)
        } catch (t: Throwable) {
            GLES30.glDeleteProgram(passthroughProgramId)
            GLES30.glDeleteShader(vertexShader)
            GLES30.glDeleteShader(passthroughFragment)
            GLES30.glDeleteShader(enhancedFragment)
            throw t
        }

        GLES30.glDeleteShader(vertexShader)
        GLES30.glDeleteShader(passthroughFragment)
        GLES30.glDeleteShader(enhancedFragment)

        passMvpMatrixLoc = GLES30.glGetUniformLocation(passthroughProgramId, "uMvpMatrix")
        passUvBasisLoc = GLES30.glGetUniformLocation(passthroughProgramId, "uUvBasis")
        passUvOffsetLoc = GLES30.glGetUniformLocation(passthroughProgramId, "uUvOffset")
        passTextureLoc = GLES30.glGetUniformLocation(passthroughProgramId, "uTexture")

        enhMvpMatrixLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uMvpMatrix")
        enhUvBasisLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uUvBasis")
        enhUvOffsetLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uUvOffset")
        enhTextureLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uTexture")
        enhStepXLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uStepX")
        enhStepYLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uStepY")
        enhUvMinLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uUvMin")
        enhUvMaxLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uUvMax")
        enhSharpnessLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uSharpness")
        enhVividColorLoc = GLES30.glGetUniformLocation(enhancedProgramId, "uVividColor")
    }

    fun release() {
        GLES30.glDeleteProgram(passthroughProgramId)
        GLES30.glDeleteProgram(enhancedProgramId)
    }

    private fun linkProgram(vertexShader: Int, fragmentShader: Int): Int {
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vertexShader)
        GLES30.glAttachShader(program, fragmentShader)
        GLES30.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw IllegalStateException("Program link failed: $log")
        }
        return program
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
        const val POSITION_LOC = 0
        const val TEXCOORD_LOC = 1

        // Pre-composed SBS crop + SurfaceTexture transform executes once per vertex in highp,
        // eliminating per-pixel mat4 multiplies and SBS branches in the fragment stage.
        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPosition;
            layout(location = 1) in vec2 aTexCoord;

            uniform mat4 uMvpMatrix;
            uniform vec4 uUvBasis;
            uniform vec2 uUvOffset;

            out highp vec2 vTexCoord;

            void main() {
                vec2 uv = clamp(aTexCoord, vec2(0.0005), vec2(0.9995));
                vTexCoord = uUvBasis.xy * uv.x + uUvBasis.zw * uv.y + uUvOffset;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val PASSTHROUGH_FRAGMENT_SHADER = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;

            in highp vec2 vTexCoord;

            uniform samplerExternalOES uTexture;

            out mediump vec4 fragColor;

            void main() {
                fragColor = texture(uTexture, vTexCoord);
            }
        """

        private const val ENHANCED_FRAGMENT_SHADER = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;

            in highp vec2 vTexCoord;

            uniform samplerExternalOES uTexture;
            uniform highp vec2 uStepX;
            uniform highp vec2 uStepY;
            uniform highp vec2 uUvMin;
            uniform highp vec2 uUvMax;
            uniform mediump float uSharpness;
            uniform mediump float uVividColor;

            out mediump vec4 fragColor;

            void main() {
                highp vec2 tc = clamp(vTexCoord, uUvMin, uUvMax);
                mediump vec4 color = texture(uTexture, tc);

                if (uSharpness > 0.01) {
                    mediump vec3 c = color.rgb;
                    mediump vec3 n = texture(uTexture, clamp(tc + uStepY, uUvMin, uUvMax)).rgb;
                    mediump vec3 s = texture(uTexture, clamp(tc - uStepY, uUvMin, uUvMax)).rgb;
                    mediump vec3 w = texture(uTexture, clamp(tc - uStepX, uUvMin, uUvMax)).rgb;
                    mediump vec3 ea = texture(uTexture, clamp(tc + uStepX, uUvMin, uUvMax)).rgb;

                    mediump vec3 minRgb = min(c, min(min(n, s), min(w, ea)));
                    mediump vec3 maxRgb = max(c, max(max(n, s), max(w, ea)));
                    mediump vec3 avgNeighbors = (n + s + w + ea) * 0.25;
                    mediump vec3 sharpened = c + (c - avgNeighbors) * (uSharpness * 1.4);
                    color.rgb = clamp(sharpened, minRgb * 0.96, maxRgb * 1.04);
                }

                if (uVividColor > 0.5) {
                    mediump float luma = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
                    color.rgb = mix(vec3(luma), color.rgb, 1.14);
                    color.rgb = clamp((color.rgb - 0.5) * 1.06 + 0.5, 0.0, 1.0);
                }

                fragColor = color;
            }
        """
    }
}
