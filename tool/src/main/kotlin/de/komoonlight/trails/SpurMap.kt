package de.komoonlight.trails

import de.komoonlight.geo.Pt
import de.komoonlight.trails.corridor.CorridorDownloader
import de.komoonlight.trails.corridor.CorridorPlan
import de.komoonlight.trails.corridor.DownloadOutcome
import de.komoonlight.trails.corridor.DownloadProgress
import de.komoonlight.trails.corridor.HttpTileFetcher
import de.komoonlight.trails.corridor.OnlineTiles
import de.komoonlight.trails.corridor.PlannedTile
import de.komoonlight.trails.corridor.TileSources
import de.komoonlight.trails.corridor.TileStorage
import de.komoonlight.trails.corridor.tileMutex
import de.komoonlight.trails.dem.DemSource
import de.komoonlight.trails.gpx.GpxDocument
import de.komoonlight.trails.gpx.GpxPoint
import de.komoonlight.trails.render.MapStyle
import de.komoonlight.trails.render.TileCache
import de.komoonlight.trails.render.TileRenderer
import de.komoonlight.trails.track.TrackProfile
import com.thelightphone.sdk.LightJob
import com.thelightphone.sdk.LightJobHandler
import com.thelightphone.sdk.LightJobResult
import com.thelightphone.sdk.LightWork
import com.thelightphone.sdk.SealedLightContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Komoot-Route als Trails-Profil (Höhen, Distanz, Höhenmeter). */
fun profileOf(route: List<Pt>): TrackProfile? =
    if (route.size < 2) null
    else TrackProfile.from(GpxDocument(null, listOf(route.map { GpxPoint(it.lat, it.lon, it.alt) }), emptyList()))

/** Was für die Offline-Karte einer Tour auf dem Phone ist. */
class Coverage(val plan: CorridorPlan, val missing: List<PlannedTile>, val storedBytes: Long) {
    val complete get() = missing.isEmpty()
    val nextBytesEstimate get() = plan.estimateBytes(missing.take(TileSources.MAX_TILES_PER_RUN))
}

/**
 * Die Trails-Karte in Spur: eine Kachelablage, Höhenmodell und gezeichnete Kacheln für die ganze App.
 * Fehlende Kacheln werden bei Netz nachgeladen ([OnlineTiles]); „Offline laden“ holt den Streifen
 * um eine Tour vorab ([CorridorDownloader], wie in Trails).
 */
object SpurMap {
    const val ATTRIBUTION = "© OpenStreetMap · OpenFreeMap"

    @Volatile private var storage: TileStorage? = null
    @Volatile private var online: OnlineTiles? = null
    @Volatile private var dem: DemSource? = null
    @Volatile private var cache: TileCache? = null

    fun storage(filesDir: File): TileStorage = storage ?: synchronized(this) {
        storage ?: TileStorage(File(filesDir, "tiles")).also { s ->
            val o = OnlineTiles(s)
            s.onMiss = o::fill
            online = o
            storage = s
        }
    }

    /** True, solange fehlende Kacheln mangels Netz nicht geholt werden konnten. */
    fun offline(filesDir: File): StateFlow<Boolean> { storage(filesDir); return online!!.offline }

    private fun dem(filesDir: File): DemSource = dem ?: synchronized(this) {
        dem ?: DemSource(storage(filesDir)).also { dem = it }
    }

    fun cache(filesDir: File, dark: Boolean): TileCache = synchronized(this) {
        cache?.takeIf { it.style.dark == dark } ?: run {
            cache?.close()
            TileCache(TileRenderer(storage(filesDir), MapStyle(dark), dem(filesDir))).also { cache = it }
        }
    }

    /**
     * Gezeichnete Kacheln vergessen, z. B. nach einem Download (leere Stellen neu zeichnen).
     * Nicht schließen: eine offene Karte hält denselben Cache.
     */
    fun reset() = synchronized(this) { cache?.clear() }

