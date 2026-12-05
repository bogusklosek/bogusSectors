package dev.klosek.sectors.common.types

import dev.klosek.sectors.common.serialization.UUIDSerializer
import kotlinx.serialization.Serializable
import java.util.UUID

typealias BinaryUUID =
        @Serializable(with = UUIDSerializer::class) UUID