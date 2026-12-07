<div align="center">

<img src=".github/assets/banner.png" alt="bogusSectors" width="100%">

<br>

![Java 25](https://img.shields.io/badge/Java-25-E76F00?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Paper 26.3](https://img.shields.io/badge/Paper-26.3-F7CF0D?style=flat-square)
![Velocity 4.3](https://img.shields.io/badge/Velocity-4.3-1BBAE0?style=flat-square)
![MongoDB](https://img.shields.io/badge/MongoDB-47A248?style=flat-square&logo=mongodb&logoColor=white)

**One Minecraft map spread over many Paper servers, behind one Velocity proxy.**

[How it works](#how-it-works) · [Installation](#installation) · [Building](#building-from-source) · [Releases](../../releases)

</div>

---

## How it works

Every Paper server runs one **sector**: a rectangle of one world. Players cross between sectors by walking over the border, and their inventory, health, effects, advancements and statistics go with them. Chat reaches every sector.

```mermaid

flowchart TB
   mongo[(MongoDB)]:::box
   backend[Backend]:::hub
   players([Players]):::muted
   velocity[Velocity]:::box

   mongo <--> backend
   players --> velocity

   backend <-.->|mTLS| velocity
   backend <-.->|mTLS| sectors
   velocity -->|Players| sectors

   subgraph sectors [Paper Sectors]
      direction TB

      spawn[spawn-1]:::box ~~~ s1[world-1]:::box ~~~s2[world-2]:::box
      s3[world-3]:::box ~~~ s4[world-4]:::box ~~~ nether[Nether]:::box

      s2 ~~~ the_end[The End]:::box
      s3 ~~~ the_end
   end

classDef hub fill:#9FCBB9,stroke:#9FCBB9,color:#141917,font-weight:bold
classDef box fill:#1E2522,stroke:#56665F,color:#E6E5E0
classDef muted fill:none,stroke:#8A9590,color:#8A9590,stroke-dasharray:3 3

style sectors fill:none,stroke:#8A9590,stroke-dasharray:4 4,color:#8A9590


```

The backend is the single source of truth. It knows which sectors are up and how loaded they are, holds every player's saved state and runs every transfer. The plugins keep nothing of their own, they report to the backend and act on its answers:

- **Paper** registers its sector on startup, sends a heartbeat (players, MSPT) every second and saves player state.
- **Velocity** asks the backend where a joining player should go: back to their last sector, or to the least loaded spawn.

Each plugin holds one connection to the backend, secured with mutual TLS 1.3. Only certificates signed by your CA get in. When the backend restarts, the plugins reconnect by themselves.

## Installation

Grab `backend.jar`, `paper.jar` and `velocity.jar` from [Releases](../../releases). You'll need Java 25, MongoDB and OpenSSL.

### 1. Certificates

The backend and every plugin need a certificate from the same CA. The plugins check the backend's hostname, so its certificate has to list the address they connect to in `subjectAltName`.

<details>
<summary><b>OpenSSL commands</b></summary>

```sh
# CA
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -days 3650 \
  -subj "/CN=sectors-ca" -keyout ca-key.pem -out ca.pem

# Backend: put the address the plugins use in subjectAltName (DNS:... or IP:...)
openssl req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes \
  -subj "/CN=sectors-backend" -keyout backend-key.pem -out backend.csr
openssl x509 -req -in backend.csr -CA ca.pem -CAkey ca-key.pem -CAcreateserial -days 825 \
  -extfile <(printf "subjectAltName=IP:127.0.0.1,DNS:localhost") -out backend.pem

# Client: repeat for every Paper server and for the proxy
openssl req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes \
  -subj "/CN=sectors-client" -keyout client-key.pem -out client.csr
openssl x509 -req -in client.csr -CA ca.pem -CAkey ca-key.pem -CAcreateserial -days 825 -out client.pem
```

Don't copy `ca-key.pem` to any server.

</details>

### 2. Backend

Start MongoDB first, then:

```sh
export SECTORS_MONGODB_URI=mongodb://localhost:27017/sectors
export SECTORS_TLS_CERTIFICATE_CHAIN=/path/to/backend.pem
export SECTORS_TLS_PRIVATE_KEY=/path/to/backend-key.pem
export SECTORS_TLS_TRUSTED_CERTIFICATES=/path/to/ca.pem
export SECTORS_BIND_ADDRESS=0.0.0.0
export SECTORS_SERVER_PORT=25600

java -jar backend.jar
```

> [!NOTE]
> The backend ships OpenSSL (BoringSSL) only for Linux x86_64 and aarch64. Anywhere else, add `SECTORS_SERVER_SSLPROVIDER=JDK`.

Optional settings under `sectors.server`. Each can also be set as an env var: capitals, no dashes, like `SECTORS_SERVER_SSLPROVIDER` above (`handler-threads` is `SECTORS_SERVER_HANDLERTHREADS`).

| Setting | Default | What it does |
| --- | --- | --- |
| `transport` | `AUTO` | `AUTO` uses epoll when available, otherwise NIO. `IO_URING`, `EPOLL` and `NIO` force one. |
| `handshake-timeout` | `5s` | Longest TLS handshake allowed before the connection is dropped. |
| `registration-timeout` | `5s` | Time a new connection has to send its REGISTER. |
| `read-idle-timeout` | `5s` | Closes a connection after this long without any inbound bytes. |
| `request-timeout` | `5s` | How long a request the backend sends waits for its answer. |
| `io-threads` | `4` | Netty event loop threads that handle the sockets. |
| `handler-threads` | `4` | Threads that run packet handlers. |
| `handler-queue-capacity` | `65536` | Handler tasks that may wait. When the queue is full, requests get OVERLOADED and messages are dropped. |
| `inactive-timeout` | `5s` | A sector whose last heartbeat is older than this is marked inactive. |
| `eviction-interval` | `1s` | How often the backend sweeps for inactive sectors and expired transfers. |
| `transfer-timeout` | `10s` | A transfer still pending after this long is dropped. |
| `transfer-cooldown` | `15s` | After a completed transfer, a player waits this long before the next one. Respawns skip it. |

### 3. Paper sectors

On each server:

1. Drop `paper.jar` into `plugins/`, start the server once, stop it.
2. Copy `client.pem`, `client-key.pem` and `ca.pem` into `plugins/Sectors/tls/`.
3. Edit `plugins/Sectors/config.yml`:

```yaml
server:
  host: 127.0.0.1      # backend address, as in its certificate
  port: 25600
sector:
  id: spawn-1          # same name as this server in velocity.toml
  type: SPAWN          # SPAWN takes new players, WORLD doesn't
  world: world
  minX: -75            # sector area; neighbours share edges.
  maxX: 75             # The world border is a square centred on the sector,
  minZ: -75            # sized to its longer side: on a non-square sector
  maxZ: 75             # it reaches into the neighbour.
```

Set up Velocity modern forwarding like on any server behind Velocity.

### 4. Velocity proxy

1. List every sector under `[servers]` in `velocity.toml`, named by its `sector.id`. Leave `try` empty (`try = []`). The backend picks each player's server, but if the plugin fails to start (a wrong certificate path, say), Velocity falls back to `try` and sends players to a sector without asking the backend. An empty list makes a broken plugin refuse players instead.
2. Drop `velocity.jar` into `plugins/`, start the proxy once, stop it.
3. Copy the client certificate files into `plugins/sectors/tls/` and set `server.host` and `server.port` in `plugins/sectors/config.yml`.

Start order doesn't really matter: whatever comes up before the backend connects once it's there.

### Permissions

| Permission | What it gives |
| --- | --- |
| `sectors.stats` | `/sectors`, a GUI with players and MSPT of every sector |
| `sectors.alerts` | chat alerts when a sector lags, fills up or goes offline |

### PlaceholderAPI

With [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi) installed, `%sectors_sector%` shows the name of the sector the player is on.

## Building from source

You need JDK 25. Docker only if you want to run the backend tests.

```sh
git clone <repository-url>
cd bogusSectors
./gradlew assemble        # ./gradlew build also runs the tests
```

| Jar | Path |
| --- | --- |
| Backend | `backend/build/libs/backend-1.0.jar` |
| Paper plugin | `paper/build/libs/paper-1.0.jar` |
| Velocity plugin | `velocity/build/libs/velocity-1.0.jar` |

Skip the `*-plain.jar` files, they're missing the bundled libraries.

### Modules

- `common`: packet protocol and the mTLS client/server, shared by everything
- `api`: the Java API other Paper plugins compile against (bundled in the Paper plugin)
- `backend`: the backend service
- `paper`: the Paper plugin
- `velocity`: the Velocity plugin

## Plugin API

Other Paper plugins can use the sectors through the `api` module. How to add it to your build and use it is described in the [wiki](https://github.com/bogusklosek/bogusSectors/wiki).

## Contributing

Feel free to contribute. Issues and pull requests are welcome.
