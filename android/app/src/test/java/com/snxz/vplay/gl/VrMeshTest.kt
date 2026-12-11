package com.snxz.vplay.gl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class VrMeshTest {

    @Test
    fun sphere360_hasExpectedCountsAndValidIndices() {
        val stacks = 32
        val slices = 48
        val mesh = VrMesh.createSphere360(radius = 10f, stacks = stacks, slices = slices)

        val expectedVertices = (stacks + 1) * (slices + 1)
        assertEquals(expectedVertices * VrMesh.FLOATS_PER_VERTEX, mesh.vertices.size)
        assertEquals(stacks * slices * 6, mesh.indices.size)

        for (idx in mesh.indices) {
            val i = idx.toInt()
            assertTrue("Index out of bounds: $i", i in 0 until expectedVertices)
        }
    }

    @Test
    fun sphere360_centerUvPointsForwardAlongNegativeZ() {
        val radius = 10f
        val stacks = 16
        val slices = 16
        val mesh = VrMesh.createSphere360(radius = radius, stacks = stacks, slices = slices)

        val midStack = stacks / 2
        val midSlice = slices / 2
        val vertexIdx = (midStack * (slices + 1) + midSlice) * VrMesh.FLOATS_PER_VERTEX

        val x = mesh.vertices[vertexIdx]
        val y = mesh.vertices[vertexIdx + 1]
        val z = mesh.vertices[vertexIdx + 2]
        val u = mesh.vertices[vertexIdx + 3]
        val v = mesh.vertices[vertexIdx + 4]

        assertEquals(0.5f, u, 1e-4f)
        assertEquals(0.5f, v, 1e-4f)
        assertEquals(0f, x, 1e-4f)
        assertEquals(0f, y, 1e-4f)
        assertEquals(-radius, z, 1e-4f)
    }

    @Test
    fun dome180_staysInFrontHemisphereAndMapsLeftCenterRight() {
        val radius = 10f
        val stacks = 16
        val slices = 16
        val mesh = VrMesh.createDome180(radius = radius, stacks = stacks, slices = slices)

        val midStack = stacks / 2
        val rowOffset = midStack * (slices + 1)

        // Left edge (u = 0) -> (-R, 0, 0)
        val leftIdx = rowOffset * VrMesh.FLOATS_PER_VERTEX
        assertEquals(-radius, mesh.vertices[leftIdx], 1e-4f)
        assertEquals(0f, mesh.vertices[leftIdx + 2], 1e-4f)
        assertEquals(0f, mesh.vertices[leftIdx + 3], 1e-4f)

        // Center (u = 0.5) -> (0, 0, -R)
        val centerIdx = (rowOffset + slices / 2) * VrMesh.FLOATS_PER_VERTEX
        assertEquals(0f, mesh.vertices[centerIdx], 1e-4f)
        assertEquals(-radius, mesh.vertices[centerIdx + 2], 1e-4f)
        assertEquals(0.5f, mesh.vertices[centerIdx + 3], 1e-4f)

        // Right edge (u = 1) -> (+R, 0, 0)
        val rightIdx = (rowOffset + slices) * VrMesh.FLOATS_PER_VERTEX
        assertEquals(radius, mesh.vertices[rightIdx], 1e-4f)
        assertEquals(0f, mesh.vertices[rightIdx + 2], 1e-4f)
        assertEquals(1f, mesh.vertices[rightIdx + 3], 1e-4f)

        // All vertices remain in front hemisphere (z <= epsilon)
        for (i in 0 until mesh.vertices.size step VrMesh.FLOATS_PER_VERTEX) {
            val z = mesh.vertices[i + 2]
            assertTrue("Dome vertex leaked behind z=0: $z", z <= 1e-4f)
        }
    }

    @Test
    fun flatPlane_respectsAspectRatioAndUvOrientation() {
        val aspect = 2.0f
        val mesh = VrMesh.createFlatPlane(aspectRatio = aspect, distance = 1.5f)
        assertEquals(4 * VrMesh.FLOATS_PER_VERTEX, mesh.vertices.size)
        assertEquals(6, mesh.indices.size)

        // Bottom-left: (-halfW, -halfH, -1.5, 0, 0)
        val blX = mesh.vertices[0]
        val blY = mesh.vertices[1]
        val blV = mesh.vertices[4]
        // Top-right: (+halfW, +halfH, -1.5, 1, 1)
        val trX = mesh.vertices[2 * VrMesh.FLOATS_PER_VERTEX]
        val trY = mesh.vertices[2 * VrMesh.FLOATS_PER_VERTEX + 1]
        val trV = mesh.vertices[2 * VrMesh.FLOATS_PER_VERTEX + 4]

        val width = abs(trX - blX)
        val height = abs(trY - blY)
        assertEquals(aspect, width / height, 1e-4f)
        assertEquals(0f, blV, 1e-4f)
        assertEquals(1f, trV, 1e-4f)
    }

    @Test
    fun sphere360_polesHaveNonZeroRingRadiusToAvoidDegenerateTriangles() {
        val stacks = 16
        val slices = 16
        val mesh = VrMesh.createSphere360(radius = 10f, stacks = stacks, slices = slices)

        // North pole ring (stack = 0)
        val northRingX = mesh.vertices[0]
        val northRingZ = mesh.vertices[2]
        assertTrue("North pole ring should have non-zero radius", hypot(northRingX, northRingZ) > 1e-4f)

        // South pole ring (stack = stacks)
        val southBaseIdx = stacks * (slices + 1) * VrMesh.FLOATS_PER_VERTEX
        val southRingX = mesh.vertices[southBaseIdx]
        val southRingZ = mesh.vertices[southBaseIdx + 2]
        assertTrue("South pole ring should have non-zero radius", hypot(southRingX, southRingZ) > 1e-4f)
    }
}
