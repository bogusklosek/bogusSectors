package dev.klosek.sectors.common.connection

import java.nio.file.Path

/** PEM files: [privateKey] is an unencrypted PKCS#8 key, [trustedCertificates] is the CA bundle that verifies the peer. */
data class TlsSettings(
    val certificateChain: Path,
    val privateKey: Path,
    val trustedCertificates: Path,
)
