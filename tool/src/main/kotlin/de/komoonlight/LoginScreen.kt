package de.komoonlight

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextField
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import de.komoonlight.komoot.KomootClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class LoginViewModel(dataStore: DataStore<Preferences>) : LightViewModel<Unit>() {
    private val store = Store(dataStore)
    private val client = KomootClient()

    val email = MutableStateFlow("")
    val password = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)
    val loading = MutableStateFlow(false)
    val done = MutableStateFlow(false)

    fun login() = viewModelScope.launch {
        if (email.value.isBlank() || password.value.isEmpty()) { message.value = "E-Mail und Passwort eingeben"; return@launch }
        loading.value = true; message.value = null
        try {
            store.save(client.login(email.value, password.value))
            password.value = ""
            done.value = true
        } catch (e: KomootClient.AuthException) {
            message.value = "Anmeldung abgelehnt"
        } catch (e: Exception) {
            message.value = "Keine Verbindung"
        } finally { loading.value = false }
    }

    override fun onCleared() { client.close() }
}

/** Anmeldung bei Komoot; schließt sich nach Erfolg von selbst. */
class LoginScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, LoginViewModel>(sealedActivity) {

    override val viewModelClass: Class<LoginViewModel> get() = LoginViewModel::class.java
    override fun createViewModel() = LoginViewModel(lightContext.dataStore)

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val email by viewModel.email.collectAsState()
        val password by viewModel.password.collectAsState()
        val loading by viewModel.loading.collectAsState()
        val message by viewModel.message.collectAsState()
        val done by viewModel.done.collectAsState()
        LaunchedEffect(done) { if (done) goBack() }

        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Komoot"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
                Column(Modifier.fillMaxSize().padding(horizontal = 1f.gridUnitsAsDp())) {
                    message?.let {
                        LightText(it, LightTextVariant.Detail, lighten = true, modifier = Modifier.padding(bottom = 12.dp))
                    }
                    LightTextField(
                        label = "E-Mail:", value = email, placeholder = "deine@mail.de",
                        onClick = { edit("E-Mail", email) { viewModel.email.value = it.trim() } },
                    )
                    Spacer(Modifier.height(16.dp))
                    LightTextField(
                        label = "Passwort:", value = "•".repeat(password.length), placeholder = "Passwort",
                        onClick = { edit("Passwort", "") { viewModel.password.value = it } },
                    )
                    Spacer(Modifier.height(32.dp))
                    LightText(
                        if (loading) "Anmelden…" else "Anmelden", LightTextVariant.Button,
                        modifier = Modifier.lightClickable(enabled = !loading) { viewModel.login() }.padding(vertical = 12.dp),
                    )
                    LightText(
                        "Das Passwort wird nicht gespeichert, nur ein Komoot-Token.",
                        LightTextVariant.Fine, lighten = true, modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
    }

    private fun edit(title: String, initial: String, onResult: (String) -> Unit) {
        navigateTo<String>({ TextEditorScreen(it, title, initial) }) { result -> onResult(result) }
    }
}
