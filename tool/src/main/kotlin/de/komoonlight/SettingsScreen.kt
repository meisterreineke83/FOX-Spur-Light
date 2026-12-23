package de.komoonlight

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Muss zu versionName in lighttool.toml passen (prüft SettingsTest). */
const val APP_VERSION = "0.14.0"

class SettingsViewModel(dataStore: DataStore<Preferences>) : LightViewModel<Unit>() {
    private val store = Store(dataStore)

    val map = MutableStateFlow(true)
    val voice = MutableStateFlow(true)
    val background = MutableStateFlow(true)
    val loggedIn = MutableStateFlow(false)

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        viewModelScope.launch {
            map.value = store.mapEnabled()
            voice.value = store.voiceEnabled()
            background.value = store.backgroundEnabled()
            loggedIn.value = store.session() != null
        }
    }

    fun toggleMap() { map.value = !map.value; viewModelScope.launch { store.setMapEnabled(map.value) } }
    fun toggleVoice() { voice.value = !voice.value; viewModelScope.launch { store.setVoiceEnabled(voice.value) } }
    fun toggleBackground() { background.value = !background.value; viewModelScope.launch { store.setBackgroundEnabled(background.value) } }
    fun logout() = viewModelScope.launch { store.save(null); loggedIn.value = false }
}

class SettingsScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, SettingsViewModel>(sealedActivity) {

    override val viewModelClass: Class<SettingsViewModel> get() = SettingsViewModel::class.java
    override fun createViewModel() = SettingsViewModel(lightContext.dataStore)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val map by viewModel.map.collectAsState()
        val voice by viewModel.voice.collectAsState()
        val background by viewModel.background.collectAsState()
        val loggedIn by viewModel.loggedIn.collectAsState()

        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Einstellungen"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
                Setting("KARTE", if (map) "AN" else "AUS") { viewModel.toggleMap() }
                Setting("ANSAGEN", if (voice) "AN" else "AUS") { viewModel.toggleVoice() }
                Setting("HINTERGRUND", if (background) "AN" else "AUS") { viewModel.toggleBackground() }
                Setting("KOMOOT", if (loggedIn) "ABMELDEN" else "ANMELDEN") {
                    if (loggedIn) viewModel.logout() else navigateTo<Unit>({ LoginScreen(it) })
                }
                Setting("GPS-PROTOKOLL", "ANSEHEN") { navigateTo<Unit>({ GpsReportScreen(it) }) }
                Setting("VERSION", APP_VERSION, onClick = null)
            }
        }
    }

    @Composable
    private fun Setting(label: String, value: String, onClick: (() -> Unit)?) {
        Row(
            Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.lightClickable(onClick = onClick) else Modifier)
                .height(3.35f.gridUnitsAsDp())
                .padding(horizontal = 1f.gridUnitsAsDp()),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LightText(label, LightTextVariant.Copy)
            LightText(value, LightTextVariant.Copy, lighten = true)
        }
    }
}

class GpsReportViewModel(dataStore: DataStore<Preferences>) : LightViewModel<Unit>() {
    val text = MutableStateFlow("")
    init {
        viewModelScope.launch {
            text.value = Store(dataStore).gpsReport()
                ?: "Noch nichts protokolliert. Starte eine Aufzeichnung und schalte das Display mindestens 20 Sekunden aus."
        }
    }
}

/** Was bei der letzten Aufzeichnung im Hintergrund passiert ist – zur Fehlersuche. */
class GpsReportScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, GpsReportViewModel>(sealedActivity) {

    override val viewModelClass: Class<GpsReportViewModel> get() = GpsReportViewModel::class.java
    override fun createViewModel() = GpsReportViewModel(lightContext.dataStore)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val text by viewModel.text.collectAsState()
        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("GPS-Protokoll"),
                )
                LightScrollView(Modifier.weight(1f).fillMaxWidth()) {
                    LightText(text, LightTextVariant.Detail, modifier = Modifier.padding(1f.gridUnitsAsDp()))
                }
            }
        }
    }
}
