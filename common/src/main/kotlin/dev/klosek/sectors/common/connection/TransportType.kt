package dev.klosek.sectors.common.connection

enum class TransportType {
    /** epoll when available, otherwise NIO. */
    AUTO,
    IO_URING,
    EPOLL,
    NIO,
}
