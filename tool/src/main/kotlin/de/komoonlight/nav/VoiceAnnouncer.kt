package de.komoonlight.nav

import com.thelightphone.sdk.audio.LightAudio
import com.thelightphone.sdk.audio.LightAudioItem
import com.thelightphone.sdk.audio.LightAudioPlayback
import com.thelightphone.sdk.audio.LightAudioPlayer
import com.thelightphone.sdk.audio.LightAudioPlayerAvailability
import com.thelightphone.sdk.audio.LightAudioSource
import com.thelightphone.sdk.audio.LightAudioUsage
import com.thelightphone.sdk.audio.LightMediaMetadata
import com.thelightphone.sdk.audio.LightPlayerSpec
import com.thelightphone.sdk.audio.LightRepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Spielt die Sprachclips über den Audio-Player des Light-SDK ab.
 * Eine neue Ansage unterbricht eine laufende – die aktuellere ist wichtiger.
 *
 * Hält außerdem Spur bei ausgeschaltetem Display wach: Das SDK erlaubt Tools nur einen
 * Hintergrunddienst, und der ist für Audio (`detached-audio`). Während einer Aufzeichnung läuft
 * darin Stille in Schleife; Ansagen kommen über denselben Player, damit sie ihn nicht verdrängen.
 */
class VoiceAnnouncer(private val audio: LightAudio) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val player: LightAudioPlayer =
        audio.newPlayer(LightPlayerSpec(usage = LightAudioUsage.Speech))
    private var background: LightAudioPlayer? = null
    private var backgroundScope: CoroutineScope? = null

    var enabled = true

    /** true, wenn der Hintergrunddienst laufen sollte, aber verdrängt wurde (z. B. durch Musik). */
    val backgroundLost = MutableStateFlow(false)

    fun announce(e: NavEvent) {
        VoicePrompts.clipFor(e)?.let(::play)
    }

    fun play(assetPath: String) {
        if (!enabled) return
        val clip = item(assetPath, LightMediaMetadata(title = "Navigation"))
        val bg = background
        if (bg == null) {
            player.setMediaQueue(listOf(clip))
            player.play()
        } else {
            // Nach der Ansage geht es mit der Stille weiter (siehe Index-Beobachter unten)
            bg.repeatMode = LightRepeatMode.Off
            bg.setMediaQueue(listOf(clip, silence()))
            bg.play()
        }
    }

    fun startBackground() {
        if (background != null) return
        val bg = runCatching {
            audio.newPlayer(LightPlayerSpec(usage = LightAudioUsage.Speech, playback = LightAudioPlayback.Detached))
        }.getOrElse { backgroundLost.value = true; return }
        background = bg
        backgroundLost.value = false
        val s = CoroutineScope(SupervisorJob(scope.coroutineContext[kotlinx.coroutines.Job]) + Dispatchers.Main.immediate)
        backgroundScope = s
        playSilence(bg)
        s.launch { bg.currentMediaItemIndex.collect { if (it == 1) bg.repeatMode = LightRepeatMode.One } }
        s.launch { bg.error.collect { if (it != null) playSilence(bg) } }
        s.launch { bg.availability.collect { if (it == LightAudioPlayerAvailability.Refused) backgroundLost.value = true } }
        s.launch {
            var started = false
            bg.playWhenReady.collect { on ->
                if (on) started = true
                if (started) backgroundLost.value = !on
            }
        }
    }

    /** Nach einer Verdrängung wieder einschalten – nur auf Wunsch, weil das laufende Musik anhält. */
    fun resumeBackground() {
        stopBackground()
        startBackground()
    }

    fun stopBackground() {
        backgroundScope?.cancel(); backgroundScope = null
        background?.let { it.stop(); it.setMediaQueue(emptyList()); it.release() }
        background = null
        backgroundLost.value = false
    }

    private fun playSilence(bg: LightAudioPlayer) {
        bg.setMediaQueue(listOf(silence()))
        bg.repeatMode = LightRepeatMode.One
        bg.play()
    }

    private fun silence() = item(SILENCE, LightMediaMetadata(title = "Spur", artist = "Aufzeichnung läuft"))

    private fun item(assetPath: String, metadata: LightMediaMetadata) =
        LightAudioItem(source = LightAudioSource.AssetSource(assetPath), metadata = metadata, id = assetPath)

    fun release() {
        stopBackground()
        scope.cancel()
        player.release()
    }

    private companion object { const val SILENCE = "background/silence.wav" }
}
