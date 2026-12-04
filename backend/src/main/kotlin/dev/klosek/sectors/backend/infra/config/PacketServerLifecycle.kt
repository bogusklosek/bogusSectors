package dev.klosek.sectors.backend.infra.config

import dev.klosek.sectors.common.connection.PacketServer
import org.springframework.context.SmartLifecycle

class PacketServerLifecycle(private val server: PacketServer) : SmartLifecycle {
    @Volatile
    private var running = false

    // Spring calls these on its own thread, never on an event loop, so joining is allowed here.
    override fun start() {
        server.start().join()
        running = true
    }

    override fun stop() {
        server.close().join()
        running = false
    }

    override fun isRunning(): Boolean = running
}
