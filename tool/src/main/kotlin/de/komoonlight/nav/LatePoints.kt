package de.komoonlight.nav

import de.komoonlight.geo.Geo
import de.komoonlight.geo.Pt

/**
 * Punkte, die GPS Logger verspätet nachliefert (Display aus, Funkloch), zeitlich richtig einsortieren.
 * Statt eines Sprungs steht dann die wirklich gefahrene Strecke im Track.
 */
object LatePoints {

    /**
     * Fügt [p] ein oder liefert null, wenn er nichts beiträgt: ohne Zeit, zu nah an einem
     * vorhandenen Punkt ([minGapMs]) oder im Stand (näher als [minMoveM] am Vorgänger).
     */
    fun insert(track: List<Pt>, p: Pt, minMoveM: Double, minGapMs: Long = 2_000): List<Pt>? {
        val t = p.time ?: return null
        val i = track.indexOfLast { (it.time ?: Long.MIN_VALUE) <= t } + 1
        val before = track.getOrNull(i - 1)
        val after = track.getOrNull(i)
        if (before?.time != null && t - before.time < minGapMs) return null
        if (after?.time != null && after.time - t < minGapMs) return null
        if (before != null && Geo.dist(before, p) < minMoveM) return null
        return track.subList(0, i) + p + track.subList(i, track.size)
    }

    /** Länge des Tracks; Abschnitte, in denen von Hand pausiert wurde ([pauses]), zählen nicht. */
    fun length(track: List<Pt>, pauses: List<LongRange>): Double = track.zipWithNext().sumOf { (a, b) ->
        val from = a.time; val to = b.time
        if (from != null && to != null && pauses.any { it.first in from..to }) 0.0 else Geo.dist(a, b)
    }
}
