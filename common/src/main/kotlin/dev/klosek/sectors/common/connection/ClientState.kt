package dev.klosek.sectors.common.connection

enum class ClientState { IDLE, CONNECTING, REGISTERING, REGISTERED, BACKOFF, CLOSED }
