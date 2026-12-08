package com.swamendu.cckhata.data

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Date

/**
 * A certificate for the hub, made on the machine that uses it.
 *
 * The shop has no domain name and will not buy a certificate, so the hub signs its own and the
 * phone pins the fingerprint it was shown when it paired. That is weaker than a public CA and
 * stronger than plain HTTP on a shared Wi-Fi.
 */
object Tls {

    const val ALIAS = "cc-khata-hub"

    fun selfSigned(cn: String = "cc-khata-hub", days: Long = 825, password: String = "changeit"): KeyStore {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val pair = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val from = Date(now - 86_400_000L)
        val to = Date(now + days * 86_400_000L)
        val subject = X500Name("CN=" + cn)

        val builder = JcaX509v3CertificateBuilder(
            subject, BigInteger(64, SecureRandom()), from, to, subject, pair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        builder.addExtension(
            Extension.subjectAlternativeName, false,
            GeneralNames(arrayOf(
                GeneralName(GeneralName.dNSName, "localhost"),
                GeneralName(GeneralName.iPAddress, "127.0.0.1")
            ))
        )

        val signer = JcaContentSignerBuilder("SHA256withRSA").build(pair.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))

        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry(ALIAS, pair.private, password.toCharArray(), arrayOf(cert))
        return ks
    }

    fun save(ks: KeyStore, file: java.io.File, password: String) {
        file.outputStream().use { ks.store(it, password.toCharArray()) }
    }

    fun load(file: java.io.File, password: String): KeyStore {
        val ks = KeyStore.getInstance("PKCS12")
        file.inputStream().use { ks.load(it, password.toCharArray()) }
        return ks
    }
}
