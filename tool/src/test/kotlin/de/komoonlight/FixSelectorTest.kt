package de.komoonlight

import de.komoonlight.geo.Pt
import de.komoonlight.location.FixSelector
import de.komoonlight.location.GpsEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class FixSelectorTest {
    private val s = FixSelector(maxSpeedMs = 8.0, goodAccuracyM = 30.0)

    private fun pt(m: Double, sec: Int) = Pt(47.55 + m / 111_195.0, 7.79, time = sec * 1000L)
    private fun fix(m: Double, sec: Int, acc: Double = 5.0) = GpsEvent.Fix(pt(m, sec), acc)
    private fun light(m: Double, sec: Int, acc: Double = 5.0) = s.select(true, fix(m, sec, acc), sec * 1000L)
    private fun logger(m: Double, sec: Int, at: Int = sec) = s.select(false, fix(m, sec), at * 1000L)

    @Test
    fun onlyOneSourceAtATime() {
        assertIs<GpsEvent.Fix>(light(0.0, 100))
        assertNull(logger(9.0, 101))
        assertIs<GpsEvent.Fix>(logger(30.0, 125))   // LightOS seit 25 s still → GPS Logger übernimmt
        assertNull(light(33.0, 127))                // und bleibt, solange er liefert
        assertEquals(1, s.switches)
    }

    @Test
    fun oldPointsNeverMovePositionBack() {
        assertIs<GpsEvent.Fix>(logger(100.0, 200))
        assertIs<GpsEvent.Late>(logger(80.0, 185, at = 201))
    }

    @Test
    fun latePointsOnlyWhereLightOsHadNothing() {
        light(0.0, 100); light(100.0, 200)
        assertNull(s.select(false, GpsEvent.Late(pt(5.0, 105), 5.0), 200_000))
        assertIs<GpsEvent.Late>(s.select(false, GpsEvent.Late(pt(50.0, 150), 5.0), 200_000))
    }

    @Test
    fun dropsJumpButFollowsIfItPersists() {
        light(0.0, 100)
        assertNull(light(500.0, 102))
        assertIs<GpsEvent.Fix>(light(5.0, 104))
        assertNull(light(900.0, 106)); assertNull(light(903.0, 108))
        assertIs<GpsEvent.Fix>(light(906.0, 110))
    }

    @Test
    fun roughFixesOnlyWithoutGoodOnes() {
        assertIs<GpsEvent.Fix>(light(0.0, 98, acc = 80.0))
        light(0.0, 100)
        assertNull(light(60.0, 102, acc = 80.0))
    }
}
