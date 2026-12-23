package de.komoonlight

import de.komoonlight.geo.Pt
import de.komoonlight.nav.LatePoints
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LatePointsTest {
    /** Punkt [m] Meter nördlich zur Zeit [s] Sekunden. */
    private fun at(m: Double, s: Int) = Pt(47.55 + m / 111_195.0, 7.79, time = s * 1000L)

    @Test
    fun fillsGapInOrder() {
        val gap = listOf(at(0.0, 0), at(1000.0, 200))
        val t = LatePoints.insert(LatePoints.insert(gap, at(600.0, 120), 10.0)!!, at(300.0, 60), 10.0)!!
        assertEquals(listOf(0L, 60_000L, 120_000L, 200_000L), t.map { it.time })
    }

    @Test
    fun skipsDuplicatesAndStandingStill() {
        val t = listOf(at(0.0, 0), at(100.0, 20))
        assertNull(LatePoints.insert(t, at(99.0, 19), 10.0))
        assertNull(LatePoints.insert(t, at(3.0, 10), 10.0))
    }

    @Test
    fun manualPauseIsNotCounted() {
        val t = listOf(at(0.0, 0), at(100.0, 20), at(900.0, 100), at(1000.0, 120))
        assertEquals(1000.0, LatePoints.length(t, emptyList()), 1.0)
        assertEquals(200.0, LatePoints.length(t, listOf(30_000L..90_000L)), 1.0)
    }
}
