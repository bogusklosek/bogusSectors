package dev.klosek.sectors.common.connection

import dev.klosek.sectors.common.protocol.FrameDecoder
import dev.klosek.sectors.common.protocol.PacketTypes
import io.netty.channel.Channel
import io.netty.handler.ssl.SslHandler
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

private const val CLOSE_NOTIFY_FLUSH_MILLIS = 100L

internal fun Channel.installConnection(
    sslHandler: SslHandler,
    settings: ConnectionSettings,
    packets: PacketTypes,
    handlers: PacketHandlers,
    handlerExecutor: Executor,
    listener: ConnectionListener,
): ConnectionHandler {
    val handler = ConnectionHandler(
        settings = settings,
        packets = packets,
        handlers = handlers,
        handlerExecutor = handlerExecutor,
        listener = listener,
    )
    // A peer that stopped reading never flushes close_notify; without this, a forced close waits Netty's 3 s default.
    sslHandler.setCloseNotifyFlushTimeout(CLOSE_NOTIFY_FLUSH_MILLIS, TimeUnit.MILLISECONDS)
    pipeline().addLast(sslHandler, FrameDecoder(settings.maxFrameBytes, handler), handler)
    return handler
}
