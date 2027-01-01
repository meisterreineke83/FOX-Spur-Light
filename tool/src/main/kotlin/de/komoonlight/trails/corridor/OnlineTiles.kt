package de.komoonlight.trails.corridor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Eine Kachel fehlt und lässt sich gerade nicht holen (kein Netz): später noch einmal versuchen. */
class TileLater : Exception()

/**
 * Spur: lädt fehlende Kacheln beim Zeichnen nach, solange Netz da ist – Trails zeigt nur, was
 * vorher heruntergeladen wurde. Was geholt wird, bleibt auf dem Phone und wirkt danach offline.
 *
 * Ohne Netz wird [OFFLINE_PAUSE_MS] lang gar nicht gefragt, damit die Karte nicht hängt.
 */
class OnlineTiles(
    private val storage: TileStorage,
    private val fetcher: TileFetcher = HttpTileFetcher(timeoutMs = 10_000),
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var vectorTemplate: String? = null
    @Volatile private var offlineUntil = 0L

    private val _offline = MutableStateFlow(false)
    /** True, solange die letzte Anfrage am fehlenden Netz scheiterte. */
    val offline: StateFlow<Boolean> = _offline

    /** Für [TileStorage.onMiss]: holt [key], wirft [TileLater], wenn es gerade nicht geht. */
    @Synchronized
    fun fill(key: TileKey) {
        if (storage.has(key)) return
        if (now() < offlineUntil) throw TileLater()
        val template = when (key.kind) {
            TileKey.Kind.Vector -> vectorTemplate ?: fetchTemplate()
            TileKey.Kind.Terrain -> TileSources.TERRAIN_TEMPLATE
        }
        when (val r = fetcher.fetch(TileSources.url(template, key))) {
            is FetchResult.Ok ->
                if (TileCheck.looksValid(key, r.bytes)) storage.write(key, r.bytes) else failed()
            FetchResult.Empty -> storage.write(key, ByteArray(0))
            is FetchResult.Failed -> failed()
        }
        _offline.value = false
    }

    private fun fetchTemplate(): String {
        val r = fetcher.fetch(TileSources.OPENFREEMAP_TILEJSON)
        val t = (r as? FetchResult.Ok)?.let { CorridorDownloader.vectorTemplate(it.bytes) } ?: failed()
        vectorTemplate = t
        return t
    }

    private fun failed(): Nothing {
        offlineUntil = now() + OFFLINE_PAUSE_MS
        _offline.value = true
        throw TileLater()
    }

    companion object {
        const val OFFLINE_PAUSE_MS = 30_000L
    }
}
