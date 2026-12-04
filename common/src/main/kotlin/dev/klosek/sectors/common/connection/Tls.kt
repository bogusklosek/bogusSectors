package dev.klosek.sectors.common.connection

import io.netty.handler.ssl.ClientAuth
import io.netty.handler.ssl.SslContext
import io.netty.handler.ssl.SslContextBuilder
import io.netty.handler.ssl.SslProvider

private const val TLS_VERSION = "TLSv1.3"

internal fun TlsSettings.serverContext(provider: SslProvider): SslContext {
    requireTlsProvider(provider)
    return SslContextBuilder
        .forServer(certificateChain.toFile(), privateKey.toFile())
        .trustManager(trustedCertificates.toFile())
        .clientAuth(ClientAuth.REQUIRE)
        .protocols(TLS_VERSION)
        .sslProvider(provider)
        .build()
}

/** The server name is verified only through `newHandler(alloc, host, port)`, which passes the host to the engine. */
internal fun TlsSettings.clientContext(provider: SslProvider): SslContext {
    requireTlsProvider(provider)
    return SslContextBuilder
        .forClient()
        .keyManager(certificateChain.toFile(), privateKey.toFile())
        .trustManager(trustedCertificates.toFile())
        .protocols(TLS_VERSION)
        .sslProvider(provider)
        .endpointIdentificationAlgorithm("HTTPS")
        .build()
}

private fun requireTlsProvider(provider: SslProvider) {
    require(SslProvider.isTlsv13Supported(provider)) {
        "TLSv1.3 is not supported by $provider; OPENSSL needs netty-tcnative on the classpath"
    }
}
