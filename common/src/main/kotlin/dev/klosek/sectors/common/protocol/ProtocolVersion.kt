package dev.klosek.sectors.common.protocol

// Bump on any incompatible change of the wire format or the packet catalog.
const val PROTOCOL_VERSION: Int = 8

// Both peers must agree on this limit, and a whole player state travels in one frame.
const val MAX_FRAME_BYTES: Int = 8 * 1024 * 1024
