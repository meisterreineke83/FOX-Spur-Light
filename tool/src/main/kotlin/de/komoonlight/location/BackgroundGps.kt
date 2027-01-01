package de.komoonlight.location

import com.thelightphone.sdk.LightJob
import com.thelightphone.sdk.LightJobHandler
import com.thelightphone.sdk.LightJobResult
import com.thelightphone.sdk.LightWork
import com.thelightphone.sdk.SealedLightContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Test: GPS in einem LightJob weiterlaufen lassen, solange aufgezeichnet wird.
 *
 * Trails hat beobachtet, dass LightOS ein Tool bei ausgeschaltetem Display einfriert, außer ein
 * Job läuft. Ob LightOS dann auch das GPS weiter liefert, soll dieser Test zeigen.
 *
 * WorkManager beendet Jobs nach etwa 10 Minuten. Deshalb läuft jeder Job [RUN_MS] lang und stellt
 * vorher den nächsten ein – abwechselnd unter zwei Namen, damit er sich nicht selbst ersetzt.
 */
object BackgroundGps {
    const val JOB = "spur-background-gps"
    private const val TAG_A = "spur-gps-a"
    private const val TAG_B = "spur-gps-b"
    private const val INPUT_TAG = "tag"
    private const val RUN_MS = 9L * 60_000

    @Volatile var active = false
        private set

    private val _events = MutableSharedFlow<GpsEvent>(extraBufferCapacity = 256)
    /** Positionen aus dem Job; die Aufzeichnung verwirft, was sie schon hat (gleicher Zeitstempel). */
    val events: SharedFlow<GpsEvent> = _events

    /** @return false, wenn der Job nicht eingestellt werden konnte. */
    fun start(context: SealedLightContext): Boolean {
        if (active) return true
        active = true
        val ok = LightWork.enqueue(context, JOB, mapOf(INPUT_TAG to TAG_A), tag = TAG_A)
        if (!ok) active = false
        return ok
    }

    fun stop(context: SealedLightContext) {
        if (!active) return
        active = false
        LightWork.cancel(context, TAG_A)
        LightWork.cancel(context, TAG_B)
    }

    internal suspend fun run(context: SealedLightContext, input: Map<String, String>): LightJobResult {
        if (!active) return LightJobResult.Success(outputFilePath = null, message = null)
        // SDK 0.4.x reicht Eingaben als „key=value“ weiter (siehe Trails)
        val tag = input[INPUT_TAG]?.removePrefix("$INPUT_TAG=") ?: TAG_A
        withTimeoutOrNull(RUN_MS) {
            lightOsLocations().takeWhile { active }.collect { _events.emit(it) }
        }
        if (active) {
            val next = if (tag == TAG_A) TAG_B else TAG_A
            LightWork.enqueue(context, JOB, mapOf(INPUT_TAG to next), tag = next)
        }
        return LightJobResult.Success(outputFilePath = null, message = null)
    }
}

@LightJob(BackgroundGps.JOB)
val spurBackgroundGpsJob: LightJobHandler = { context, input -> BackgroundGps.run(context, input) }
