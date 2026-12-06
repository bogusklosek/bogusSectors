---
name: sectors-communication-api
description: "How to use this repo's mTLS packet API between the backend, Paper sectors and the Velocity proxy: define Request/Message packets, add them to SectorsProtocol, handle them with @PacketController/@PacketHandler or PacketHandlers, and call request/send through BackendClient or ClientGateway without blocking. Use when adding or changing a packet, sending data between backend and plugins, or touching BackendClient, Connection, PacketTypes, RegistrationResponse or TlsSettings."
---

# Sectors communication API

The backend runs a `PacketServer` (Spring bean). Each Paper sector and the single Velocity proxy connect with a `BackendClient`, which registers itself and then exchanges packets over TLS 1.3 with mutual auth. The shared code is in `common/.../connection` and `common/.../protocol`; the packet catalog is `SectorsProtocol.packetTypes`.

## Add a packet
1. Declare it in `common/src/main/kotlin/dev/klosek/sectors/common/<feature>/`:
   ```kotlin
   @Serializable
   @SerialName("sectors.sector.kick")
   data class KickPlayerRequest(val playerId: String, val reason: String) : Request<KickPlayerResponse>

   @Serializable
   @SerialName("sectors.sector.kick.response")
   data class KickPlayerResponse(val kicked: Boolean)
   ```
   A fire-and-forget packet implements `Message` instead. A packet without fields is a `data object` (see `ProxyRegisterRequest`).
2. Add `RequestType.of<KickPlayerRequest, KickPlayerResponse>()` or `MessageType.of<MyMessage>()` to `SectorsProtocol.packetTypes`. Both sides build `PacketTypes(SectorsProtocol.packetTypes)`, and a type missing from it fails `request`/`send` and the handler setup.
3. Register a handler on the receiving side (sections below).
4. Bump `PROTOCOL_VERSION` (`common/.../protocol/ProtocolVersion.kt`) for every incompatible change, and deploy the backend and both plugins together. A client with another version gets VERSION_MISMATCH and stops for good.

Rules:
- Use only `kotlinx.serialization.protobuf`. Never use `@ProtoNumber`, `@ProtoOneOf`, Google protobuf or Netty's protobuf codecs: `verifyProtocolRules` (part of `check`) fails the build.
- Field numbers follow declaration order. Add new properties at the end, with a default. Reordering, removing or retyping a property breaks old peers, so it needs a version bump.
- Every packet needs its own unique `@SerialName`, because the wire type id is the FNV-1a hash of it. Renaming it is a protocol change. `PacketTypes` rejects a missing name, a duplicate or a hash collision at startup.
- A request whose response implements `RegistrationResponse` (`accepted: Boolean`) is a registration. Pass it only as `BackendClient(registration = ...)`: the client sends it on every connect, and `accepted = false` closes the client for good.

## Backend: receive packets
Put controllers in `backend/.../infra/api/controller` and copy the style of `SectorController`:
```kotlin
@PacketController
class SectorController(private val recordSectorHeartbeat: RecordSectorHeartbeatUseCase /* , ... */) {
    @PacketHandler
    fun list(request: SectorListRequest): SectorListResponse = ...

    @PacketHandler
    fun heartbeat(message: SectorHeartbeat, connection: Connection) {
        recordSectorHeartbeat(gateway = ConnectionGateway(connection), stats = ...)
    }
}
```
- `PacketHandlerScanner` fails startup unless the handler is public and not `suspend`, takes `(packet)` or `(packet, Connection)`, and there is one handler per packet type. A request handler returns the response or a `CompletableFuture` of it; a message handler returns `Unit`.
- Handlers run on the handler executor (`sectors.server.handler-threads`, 4 threads), not on the event loop. For slow I/O, return a `CompletableFuture` instead of blocking. When the queue (`handler-queue-capacity`) is full, requests get OVERLOADED and messages are dropped.
- A thrown exception or a failed future reaches the peer as `RemoteException(HANDLER_FAILED)`. A message handler's exception is only logged, and the connection stays open.
- Keep it clean architecture: the controller maps packets to domain models and calls a use case. The connection goes in as `ConnectionGateway(connection)`; the domain and application layers never see `Connection`.

