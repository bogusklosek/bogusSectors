package dev.klosek.sectors.paper.domain.repository

interface ChatGateway {

    /** Shows [componentJson], an Adventure component as JSON, on every other sector. Best effort: dropped while the backend cannot be reached. */
    fun broadcast(componentJson: String): Unit
}
