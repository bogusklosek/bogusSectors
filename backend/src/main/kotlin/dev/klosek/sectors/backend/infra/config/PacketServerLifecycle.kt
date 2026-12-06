package dev.klosek.sectors.backend.infra.config

import dev.klosek.sectors.common.connection.PacketServer
import org.slf4j.LoggerFactory
import org.springframework.context.SmartLifecycle

class PacketServerLifecycle(private val server: PacketServer) : SmartLifecycle {
    private val log = LoggerFactory.getLogger(PacketServerLifecycle::class.java)

    @Volatile
    private var running = false

    // Spring calls these on its own thread, never on an event loop, so joining is allowed here.
    override fun start() {
        server.start().join()
        running = true
        log.info("packet server listening on port {}", server.port)
    }

    override fun stop() {
        server.close().join()
        running = false
    }

    override fun isRunning(): Boolean = running
}
