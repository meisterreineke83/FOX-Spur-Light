package de.komoonlight.trails.corridor

import java.io.File

/**
 * Downloaded tiles on disk, shared by all tracks. A zero-byte file marks a tile the server has
 * no data for (sea, outside coverage), so the map can still count as ready.
 */
class TileStorage(val root: File) {
    /**
     * Spur: holt eine fehlende Kachel (online), bevor [read] aufgibt. Darf [TileLater] werfen,
     * wenn es gerade nicht geht (kein Netz) – dann später noch einmal versuchen.
     */
    @Volatile var onMiss: ((TileKey) -> Unit)? = null

    fun file(key: TileKey) = File(root, key.path)

    fun has(key: TileKey) = file(key).exists()

    fun write(key: TileKey, bytes: ByteArray) {
        val f = file(key)
        f.parentFile?.mkdirs()
        // Eigener Name je Thread: Download und Online-Nachladen können dieselbe Kachel schreiben
        val tmp = File(f.parentFile, f.name + ".part" + Thread.currentThread().id)
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "Can't store ${key.path}" }
        }
    }

    /** Removes a stored tile found unreadable, so the next download fetches it again. */
    fun delete(key: TileKey) { file(key).delete() }

    fun read(key: TileKey): ByteArray? {
        readLocal(key)?.let { return it }
        onMiss?.invoke(key) ?: return null
        return readLocal(key)
    }

    /** Nur was schon auf dem Phone ist, ohne nachzuladen. */
    fun readLocal(key: TileKey): ByteArray? = file(key).takeIf { it.exists() }?.readBytes()

    fun bytes(keys: Collection<TileKey>): Long = keys.sumOf { file(it).length() }

    /** Deletes every stored tile not in [keep]; returns the number of bytes freed. */
    fun retainOnly(keep: Set<TileKey>): Long {
        val keepPaths = keep.mapTo(HashSet()) { it.path }
        var freed = 0L
        root.walkBottomUp().forEach { f ->
            val rel = f.relativeTo(root).invariantSeparatorsPath
            when {
                f == root -> {}
                f.isFile && rel !in keepPaths -> { freed += f.length(); f.delete() }
                f.isDirectory && f.list()?.isEmpty() == true -> f.delete()
            }
        }
        return freed
    }
}
