package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.Message
import dev.klosek.sectors.common.protocol.Request
import dev.klosek.sectors.common.sector.SectorListRequest
import dev.klosek.sectors.common.sector.SectorListResponse
import java.util.concurrent.CompletableFuture
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class PacketHandlersTest {
    @Test
    fun requestMissingFromTheCatalogIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> {
            PacketHandlers.Builder(testCatalog()).onRequest(SectorListRequest::class) { _, _ ->
                CompletableFuture.completedFuture(SectorListResponse(sectors = emptyList()))
            }
        }

        assertContains(charSequence = error.message.orEmpty(), other = "is not in the packet catalog")
    }

    @Test
    fun messageClassGivenToOnRequestIsRejected() {
        @Suppress("UNCHECKED_CAST")
        val asRequest = Notice::class as KClass<Request<EchoResponse>>

        val error = assertFailsWith<IllegalArgumentException> {
            PacketHandlers.Builder(testCatalog()).onRequest(asRequest) { _, _ -> CompletableFuture.completedFuture(EchoResponse(text = "")) }
        }

        assertContains(charSequence = error.message.orEmpty(), other = "is a message, not a request")
    }

    @Test
    fun requestClassGivenToOnMessageIsRejected() {
        @Suppress("UNCHECKED_CAST")
        val asMessage = EchoRequest::class as KClass<Message>

        val error = assertFailsWith<IllegalArgumentException> {
            PacketHandlers.Builder(testCatalog()).onMessage(asMessage) { _, _ -> }
        }

        assertContains(charSequence = error.message.orEmpty(), other = "is a request, not a message")
    }

    @Test
    fun duplicateHandlerIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> {
            PacketHandlers.Builder(testCatalog())
                .onMessage(Notice::class) { _, _ -> }
                .onMessage(Notice::class) { _, _ -> }
        }

        assertContains(charSequence = error.message.orEmpty(), other = "already has a handler")
    }

    @Test
    fun duplicateRequestHandlerIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> {
            PacketHandlers.Builder(testCatalog())
                .onRequest(EchoRequest::class, echoHandler())
                .onRequest(EchoRequest::class, echoHandler())
        }

        assertContains(charSequence = error.message.orEmpty(), other = "already has a handler")
    }

    @Test
    fun validHandlersBuild() {
        PacketHandlers.Builder(testCatalog())
            .onRequest(EchoRequest::class, echoHandler())
            .onMessage(Notice::class) { _, _ -> }
            .build()
    }
}
