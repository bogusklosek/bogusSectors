package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.types.BinaryData
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val MAX_ENTRY_BYTES = 64 * 1024

/**
 * The data other plugins attach to the players of this sector, kept as the bytes the network carries and decoded on the
 * first read. Safe from any thread.
 */
class PlayerDataStore {
    private val players = ConcurrentHashMap<UUID, ConcurrentHashMap<String, Entry>>()

    /** Replaces the data of [playerId] with [stored], the data that arrived with their state. */
    fun load(playerId: UUID, stored: Map<String, BinaryData>): Unit {
        players[playerId] = stored.mapValuesTo(ConcurrentHashMap()) { (_, bytes) -> Entry(bytes = bytes, value = null) }
    }

    /** Every entry of [playerId], also those no plugin on this sector reads, so they reach the next sector unchanged. */
    fun capture(playerId: UUID): Map<String, BinaryData> =
        players[playerId]?.mapValues { (_, entry) -> entry.bytes }.orEmpty()

    fun forget(playerId: UUID): Unit {
        players.remove(playerId)
    }

    /** Null when [playerId] is not loaded here or has no value under [key]. */
    fun <T : Any> get(playerId: UUID, key: String, decode: (ByteArray) -> T): T? {
        val entry = players[playerId]?.get(key) ?: return null
        // One codec per key, so the cached value has the type that codec decodes.
        @Suppress("UNCHECKED_CAST")
        val cached = entry.value as T?
        return cached ?: decode(entry.bytes.value).also { entry.value = it }
    }

    /** A null [value] removes the entry. */
    fun <T : Any> set(playerId: UUID, key: String, value: T?, encode: (T) -> ByteArray): Unit {
        val entries = checkNotNull(players[playerId]) { "player $playerId is not loaded on this sector" }
        if (value == null) {
            entries.remove(key)
            return
        }
        val bytes = encode(value)
        // shortcut: a cap per entry, not per player, keeps one plugin from pushing the state past the 8 MiB frame on its own;
        // upgrade to a budget per player when many plugins attach data.
        require(bytes.size <= MAX_ENTRY_BYTES) { "$key of $playerId takes ${bytes.size} bytes, more than $MAX_ENTRY_BYTES" }
        entries[key] = Entry(bytes = BinaryData(bytes), value = value)
    }

    // Two threads may decode the same bytes at once; both get equal values, and either one stays cached.
    private class Entry(val bytes: BinaryData, @Volatile var value: Any?)
}
