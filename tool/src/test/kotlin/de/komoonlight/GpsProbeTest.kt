package de.komoonlight

import de.komoonlight.geo.Pt
import de.komoonlight.location.GpsEvent
import de.komoonlight.location.GpsProbe
import kotlin.test.Test
import kotlin.test.assertEquals

class GpsProbeTest {
    private fun fix(t: Long) = GpsEvent.Fix(Pt(47.0, 7.0, time = t), 5.0)
    private fun late(t: Long) = GpsEvent.Late(Pt(47.0, 7.0, time = t), 5.0)

    @Test
    fun reportsSleepAndSources() {
        val p = GpsProbe { "${it / 1000}" }
        p.onEvent(true, fix(0))                         // sichtbar: zählt nicht
        p.onHidden(100_000)
        for (i in 1..5) p.onTick(100_000L + i * 2_000)  // 10 s wach, dann Schlaf
        p.onEvent(true, fix(101_000))
        p.onEvent(true, GpsEvent.Waiting("Kein neuer Fix"))
        p.onVisible(200_000)
        p.onEvent(false, late(150_000)); p.onEvent(false, late(50_000))
        assertEquals(
            "100–200 im Hintergrund\nSpur wach: 10 %, längste Lücke 90 s\n" +
                "LightOS: 1 Punkte\nKein neuer Fix\nGPS Logger: 0 Punkte, 1 nachgeliefert",
            p.report(200_000),
        )
    }

    @Test
    fun ignoresShortPhases() {
        val p = GpsProbe { "" }
        p.onHidden(0); p.onVisible(5_000)
        assertEquals("", p.report(6_000))
    }
}
