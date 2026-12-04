package dev.klosek.sectors.common.connection

import io.netty.pkitesting.CertificateBuilder
import io.netty.pkitesting.X509Bundle
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

data class TestCertificates(
    val server: TlsSettings,
    val client: TlsSettings,
) {
    companion object {
        /** Creates a new CA on every call, so the results do not trust each other: use a separate directory per call. */
        fun generate(directory: Path): TestCertificates {
            directory.createDirectories()
            val authority = CertificateBuilder()
                .subject("cn=sectors-test-ca")
                .ecp256()
                .setIsCertificateAuthority(true)
                .buildSelfSigned()
            val server = CertificateBuilder()
                .subject("cn=localhost")
                .ecp256()
                .addSanDnsName("localhost")
                .addSanIpAddress("127.0.0.1")
                .addExtendedKeyUsageServerAuth()
                .buildIssuedBy(authority)
            val client = CertificateBuilder()
                .subject("cn=sectors-client")
                .ecp256()
                .addExtendedKeyUsageClientAuth()
                .buildIssuedBy(authority)
            val trustedCertificates = directory.resolve("ca.pem").apply { writeText(authority.rootCertificatePEM) }
            return TestCertificates(
                server = server.toTlsSettings(directory = directory, name = "server", trustedCertificates = trustedCertificates),
                client = client.toTlsSettings(directory = directory, name = "client", trustedCertificates = trustedCertificates),
            )
        }
    }
}

private fun X509Bundle.toTlsSettings(
    directory: Path,
    name: String,
    trustedCertificates: Path,
): TlsSettings {
    val chain = directory.resolve("$name-chain.pem").apply { writeText(certificatePathPEM) }
    val key = directory.resolve("$name-key.pem").apply { writeText(privateKeyPEM) }
    return TlsSettings(
        certificateChain = chain,
        privateKey = key,
        trustedCertificates = trustedCertificates,
    )
}
