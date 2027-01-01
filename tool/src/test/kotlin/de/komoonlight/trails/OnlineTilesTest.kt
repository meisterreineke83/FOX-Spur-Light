package de.komoonlight.trails

import de.komoonlight.trails.corridor.FetchResult
import de.komoonlight.trails.corridor.OnlineTiles
import de.komoonlight.trails.corridor.TileKey
import de.komoonlight.trails.corridor.TileLater
import de.komoonlight.trails.corridor.TileStorage
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OnlineTilesTest {
    private val tileJson = """{"tiles":["https://tiles.example/v1/{z}/{x}/{y}.pbf"]}""".toByteArray()
    private val key = TileKey(TileKey.Kind.Vector, 14, 8505, 5830)

    @Test
    fun missingTileIsFetchedAndStored() {
        val storage = TileStorage(Files.createTempDirectory("tiles").toFile())
        val asked = mutableListOf<String>()
        val online = OnlineTiles(storage, { url ->
            asked += url
            if ("tiles.openfreemap.org" in url) FetchResult.Ok(tileJson) else FetchResult.Ok(byteArrayOf(1, 2, 3))
        })
        storage.onMiss = online::fill
        assertContentEquals(byteArrayOf(1, 2, 3), storage.read(key))
        assertEquals("https://tiles.example/v1/14/8505/5830.pbf", asked.last())
        // Beim zweiten Mal von der Ablage, ohne Netz
        storage.read(key)
        assertEquals(2, asked.size)
    }

    @Test
    fun noNetworkMeansLaterAndThenAPause() {
        val storage = TileStorage(Files.createTempDirectory("tiles").toFile())
        var calls = 0
        var t = 0L
        val online = OnlineTiles(storage, { calls++; FetchResult.Failed("offline") }, now = { t })
        storage.onMiss = online::fill
        assertFailsWith<TileLater> { storage.read(key) }
        assertTrue(online.offline.value)
        assertFailsWith<TileLater> { storage.read(key) }
        assertEquals(1, calls) // in der Pause wird nicht gefragt
        t += OnlineTiles.OFFLINE_PAUSE_MS + 1
        assertFailsWith<TileLater> { storage.read(key) }
        assertEquals(2, calls)
    }

    @Test
    fun readLocalNeverFetches() {
        val storage = TileStorage(Files.createTempDirectory("tiles").toFile())
        storage.onMiss = { error("darf nicht laden") }
        assertEquals(null, storage.readLocal(key))
    }
}
