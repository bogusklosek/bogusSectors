package dev.klosek.sectors.common.protocol

import dev.klosek.sectors.common.registration.ProxyRegisterRequest
import dev.klosek.sectors.common.registration.ProxyRegisterResponse
import dev.klosek.sectors.common.registration.SectorRegisterRequest
import dev.klosek.sectors.common.registration.SectorRegisterResponse
import dev.klosek.sectors.common.sector.SectorHeartbeat
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Serializable
private data class UnnamedRequest(
    val value: Int,
) : Request<ProxyRegisterResponse>

@Serializable
@SerialName("test.clash")
private data class ClashingRequest(
    val value: Int,
) : Request<ProxyRegisterResponse>

@Serializable
@SerialName("test.clash")
private data class ClashingMessage(
    val value: Int,
) : Message

class PacketTypesTest {
    @Test
    fun fnv1aMatchesReferenceVectors() {
        assertEquals(0x811c9dc5.toInt(), fnv1a32(""))
        assertEquals(0xe40c292c.toInt(), fnv1a32("a"))
        assertEquals(0xbf9cf968.toInt(), fnv1a32("foobar"))
    }

    @Test
    fun requestTypeIdIsHashOfSerialName() {
        val type = RequestType.of<SectorRegisterRequest, SectorRegisterResponse>()

        assertEquals(fnv1a32("sectors.register.request"), type.typeId)
    }

    @Test
    fun lookupsReturnRegisteredTypes() {
        val register = RequestType.of<SectorRegisterRequest, SectorRegisterResponse>()
        val heartbeat = MessageType.of<SectorHeartbeat>()
        val types = PacketTypes(listOf(register, heartbeat))

        assertSame(register, types.byId(register.typeId))
        assertSame(heartbeat, types.byId(heartbeat.typeId))
        assertSame(register, types.byClass(SectorRegisterRequest::class.java))
        assertSame(heartbeat, types.byClass(SectorHeartbeat::class.java))
        assertNull(types.byId(fnv1a32("no.such.packet")))
        assertNull(types.byClass(String::class.java))
    }

    @Test
    fun registrationFlagFollowsResponseType() {
        assertTrue(RequestType.of<SectorRegisterRequest, SectorRegisterResponse>().isRegistration)
        assertTrue(RequestType.of<ProxyRegisterRequest, ProxyRegisterResponse>().isRegistration)
        assertFalse(RequestType.of<SectorListRequest, SectorListResponse>().isRegistration)
    }

    @Test
    fun requestWithoutSerialNameIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> {
            PacketTypes(listOf(RequestType.of<UnnamedRequest, ProxyRegisterResponse>()))
        }

        assertContains(error.message.orEmpty(), "UnnamedRequest")
    }

    @Test
    fun sameTypeListedTwiceIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> {
            PacketTypes(
                listOf(
                    RequestType.of<SectorRegisterRequest, SectorRegisterResponse>(),
                    RequestType.of<SectorRegisterRequest, SectorRegisterResponse>(),
                ),
            )
        }

        assertContains(error.message.orEmpty(), "SectorRegisterRequest")
    }

    @Test
    fun requestAndMessageWithSameSerialNameCollide() {
        val error = assertFailsWith<IllegalArgumentException> {
            PacketTypes(
                listOf(
                    RequestType.of<ClashingRequest, ProxyRegisterResponse>(),
                    MessageType.of<ClashingMessage>(),
                ),
            )
        }

        assertContains(error.message.orEmpty(), "test.clash")
    }
}
