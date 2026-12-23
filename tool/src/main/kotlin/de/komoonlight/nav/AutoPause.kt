package de.komoonlight.nav

import de.komoonlight.geo.Geo
import de.komoonlight.geo.Pt

/**
 * Erkennt Stillstand: Bewegt man sich [stopAfterMs] lang nicht weiter als [radiusM]
 * (GPS-Rauschen), gilt die Fahrt als pausiert – bis man den Radius wieder verlässt.
 * Zählt dabei die reine Bewegungszeit.
 */
class AutoPause(
    private val radiusM: Double = 10.0,
    private val stopAfterMs: Long = 20_000,
) {
    var paused = false
        private set

    /** Bewegungszeit in ms (Pausen zählen nicht). */
    var movingMs = 0L
        private set

    private var anchor: Pt? = null
    private var last: Pt? = null
    /** Bewegungszeit am Bezugspunkt – das Warten bis zur Pause zählt nicht mit. */
    private var movingAtAnchor = 0L

    /**
     * Neuer GPS-Punkt (mit Zeitstempel). Liefert true, wenn der Punkt zur Aufzeichnung gehört,
     * false während einer Pause.
     */
    fun update(p: Pt): Boolean {
        val t = p.time ?: return !paused
        val a = anchor
        if (a == null || a.time == null) {
            anchor = p; last = p; movingAtAnchor = movingMs
            return true
        }
        if (Geo.dist(a, p) <= radiusM) {
            // steht (noch) – nach stopAfterMs pausieren
            if (!paused && t - a.time >= stopAfterMs) { paused = true; movingMs = movingAtAnchor }
        } else {
            // bewegt sich: neuer Bezugspunkt, Pause vorbei
            val wasPaused = paused
            anchor = p
            paused = false
            if (!wasPaused) last?.time?.let { lt -> if (t > lt) movingMs += t - lt }
            movingAtAnchor = movingMs
            last = p
            return true
        }
        if (!paused) last?.time?.let { lt -> if (t > lt) movingMs += t - lt }
        last = p
        return !paused
    }

    /** Nach einer Pause von Hand: neu ansetzen, ohne die Lücke als Bewegung zu zählen. */
    fun resume() {
        paused = false; anchor = null; last = null
    }

    fun reset() {
        paused = false; movingMs = 0; movingAtAnchor = 0; anchor = null; last = null
    }
}
