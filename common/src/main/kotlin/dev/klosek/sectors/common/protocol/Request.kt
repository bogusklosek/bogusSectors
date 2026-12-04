package dev.klosek.sectors.common.protocol

/** Implementations are @Serializable with an explicit @SerialName: the serial name becomes the wire type id. */
interface Request<R : Any>
