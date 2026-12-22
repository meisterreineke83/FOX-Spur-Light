package de.komoonlight

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class SettingsTest {
    @Test
    fun shownVersionMatchesToolVersion() {
        assertTrue("versionName = \"$APP_VERSION\"" in File("lighttool.toml").readText())
    }
}
