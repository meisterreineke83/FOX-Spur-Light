package de.komoonlight

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class ToursViewModel(
    dataStore: DataStore<Preferences>,
    private val type: KomootClient.TourType,
    private val home: HomeViewModel,
) : LightViewModel<Unit>() {
    private val store = Store(dataStore)
    val client = KomootClient()

    val session = MutableStateFlow<KomootClient.Session?>(null)
    /** null = noch nicht geladen */
    val tours = MutableStateFlow<List<KomootClient.TourInfo>?>(null)
    val message = MutableStateFlow<String?>(null)
    val loading = MutableStateFlow(true)
    private var loadJob: Job? = null

    /** Beim Öffnen, nach dem Anmelden und nach einer Fahrt: fehlende Liste laden, Uploads nachholen. */
    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        home.syncPending()
        if (tours.value == null) load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading.value = true; message.value = null
            val s = store.session()
            session.value = s
            if (s != null) try {
                val list = client.tours(s, type)
                tours.value = list
                if (list.isEmpty()) message.value = "Keine Touren gefunden"
            } catch (e: KomootClient.AuthException) {
                store.save(null); session.value = null; message.value = "Bitte neu anmelden"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                message.value = "Keine Verbindung – antippen für neuen Versuch"
            }
            loading.value = false
        }
    }

    override fun onCleared() { client.close() }
}

/** „Past“ (gefahrene) oder „Future“ (geplante) Touren aus Komoot. */
class ToursScreen(
    sealedActivity: SealedLightActivity,
    private val type: KomootClient.TourType,
    private val home: HomeViewModel,
) : LightScreen<Unit, ToursViewModel>(sealedActivity) {

    override val viewModelClass: Class<ToursViewModel> get() = ToursViewModel::class.java
    override fun createViewModel() = ToursViewModel(lightContext.dataStore, type, home)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val session by viewModel.session.collectAsState()
        val tours by viewModel.tours.collectAsState()
        val loading by viewModel.loading.collectAsState()
        val message by viewModel.message.collectAsState()
        val sync by home.syncStatus.collectAsState()

        if (type == KomootClient.TourType.RECORDED) LaunchedEffect(Unit) {
            // Frisch hochgeladene Fahrt soll gleich in der Liste stehen
            val before = home.uploads.value
            home.uploads.collect { if (it != before) viewModel.load() }
        }

        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text(if (type == KomootClient.TourType.PLANNED) "Future" else "Past"),
                    modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
                )
                Column(Modifier.fillMaxSize().padding(horizontal = 1f.gridUnitsAsDp())) {
                    sync?.let {
                        LightText(it, LightTextVariant.Detail, lighten = true,
                            modifier = Modifier.lightClickable { home.syncPending() }.padding(bottom = 12.dp))
                    }
                    message?.let {
                        LightText(it, LightTextVariant.Detail, lighten = true,
                            modifier = Modifier.lightClickable { viewModel.load() }.padding(bottom = 12.dp))
                    }
                    when {
                        loading && tours == null -> LightText("Lade Touren…", LightTextVariant.Copy)
                        session == null -> {
                            LightText("Deine Touren kommen aus Komoot.", LightTextVariant.Copy)
                            LightText("Anmelden", LightTextVariant.Button, underline = true,
                                modifier = Modifier.lightClickable { navigateTo<Unit>({ LoginScreen(it) }) }.padding(vertical = 24.dp))
                        }
                        else -> TourList(tours.orEmpty(), session)
                    }
                }
            }
        }
    }

    @Composable
    private fun TourList(tours: List<KomootClient.TourInfo>, session: KomootClient.Session?) {
        LazyColumn(Modifier.fillMaxWidth()) {
            items(tours, key = { it.id }) { t ->
                Column(
                    Modifier.fillMaxWidth()
                        .lightClickable {
                            val s = session ?: return@lightClickable
                            navigateTo<Unit>({ NavScreen(it, TourRef(viewModel.client, s, t)) })
                        }
                        .padding(vertical = 12.dp)
                ) {
                    LightText(t.name, LightTextVariant.Copy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LightText(
                        listOfNotNull(formatDate(t.date), "%.1f km".format(t.distanceM / 1000)).joinToString(" · "),
                        LightTextVariant.Detail, lighten = true,
                    )
                }
            }
        }
    }
}
