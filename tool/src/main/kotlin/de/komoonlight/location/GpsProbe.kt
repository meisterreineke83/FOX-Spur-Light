package de.komoonlight.location

/**
 * Protokoll, was passiert, während Spur nicht zu sehen ist (Display aus, andere App):
 * Blieb Spur wach? Welche Quelle hat Punkte geliefert? Je Abschnitt eine kurze Zusammenfassung.
 */
class GpsProbe(private val clock: (Long) -> String) {

    private class Phase(val start: Long) {
        var end: Long? = null
        var ticks = 0
        var lastTick = start
        var longestGapMs = 0L
        var lightOs = 0
        var logger = 0
        var late = 0
        var lightOsReason: String? = null
    }

    private val phases = ArrayDeque<Phase>()
    private val hidden: Phase? get() = phases.lastOrNull()?.takeIf { it.end == null }

    fun onHidden(now: Long) {
        if (hidden != null) return
        phases += Phase(now)
        while (phases.size > MAX_PHASES) phases.removeFirst()
    }

    fun onVisible(now: Long) {
        hidden?.let { it.longestGapMs = maxOf(it.longestGapMs, now - it.lastTick); it.end = now }
    }

    /** Alle [TICK_MS] aufrufen. Fehlen Ticks, hat das System Spur schlafen gelegt. */
    fun onTick(now: Long) {
        hidden?.let { it.longestGapMs = maxOf(it.longestGapMs, now - it.lastTick); it.lastTick = now; it.ticks++ }
    }

    fun onEvent(fromLightOs: Boolean, e: GpsEvent) {
        when (e) {
            is GpsEvent.Fix -> hidden?.let { if (fromLightOs) it.lightOs++ else it.logger++ }
            // Nachgeliefert wird oft erst nach dem Einschalten → nach der Zeit des Punkts zuordnen
            is GpsEvent.Late -> e.pt.time?.let { t -> phases.lastOrNull { t >= it.start && t <= (it.end ?: Long.MAX_VALUE) } }?.let { it.late++ }
            is GpsEvent.Waiting -> if (fromLightOs) hidden?.lightOsReason = e.reason
        }
    }

    /** Lesbarer Bericht, neuester Abschnitt zuerst. */
    fun report(now: Long): String = phases.reversed().filter { (it.end ?: now) - it.start >= MIN_PHASE_MS }.joinToString("\n\n") {
        val end = it.end ?: now
        val awake = (it.ticks * TICK_MS * 100 / (end - it.start)).coerceIn(0, 100)
        listOfNotNull(
            "${clock(it.start)}–${clock(end)} im Hintergrund",
            "Spur wach: $awake %, längste Lücke ${it.longestGapMs / 1000} s",
            "LightOS: ${it.lightOs} Punkte",
            it.lightOsReason,
            "GPS Logger: ${it.logger} Punkte, ${it.late} nachgeliefert",
        ).joinToString("\n")
    }

    companion object {
        const val TICK_MS = 2_000L
        private const val MAX_PHASES = 4
        private const val MIN_PHASE_MS = 20_000L
    }
}
