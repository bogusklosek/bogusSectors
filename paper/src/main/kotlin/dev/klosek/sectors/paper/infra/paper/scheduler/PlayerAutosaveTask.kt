package dev.klosek.sectors.paper.infra.paper.scheduler

import dev.klosek.sectors.paper.infra.paper.listener.PlayerSessionListener

/** Saves one slot of players per run, so every player is saved once per [slots] runs without all of them in one tick. */
class PlayerAutosaveTask(
    private val sessionListener: PlayerSessionListener,
    private val slots: Int,
) : Runnable {
    private var slot = 0

    init {
        require(slots > 0) { "autosave slots must be positive, was $slots" }
    }

    override fun run(): Unit {
        sessionListener.autosave(slot = slot, slots = slots)
        slot = (slot + 1) % slots
    }
}
