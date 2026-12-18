package com.estudiosgym.app.domain.technique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreTest {
    private fun fault(code: String, rep: Int, severity: Int = 2) =
        Finding(code, Verdict.FAULT, severity, rep, rep * 10, 1f)

    private fun marker(code: String, severity: Int = 2) =
        Marker(code, Verdict.FAULT, severity, 1, 10, 1000L, emptyList())

    @Test
    fun scoreIsTenWithoutFaults() {
        val good = Finding("G", Verdict.GOOD, 0, 1, 5, 1f)
        val s = score(emptyList(), listOf(good), 5, 0f, CameraView.SIDE)
        assertEquals(10, s.value)
        assertTrue(s.reliable)
    }

    @Test
    fun oneSeverity2FaultInEveryRepCosts2() {
        val findings = (1..4).map { fault("A", it) }
        val s = score(listOf(marker("A")), findings, 4, 0f, CameraView.SIDE)
        assertEquals(8, s.value)
    }

    @Test
    fun oneSeverity2FaultInHalfTheRepsCosts1Point5() {
        // 10 - 1,5 = 8,5, que se redondea a 9.
        val findings = listOf(fault("A", 1), fault("A", 2))
        val s = score(listOf(marker("A")), findings, 4, 0f, CameraView.SIDE)
        assertEquals(9, s.value)
        // Con severidad 3 en la mitad: 10 - 2,25 = 7,75 -> 8.
        val s3 = score(listOf(marker("A", 3)), listOf(fault("A", 1, 3), fault("A", 2, 3)), 4, 0f, CameraView.SIDE)
        assertEquals(8, s3.value)
    }

    @Test
    fun scoreNeverBelowOne() {
        val codes = listOf("A", "B", "C", "D", "E")
        val findings = codes.flatMap { c -> (1..3).map { fault(c, it, 3) } }
        val s = score(codes.map { marker(it, 3) }, findings, 3, 0f, CameraView.SIDE)
        assertEquals(1, s.value)
    }

    @Test
    fun obliqueOrManyUnseenIsUnreliable() {
        assertFalse(score(emptyList(), emptyList(), 3, 0f, CameraView.OBLIQUE).reliable)
        assertFalse(score(emptyList(), emptyList(), 3, 0.26f, CameraView.SIDE).reliable)
        assertTrue(score(emptyList(), emptyList(), 3, 0.25f, CameraView.SIDE).reliable)
    }

    @Test
    fun withMostRepsUnseenThereIsNoScore() {
        val s = score(emptyList(), emptyList(), 3, 0.51f, CameraView.SIDE)
        assertNull(s.value)
        assertFalse(s.reliable)
        // Justo en el umbral todavía hay nota, aunque poco fiable.
        val edge = score(emptyList(), emptyList(), 3, 0.5f, CameraView.SIDE)
        assertEquals(10, edge.value)
        assertFalse(edge.reliable)
    }
}
