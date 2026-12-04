package dev.klosek.sectors.common.registration

import dev.klosek.sectors.common.protocol.RegistrationResponse
import dev.klosek.sectors.common.protocol.Request
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("proxy.register.request")
data object ProxyRegisterRequest : Request<ProxyRegisterResponse>

@Serializable
@SerialName("proxy.register.response")
data class ProxyRegisterResponse(
    override val accepted: Boolean,
) : RegistrationResponse
