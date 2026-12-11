package com.snxz.vplay.gl

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class MeshData(
    val vertices: FloatArray, // interleaved [x, y, z, u, v]
    val indices: ShortArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MeshData) return false
        return vertices.contentEquals(other.vertices) && indices.contentEquals(other.indices)
    }

    override fun hashCode(): Int {
        var result = vertices.contentHashCode()
        result = 31 * result + indices.contentHashCode()
        return result
    }
}

object VrMesh {
    const val FLOATS_PER_VERTEX = 5
    const val POSITION_SIZE = 3
    const val UV_SIZE = 2
    const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

    /**
     * Builds a 360-degree equirectangular sphere centered at the origin.
     * u = 0.5 points along -Z (forward); u = 0 / 1 meets behind at +Z.
     * v = 1 is +Y (zenith), v = 0 is -Y (nadir).
     */
    fun createSphere360(
        radius: Float = 10f,
        stacks: Int = 56,
        slices: Int = 96
    ): MeshData {
        return createSphericalPatch(
            radius = radius,
            stacks = stacks,
            slices = slices,
            thetaSpanRad = (2.0 * PI).toFloat()
        )
    }

    /**
     * Builds a 180-degree front hemisphere centered on -Z.
     * u = 0 is -X (left edge), u = 0.5 is -Z (center), u = 1 is +X (right edge).
     */
    fun createDome180(
        radius: Float = 10f,
        stacks: Int = 56,
        slices: Int = 72
    ): MeshData {
        return createSphericalPatch(
            radius = radius,
            stacks = stacks,
            slices = slices,
            thetaSpanRad = PI.toFloat()
        )
    }

    /**
     * Builds a flat 2D plane in front of the camera at (0, 0, -distance).
     * Top edge has v = 1, bottom edge has v = 0.
     */
    fun createFlatPlane(
        aspectRatio: Float,
        distance: Float = 1.5f
    ): MeshData {
        val safeAspect = if (aspectRatio.isFinite() && aspectRatio > 0.1f) {
            aspectRatio.coerceIn(0.4f, 3.5f)
        } else {
            16f / 9f
        }
        val halfH = 0.9f
        val halfW = halfH * safeAspect

        val vertices = floatArrayOf(
            // x, y, z, u, v
            -halfW, -halfH, -distance, 0f, 0f, // bottom-left
            halfW, -halfH, -distance, 1f, 0f,  // bottom-right
            halfW, halfH, -distance, 1f, 1f,   // top-right
            -halfW, halfH, -distance, 0f, 1f   // top-left
        )
        val indices = shortArrayOf(
            0, 1, 2,
            0, 2, 3
        )
        return MeshData(vertices = vertices, indices = indices)
    }

    private const val POLE_EPSILON_RAD = 0.002

    private fun createSphericalPatch(
        radius: Float,
        stacks: Int,
        slices: Int,
        thetaSpanRad: Float
    ): MeshData {
        val vertexCount = (stacks + 1) * (slices + 1)
        val vertices = FloatArray(vertexCount * FLOATS_PER_VERTEX)
        var vIdx = 0

        for (stack in 0..stacks) {
            val stackFrac = stack.toFloat() / stacks.toFloat()
            val phi = POLE_EPSILON_RAD + stackFrac * (PI - 2.0 * POLE_EPSILON_RAD)
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)
            val v = 1f - stackFrac

            for (slice in 0..slices) {
                val u = slice.toFloat() / slices.toFloat()
                val theta = (u - 0.5f) * thetaSpanRad
                val sinTheta = sin(theta.toDouble())
                val cosTheta = cos(theta.toDouble())

                val x = (radius * sinPhi * sinTheta).toFloat()
                val y = (radius * cosPhi).toFloat()
                val z = (-radius * sinPhi * cosTheta).toFloat()

                vertices[vIdx++] = x
                vertices[vIdx++] = y
                vertices[vIdx++] = z
                vertices[vIdx++] = u
                vertices[vIdx++] = v
            }
        }

        val indices = ShortArray(stacks * slices * 6)
        var iIdx = 0
        val rowStride = slices + 1

        for (stack in 0 until stacks) {
            for (slice in 0 until slices) {
                val topLeft = (stack * rowStride + slice).toShort()
                val topRight = (topLeft + 1).toShort()
                val bottomLeft = ((stack + 1) * rowStride + slice).toShort()
                val bottomRight = (bottomLeft + 1).toShort()

                indices[iIdx++] = topLeft
                indices[iIdx++] = bottomLeft
                indices[iIdx++] = topRight

                indices[iIdx++] = topRight
                indices[iIdx++] = bottomLeft
                indices[iIdx++] = bottomRight
            }
        }

        return MeshData(vertices = vertices, indices = indices)
    }
}
