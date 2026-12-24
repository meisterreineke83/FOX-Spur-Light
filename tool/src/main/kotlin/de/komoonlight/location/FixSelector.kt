package de.komoonlight.location

import de.komoonlight.geo.Geo
import de.komoonlight.geo.Pt
import java.util.TreeSet

/**
 * Macht aus zwei gleichzeitig laufenden Quellen (LightOS und GPS Logger) eine ruhige Spur:
 * - Es gilt immer nur eine Quelle; gewechselt wird erst, wenn sie [SILENT_MS] nichts Gutes liefert.
 * - Ältere Punkte als der letzte sind nie die aktuelle Position, sie füllen höchstens Lücken.
 * - Ungenaue Punkte zählen nur, solange es keine guten gibt.
 * - Einzelne unmögliche Sprünge (schneller als [maxSpeedMs]) werden verworfen.
 */
class FixSelector(private val maxSpeedMs: Double, private val goodAccuracyM: Double) {

    private var fromLightOs: Boolean? = null
    private var lastGoodAt = 0L
    private var last: GpsEvent.Fix? = null
    private var jumpsInRow = 0
    private val lightOsTimes = TreeSet<Long>()

    var jumps = 0; private set
    var switches = 0; private set

    /** Liefert, was verwendet werden soll, oder null, wenn der Punkt nicht gebraucht wird. */
    fun select(lightOs: Boolean, e: GpsEvent, now: Long): GpsEvent? = when (e) {
        is GpsEvent.Waiting -> e
        is GpsEvent.Late -> late(e.pt, e.accuracyM)
        is GpsEvent.Fix -> fix(lightOs, e, now)
    }

    private fun fix(lightOs: Boolean, e: GpsEvent.Fix, now: Long): GpsEvent? {
        val active = fromLightOs != null && now - lastGoodAt < SILENT_MS
        if (e.accuracyM > goodAccuracyM) return e.takeIf { !active }
        if (active && fromLightOs != lightOs) return null

        val t = e.pt.time ?: now
        val prev = last
        val prevT = prev?.pt?.time
        if (prev != null && prevT != null) {
            if (t <= prevT) return if (lightOs) null else late(e.pt, e.accuracyM)
            val metres = Geo.dist(prev.pt, e.pt) - prev.accuracyM - e.accuracyM
            // Bleibt es mehrmals dabei, war der alte Punkt falsch und nicht der neue
            if (metres > maxSpeedMs * maxOf(1.0, (t - prevT) / 1000.0) && ++jumpsInRow < MAX_JUMPS_IN_ROW) {
                jumps++
                return null
            }
        }
        jumpsInRow = 0
        if (fromLightOs != null && fromLightOs != lightOs) switches++
        fromLightOs = lightOs
        lastGoodAt = now
        last = e
        if (lightOs) lightOsTimes += t
        return e
    }

    /** Nachzügler nur dort, wo LightOS nichts hatte – sonst liefen zwei Spuren im Zickzack ineinander. */
    private fun late(p: Pt, accuracyM: Double): GpsEvent? {
        val t = p.time ?: return null
        val near = lightOsTimes.ceiling(t - COVERED_MS)
        return if (near != null && near <= t + COVERED_MS) null else GpsEvent.Late(p, accuracyM)
    }

    private companion object {
        const val SILENT_MS = 20_000L
        const val COVERED_MS = 10_000L
        const val MAX_JUMPS_IN_ROW = 3
    }
}
