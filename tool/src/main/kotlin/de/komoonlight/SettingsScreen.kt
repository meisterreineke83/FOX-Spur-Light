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
const val APP_VERSION = "0.16.0"

class SettingsViewModel(dataStore: DataStore<Preferences>, private val filesDir: java.io.File) : LightViewModel<Unit>() {
    private val store = Store(dataStore)

    val map = MutableStateFlow(true)
    val voice = MutableStateFlow(true)
    val screenOn = MutableStateFlow(true)
    val backgroundGps = MutableStateFlow(true)
    val loggedIn = MutableStateFlow(false)
    /** Gespeicherte Kartenkacheln in Bytes. */
    val mapBytes = MutableStateFlow(0L)

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        viewModelScope.launch {
            map.value = store.mapEnabled()
            voice.value = store.voiceEnabled()
            screenOn.value = store.screenOnEnabled()
            backgroundGps.value = store.backgroundGpsEnabled()
            loggedIn.value = store.session() != null
            mapBytes.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { de.komoonlight.trails.SpurMap.storedBytes(filesDir) }
        }
    }

    fun toggleMap() { map.value = !map.value; viewModelScope.launch { store.setMapEnabled(map.value) } }
    fun toggleVoice() { voice.value = !voice.value; viewModelScope.launch { store.setVoiceEnabled(voice.value) } }
    fun toggleBackgroundGps() { backgroundGps.value = !backgroundGps.value; viewModelScope.launch { store.setBackgroundGpsEnabled(backgroundGps.value) } }
    fun toggleScreenOn() { screenOn.value = !screenOn.value; viewModelScope.launch { store.setScreenOnEnabled(screenOn.value) } }
    fun clearMaps() = viewModelScope.launch { de.komoonlight.trails.SpurMap.clearAll(filesDir); mapBytes.value = 0 }
    fun logout() = viewModelScope.launch { store.save(null); loggedIn.value = false }
}

class SettingsScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, SettingsViewModel>(sealedActivity) {

    override val viewModelClass: Class<SettingsViewModel> get() = SettingsViewModel::class.java
    override fun createViewModel() = SettingsViewModel(lightContext.dataStore, lightContext.filesDir)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val map by viewModel.map.collectAsState()
        val voice by viewModel.voice.collectAsState()
        val screenOn by viewModel.screenOn.collectAsState()
        val backgroundGps by viewModel.backgroundGps.collectAsState()
        val loggedIn by viewModel.loggedIn.collectAsState()
        val mapBytes by viewModel.mapBytes.collectAsState()

        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Einstellungen"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
                Setting("KARTE", if (map) "AN" else "AUS") { viewModel.toggleMap() }
                Setting("ANSAGEN", if (voice) "AN" else "AUS") { viewModel.toggleVoice() }
                // Ohne Display misst LightOS kein GPS → Lücken in der Aufzeichnung
                Setting("DISPLAY BEI AUFNAHME", if (screenOn) "AN" else "AUS") { viewModel.toggleScreenOn() }
                // Test: GPS über einen Hintergrund-Job, damit das Display ausgehen darf
                Setting("GPS HINTERGRUND", if (backgroundGps) "AN" else "AUS") { viewModel.toggleBackgroundGps() }
                // Offline-Karten und unterwegs nachgeladene Kacheln; lassen sich neu laden
                Setting("KARTEN", if (mapBytes > 0) "%.0f MB LÖSCHEN".format(mapBytes / 1_000_000.0) else "LEER",
                    onClick = if (mapBytes > 0) ({ viewModel.clearMaps(); Unit }) else null)
                Setting("KOMOOT", if (loggedIn) "ABMELDEN" else "ANMELDEN") {
                    if (loggedIn) viewModel.logout() else navigateTo<Unit>({ LoginScreen(it) })
                }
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
