package dev.klosek.sectors.common.connection

/** Runs once per connection on the handler executor, after the connection has closed. */
fun interface ConnectionListener {
    fun onClosed(connection: Connection)
}
