package de.komoonlight.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import de.komoonlight.geo.Pt
import de.komoonlight.trails.SpurMap
import de.komoonlight.trails.render.LineOverlay
import de.komoonlight.trails.render.MapMarker
import de.komoonlight.trails.render.MapView
import de.komoonlight.trails.render.MapViewState
import de.komoonlight.trails.render.Mercator
import de.komoonlight.trails.render.TrackOverlay
import de.komoonlight.trails.track.TrackProfile
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.pow

/**
 * Die Trails-Karte (Vektorkarte mit Höhenlinien, drehen und kippen mit zwei Fingern) mit Spurs
 * Steuerung: Bildmitte und Zoom (als Radius in Metern) kommen aus dem ViewModel wie bei der alten Karte.
 */
@Composable
fun TopoMap(
    route: TrackProfile?,
    track: List<Pt>,
    position: Pt?,
    /** Bildmitte; null → eigene Position bzw. Routenanfang. */
    center: Pt?,
    headingDeg: Double?,
    radiusM: Double,
    mapOn: Boolean,
    dark: Boolean,
    filesDir: File,
    onPan: (Pt) -> Unit,
    onZoom: (Double) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val state = remember { MapViewState().apply { framed = true } }
    val routeOverlay = remember(route) { route?.let { TrackOverlay(it) } }
    val trail = remember(track) {
        if (track.size < 2) null
        else LineOverlay(DoubleArray(track.size) { track[it].lat }, DoubleArray(track.size) { track[it].lon })
    }
    val cache = if (mapOn) remember(dark) { SpurMap.cache(filesDir, dark) } else null
    val mid = center ?: position ?: route?.let { Pt(it.lat[0], it.lon[0]) }
    val pan by rememberUpdatedState(onPan)
    val zoomed by rememberUpdatedState(onZoom)
    val radiusNow by rememberUpdatedState(radiusM)

    BoxWithConstraints(modifier) {
        val halfPx = with(LocalDensity.current) { minOf(maxWidth, maxHeight).toPx() } / 2
        val lat = mid?.lat ?: 50.0

        LaunchedEffect(mid) {
            if (mid != null) { state.centerX = Mercator.x(mid.lon); state.centerY = Mercator.y(mid.lat) }
        }
        LaunchedEffect(radiusM, halfPx) { state.zoom = zoomFor(radiusM, lat, halfPx) }
        // Zwei-Finger-Zoom zurückmelden, damit +/− danach von dort aus weiterzoomen
        LaunchedEffect(halfPx) {
            snapshotFlow { state.zoom }.collect { z ->
                val r = radiusFor(z, lat, halfPx)
                if (abs(r - radiusNow) / radiusNow > 0.02) zoomed(r)
            }
        }

        MapView(
            state = state,
            cache = cache,
            track = routeOverlay,
            trail = trail,
            marker = position?.let { MapMarker(Mercator.x(it.lon), Mercator.y(it.lat), usable = true, headingDeg = headingDeg) },
            onUserMove = { pan(Pt(Mercator.lat(state.centerY), Mercator.lon(state.centerX))) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Metre pro Pixel bei Zoom 0 am Äquator (512-px-Kacheln). */
private const val M_PER_PX_Z0 = 78_271.517

private fun zoomFor(radiusM: Double, lat: Double, halfPx: Float): Double =
    log2(M_PER_PX_Z0 * cos(Math.toRadians(lat)) * halfPx / radiusM)
        .coerceIn(Mercator.MIN_ZOOM.toDouble(), Mercator.MAX_ZOOM.toDouble())

private fun radiusFor(zoom: Double, lat: Double, halfPx: Float): Double =
    M_PER_PX_Z0 * cos(Math.toRadians(lat)) * halfPx / 2.0.pow(zoom)
