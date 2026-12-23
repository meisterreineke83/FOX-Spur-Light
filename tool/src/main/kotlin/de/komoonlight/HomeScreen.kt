package de.komoonlight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightFileShare
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import de.komoonlight.komoot.KomootClient
import de.komoonlight.ui.Pictogram
import de.komoonlight.ui.PictogramView
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Startscreen – kümmert sich nebenbei um Fahrten, die noch zu Komoot müssen. */
class HomeViewModel(
    dataStore: DataStore<Preferences>,
    private val fileShare: LightFileShare,
) : LightViewModel<Unit>() {
    private val store = Store(dataStore)
    private val client = KomootClient()

    /** Stand der Uploads zu Komoot, z. B. „1 Fahrt wartet auf Upload“. */
    val syncStatus = MutableStateFlow<String?>(null)
    /** Zählt fertige Uploads, damit „Past“ sich danach neu lädt. */
    val uploads = MutableStateFlow(0)
    /** Hinweis nach einer Fahrt, bei der nichts aufgezeichnet wurde. */
    val notice = MutableStateFlow<String?>(null)
    private var syncJob: Job? = null

    init { syncPending() }

    /** Beim Zurückkehren auf den Startscreen (z. B. nach einer Fahrt) Uploads nachholen. */
    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        syncPending()
    }

    /**
     * Lädt alle Aufzeichnungen hoch, die noch nicht bei Komoot sind.
     * Klappt es nicht (offline, abgemeldet), bleiben sie liegen und werden beim nächsten Mal versucht.
     */
    fun syncPending() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            val files = fileShare.list(TRACKS_DIR).filter { it.isFile }.map { it.name }
            val pending = pendingUploads(files, store.uploadedTracks())
            if (pending.isEmpty()) { syncStatus.value = null; return@launch }
            val s = store.session()
            if (s == null) { syncStatus.value = waiting(pending.size) + " – bitte anmelden"; return@launch }

            var done = 0
            var rejected: String? = null
            for (f in pending) {
                syncStatus.value = "Lade Fahrt hoch… (${done + 1}/${pending.size})"
                val gpx = fileShare.read("$TRACKS_DIR/$f") { it.readText() } ?: continue
                try {
                    client.uploadRecorded(s, gpx, uploadName(f), Activity.fromFileName(f).komootSport)
                    store.markUploaded(f)
                    done++
                } catch (e: KomootClient.AuthException) {
                    store.save(null)
                    syncStatus.value = waiting(pending.size - done) + " – bitte neu anmelden"
                    return@launch
                } catch (e: KomootClient.KomootException) {
                    rejected = e.message // liegt an dieser Fahrt – mit den übrigen weitermachen
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: java.io.IOException) {
                    syncStatus.value = waiting(pending.size - done) + " – kein Netz"
                    return@launch
                } catch (e: Exception) {
                    rejected = "Unerwarteter Fehler: ${e.message.orEmpty().take(80)}"
                }
            }
            uploads.value += done
            if (done < pending.size) {
                syncStatus.value = waiting(pending.size - done) + " – " + (rejected ?: "Datei nicht lesbar")
                return@launch
            }
            syncStatus.value = if (done == 1) "Fahrt bei Komoot gespeichert ✓" else "$done Fahrten bei Komoot gespeichert ✓"
        }
    }

    private fun waiting(n: Int) = if (n == 1) "1 Fahrt wartet auf Upload" else "$n Fahrten warten auf Upload"

    override fun onCleared() { client.close() }
}

/** Vier große Knöpfe: Rad, Wandern, gefahrene und geplante Touren. Einstellungen über das Zahnrad. */
@InitialScreen
class HomeScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, HomeViewModel>(sealedActivity) {

    override val viewModelClass: Class<HomeViewModel> get() = HomeViewModel::class.java
    override fun createViewModel() = HomeViewModel(lightContext.dataStore, lightContext.fileShare)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val sync by viewModel.syncStatus.collectAsState()
        val notice by viewModel.notice.collectAsState()
        val gap = Arrangement.spacedBy(0.7f.gridUnitsAsDp())

        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    center = LightTopBarCenter.Text("Spur"),
                    rightButton = LightBarButton.LightIcon(
                        icon = LightIcons.SETTINGS,
                        onClick = { navigateTo<Unit>({ SettingsScreen(it) }) },
                        contentDescription = "Einstellungen",
                    ),
                )
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp()).padding(top = 0.7f.gridUnitsAsDp()),
                    verticalArrangement = gap,
                ) {
                    // Aufzeichnen ohne Route geht immer – auch ohne Komoot-Anmeldung
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = gap) {
                        Tile("Bike", Pictogram.BIKE) { navigateTo<Unit>({ NavScreen(it, null, Activity.BIKE, viewModel.notice) }) }
                        Tile("Hike", Pictogram.BOOT) { navigateTo<Unit>({ NavScreen(it, null, Activity.HIKE, viewModel.notice) }) }
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = gap) {
                        Tile("Past", Pictogram.ARCHIVE) { openTours(KomootClient.TourType.RECORDED) }
                        Tile("Future", Pictogram.ROUTE) { openTours(KomootClient.TourType.PLANNED) }
                    }
                }
                // Feste Höhe, damit die Knöpfe nicht springen, wenn die Zeile erscheint
                Box(Modifier.fillMaxWidth().height(3f.gridUnitsAsDp()), contentAlignment = Alignment.Center) {
                    (notice ?: sync)?.let {
                        LightText(it, LightTextVariant.Detail, lighten = true, maxLines = 2, align = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 1f.gridUnitsAsDp())
                                .lightClickable { if (notice != null) viewModel.notice.value = null else viewModel.syncPending() })
                    }
                }
            }
        }
    }

    private fun openTours(type: KomootClient.TourType) {
        navigateTo<Unit>({ ToursScreen(it, type, viewModel) })
    }

    @Composable
    private fun RowScope.Tile(label: String, pictogram: Pictogram, onClick: () -> Unit) {
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .border(0.125f.gridUnitsAsDp(), LightThemeTokens.colors.content, RoundedCornerShape(0.7f.gridUnitsAsDp()))
                .lightClickable(role = Role.Button, onClick = onClick),
            verticalArrangement = Arrangement.spacedBy(0.6f.gridUnitsAsDp(), Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PictogramView(pictogram, sizeUnits = 5.75f)
            LightText(label, LightTextVariant.Copy)
        }
    }
}
