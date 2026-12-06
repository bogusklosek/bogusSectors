package dev.klosek.sectors.paper.application.service

import dev.klosek.sectors.common.types.BinaryData
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PlayerDataStoreTest {
    private val playerId = UUID(0L, 1L)
    private val store = PlayerDataStore()
    private var decodes = 0
    private val decode: (ByteArray) -> String = { bytes ->
        decodes++
        bytes.decodeToString()
    }
    private val encode: (String) -> ByteArray = String::encodeToByteArray

    @Test
    fun captureKeepsTheEntriesNoPluginHereReads() {
        val foreign = BinaryData(byteArrayOf(7))
        store.load(playerId = playerId, stored = mapOf("other:data" to foreign))

        store.set(playerId = playerId, key = "example:rank", value = "vip", encode = encode)

        assertEquals(
            expected = mapOf("other:data" to foreign, "example:rank" to BinaryData("vip".encodeToByteArray())),
            actual = store.capture(playerId),
        )
    }

    @Test
    fun storedValueIsDecodedOnceOnTheFirstRead() {
        store.load(playerId = playerId, stored = mapOf("example:rank" to BinaryData("vip".encodeToByteArray())))

        assertEquals(expected = "vip", actual = store.get(playerId = playerId, key = "example:rank", decode = decode))
        assertEquals(expected = "vip", actual = store.get(playerId = playerId, key = "example:rank", decode = decode))
        assertEquals(expected = 1, actual = decodes)
    }

    @Test
    fun settingNullRemovesTheEntry() {
        store.load(playerId = playerId, stored = mapOf("example:rank" to BinaryData("vip".encodeToByteArray())))

        store.set(playerId = playerId, key = "example:rank", value = null, encode = encode)

        assertNull(store.get(playerId = playerId, key = "example:rank", decode = decode))
        assertEquals(expected = emptyMap(), actual = store.capture(playerId))
    }

    @Test
    fun forgottenPlayerHasNoData() {
        store.load(playerId = playerId, stored = mapOf("example:rank" to BinaryData("vip".encodeToByteArray())))

        store.forget(playerId)

        assertNull(store.get(playerId = playerId, key = "example:rank", decode = decode))
        assertEquals(expected = emptyMap(), actual = store.capture(playerId))
    }

    @Test
    fun setFailsForAPlayerWhoIsNotLoaded() {
        assertFailsWith<IllegalStateException> {
            store.set(playerId = playerId, key = "example:rank", value = "vip", encode = encode)
        }
    }

    @Test
    fun setRejectsAValueOverTheSizeLimit() {
        store.load(playerId = playerId, stored = emptyMap())

        assertFailsWith<IllegalArgumentException> {
            store.set(playerId = playerId, key = "example:rank", value = "x".repeat(64 * 1024 + 1), encode = encode)
        }
    }
}
