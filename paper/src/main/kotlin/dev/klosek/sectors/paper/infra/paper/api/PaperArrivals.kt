package dev.klosek.sectors.paper.infra.paper.api

import dev.klosek.sectors.api.ArrivalAction
import dev.klosek.sectors.api.DataCodec
import dev.klosek.sectors.api.SectorsKey
import dev.klosek.sectors.api.event.PlayerArriveSectorEvent
import dev.klosek.sectors.common.sector.PlayerJoinResponse
import dev.klosek.sectors.common.types.BinaryData
import org.bukkit.entity.Player
import java.util.concurrent.ConcurrentHashMap
import java.util.function.BiConsumer
import java.util.logging.Level
import java.util.logging.Logger
import dev.klosek.sectors.common.transfer.ArrivalAction as NetworkArrivalAction

/** Largest encoded arrival payload or channel message, so one plugin cannot bloat a transfer or flood the backend. */
internal const val MAX_PAYLOAD_BYTES = 64 * 1024

/** The arrival actions plugins registered on this sector, and what runs them on an arriving player. */
class PaperArrivals(
    private val logger: Logger,
) {
    private val actions = ConcurrentHashMap<String, RegisteredArrivalAction<*>>()

    fun <T : Any> register(key: SectorsKey, codec: DataCodec<T>, handler: BiConsumer<Player, T>): ArrivalAction<T> {
        val action = RegisteredArrivalAction(key = key, codec = codec, handler = handler)
        check(actions.putIfAbsent(key.toString(), action) == null) { "arrival action $key is registered already" }
        return action
    }

    fun <T : Any> encode(action: ArrivalAction<T>, payload: T): NetworkArrivalAction {
        require(action is RegisteredArrivalAction<T>) { "arrival action ${action.key()} was not made by Sectors.registerArrivalAction" }
        val bytes = action.codec.encode(payload)
        require(bytes.size <= MAX_PAYLOAD_BYTES) { "payload of ${action.key()} is ${bytes.size} bytes, more than $MAX_PAYLOAD_BYTES" }
        return NetworkArrivalAction(key = action.key().toString(), payload = BinaryData(bytes))
    }

    /** Server thread. Fires [PlayerArriveSectorEvent] for a player a transfer brought here, then runs the action they brought. */
    fun arrive(player: Player, response: PlayerJoinResponse): Unit {
        val cause = response.arrival ?: return
        val fromSector = response.fromSector ?: return
        PlayerArriveSectorEvent(player, cause.toApi(), fromSector).callEvent()
        val action = response.arrivalAction ?: return
        // A listener of the event may have kicked the player.
        if (player.isOnline) run(player = player, action = action)
    }

    /** Server thread. A missing or failing handler is only logged, so it never costs the player their join. */
    fun run(player: Player, action: NetworkArrivalAction): Unit {
        val registered = actions[action.key]
        if (registered == null) {
            logger.warning("No plugin registered the arrival action ${action.key} on this sector, so ${player.name} arrived without it")
            return
        }
        try {
            registered.run(player = player, payload = action.payload.value)
        } catch (exception: RuntimeException) {
            logger.log(Level.WARNING, "Arrival action ${action.key} failed for ${player.name}", exception)
        }
    }
}

private class RegisteredArrivalAction<T : Any>(
    private val key: SectorsKey,
    val codec: DataCodec<T>,
    private val handler: BiConsumer<Player, T>,
) : ArrivalAction<T> {

    override fun key(): SectorsKey = key

    fun run(player: Player, payload: ByteArray): Unit = handler.accept(player, codec.decode(payload))
}