## Backend: send to a client
Use cases talk to clients through `ClientGateway` (`domain/repository`). Get it with `SectorRepository.findById(id)?.gateway` or `ProxyRepository.find()`, then call `gateway.request(...)` or `gateway.send(...)`. The client must have a handler for the packet, or a request gets UNKNOWN_TYPE and a message is dropped.

## Client (Paper / Velocity)
Wire it the way `PaperSectorsPlugin` and `VelocitySectorsPlugin` do:
```kotlin
val packets = PacketTypes(SectorsProtocol.packetTypes)
val handlers = PacketHandlers.Builder(packets)
    .onRequest(KickPlayerRequest::class) { request, _ ->
        CompletableFuture.supplyAsync({ KickPlayerResponse(kicked = kick(request)) }, server.scheduler.getMainThreadExecutor(this))
    }
    .build()
val client = BackendClient(settings = ..., packets = packets, handlers = handlers, registration = ...)
client.start()
```
- `client.request(packet)` returns a `CompletableFuture`. It fails at once with `RequestNotSentException` while the client is not REGISTERED; nothing is queued during a reconnect.
- `client.send(message)` returns false when the message was dropped (not registered, or over the 256 KiB watermark). True means queued, not delivered. Use it for periodic state such as `SectorHeartbeat`, and use `request` when you need a confirmation.
- Close the client on shutdown with `client.close()`: in `onDisable` on Paper, and through `EventTask.resumeWhenComplete(client.close())` on Velocity.
- Reconnects are automatic, with backoff. The client stops for good (`ClientState.CLOSED`) after VERSION_MISMATCH, a refused registration, or GOAWAY(REPLACED), which means another client registered the same sector id or proxy slot.

## Threading (never break)
- Response futures complete on the Netty I/O thread. Never call `join()` or `get()` on that thread or on Paper's main thread, because that stalls every connection or the server tick.
- Do anything heavier than a cheap mapping with `thenApplyAsync`/`thenAcceptAsync(..., executor)`. On Paper, use `server.scheduler.getMainThreadExecutor(plugin)` to touch the Bukkit API.
- Client handlers run on the client's handler executor, not on the main thread. Switch to the main thread for the Bukkit API, as in the example above.

## Errors
| Failure | Meaning |
| --- | --- |
| `RequestNotSentException` | The request never left this side, so the peer never saw it: the client was not registered, the connection was not open, or the request was queued and the connection closed before it was written. |
| `ConnectionClosedException` | The connection closed after the request was written, so the peer may have run it: the outcome is unknown. |
| `RequestTimeoutException` | No response within `requestTimeout` (checked in 100 ms steps). |
| `OverloadedException` | The connection's write buffer or outbound queue is over 256 KiB; back off. |
| `RemoteException(code)` | The peer answered with an error: `HANDLER_FAILED` (the handler failed, or its response is over the frame limit), `UNKNOWN_TYPE` (no handler for the type, or version skew), `MALFORMED_PAYLOAD` (the payload did not decode), `VERSION_MISMATCH` (registration with another protocol version) or `OVERLOADED` (the peer's handler queue is full). |
| `IllegalArgumentException` | The type is not in the catalog, or the payload does not fit the frame limit `MAX_FRAME_BYTES` (8 MiB, in `common/.../protocol/ProtocolVersion.kt` next to `PROTOCOL_VERSION`). `request` returns it as a failed future, `send` throws it. This is a bug. |

`PacketException`s are stackless, so log the message and the code. After another stage, the failure arrives wrapped in `CompletionException`; unwrap `.cause`.

## TLS and config
- Backend: `sectors.server.*` (`PacketServerProperties`). The TLS paths come from the `SECTORS_TLS_*` env vars in `application.yml`.
- Plugins: `server.tls` in `config.yml` (Paper and Velocity). Paths are relative to the plugin folder.
- Files are PEM: the key is unencrypted PKCS#8, and the trusted certificates are the CA bundle. Never commit or log key material.
- Tests: `TestCertificates.generate(tempDir)` (common testFixtures) gives `server` and `client` TlsSettings signed by a CA generated at runtime.

## Verify
- `./gradlew build "-Dorg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g"` runs all tests and `verifyProtocolRules`.
- For an end-to-end test with real clients against the Spring server, copy `backend/src/test/kotlin/dev/klosek/sectors/backend/infra/api/PacketApiIntegrationTest.kt`.