    fun storedBytes(filesDir: File): Long =
        File(filesDir, "tiles").walkTopDown().filter { it.isFile }.sumOf { it.length() }

    suspend fun clearAll(filesDir: File) {
        tileMutex.withLock { withContext(Dispatchers.IO) { storage(filesDir).retainOnly(emptySet()) } }
        reset()
    }

    // ---- Offline laden (Trails: MapDownloads) ----

    const val JOB = "spur-map-download"
    private const val INPUT_TOUR = "tour"

    sealed interface State {
        object Idle : State
        class Running(val tourId: String, val progress: DownloadProgress?) : State
        class Finished(val tourId: String, val outcome: DownloadOutcome) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private fun routeFile(filesDir: File, tourId: String) = File(filesDir, "routes/${tourId.filter { it.isLetterOrDigit() }}.trk")

    fun plan(profile: TrackProfile) = CorridorPlan.build(profile.lat, profile.lon, profile.cumDistM)

    suspend fun coverage(filesDir: File, profile: TrackProfile): Coverage = withContext(Dispatchers.IO) {
        val plan = plan(profile)
        val s = storage(filesDir)
        val missing = plan.tiles.filter { !s.has(it.key) }
        Coverage(plan, missing, s.bytes(plan.keys))
    }

    /**
     * Startet den Download als LightJob: Laut Trails friert LightOS das Tool bei aus­geschaltetem
     * Display ein, außer ein Job läuft. Vom Nutzer gestartet, nie von selbst wiederholt (OpenFreeMap-Regeln).
     */
    suspend fun start(context: SealedLightContext, tourId: String, profile: TrackProfile) {
        withContext(Dispatchers.IO) {
            routeFile(context.filesDir, tourId).apply { parentFile?.mkdirs() }.outputStream().use { profile.write(it) }
        }
        stoppedByUser = false
        _state.value = State.Running(tourId, null)
        if (!LightWork.enqueue(context, JOB, mapOf(INPUT_TOUR to tourId))) {
            _state.value = State.Finished(tourId, DownloadOutcome.Failed("Download-Job nicht registriert", 0.0))
        }
    }

    @Volatile private var stoppedByUser = false

    fun stop(context: SealedLightContext) {
        stoppedByUser = true
        LightWork.cancel(context, JOB)
        _state.value = State.Idle
    }

    internal suspend fun runJob(context: SealedLightContext, tourId: String): LightJobResult {
        _state.value = State.Running(tourId, null)
        try {
            val profile = withContext(Dispatchers.IO) {
                routeFile(context.filesDir, tourId).takeIf { it.exists() }?.inputStream()?.use { TrackProfile.read(it) }
            } ?: throw IllegalStateException("Route nicht gefunden")
            val outcome = CorridorDownloader(storage(context.filesDir), HttpTileFetcher())
                .run(plan(profile)) { _state.value = State.Running(tourId, it) }
            reset()
            _state.value = State.Finished(tourId, outcome)
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (!stoppedByUser) _state.value = State.Finished(tourId, DownloadOutcome.Failed("vom System gestoppt", 0.0))
            throw e
        } catch (e: Throwable) {
            _state.value = State.Finished(tourId, DownloadOutcome.Failed(e.toString(), 0.0))
            return LightJobResult.Error(e.toString())
        } finally {
            if ((_state.value as? State.Running)?.tourId == tourId) _state.value = State.Idle
        }
        return LightJobResult.Success(outputFilePath = null, message = null)
    }

    /** SDK 0.4.x reicht Job-Eingaben als „key=value“ weiter – Präfix abschneiden (wie Trails). */
    internal fun tourIdOf(input: Map<String, String>) = input[INPUT_TOUR]?.removePrefix("$INPUT_TOUR=")
}

@LightJob(SpurMap.JOB)
val spurMapDownloadJob: LightJobHandler = { context, input ->
    val id = SpurMap.tourIdOf(input)
    if (id == null) LightJobResult.Error("Keine Tour") else SpurMap.runJob(context, id)
}
