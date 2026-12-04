package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.Request
import java.util.concurrent.CompletableFuture

/** Runs on the handler executor. A failed future reaches the peer as HANDLER_FAILED. */
fun interface RequestHandler<Req : Request<Res>, Res : Any> {
    fun handle(request: Req, connection: Connection): CompletableFuture<Res>
}
