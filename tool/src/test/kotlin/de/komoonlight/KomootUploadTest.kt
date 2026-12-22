package de.komoonlight

import de.komoonlight.komoot.KomootClient
import kotlin.test.Test
import kotlin.test.assertEquals

class KomootUploadTest {

    @Test
    fun sendsSportAndName() {
        val url = KomootClient.uploadUrl("21.10.2026, 17:45 Radtour", "touringbicycle")
        assertEquals(
            "https://api.komoot.de/v007/tours/?data_type=gpx&sport=touringbicycle&name=21.10.2026%2C%2017%3A45%20Radtour",
            url,
        )
    }

    @Test
    fun showsReasonFromKomoot() {
        assertEquals("Komoot-Fehler 400: Invalid file", KomootClient.uploadError(400, """{"message":"Invalid file"}"""))
        assertEquals("Komoot-Fehler 500", KomootClient.uploadError(500, "<html>"))
    }
}
