package com.swamendu.cckhata.data

import java.io.File
import java.security.cert.X509Certificate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-4.3: the certificate the hub serves, checked as far as it can be without a socket. */
class TlsTest {

    private val file: File = File.createTempFile("cckhata", ".p12")

    @AfterTest fun cleanUp() { file.delete() }

    @Test fun theHubMakesItsOwnCertificate() {
        val ks = Tls.selfSigned()
        assertTrue(ks.containsAlias(Tls.ALIAS))
        val cert = ks.getCertificate(Tls.ALIAS) as X509Certificate
        assertTrue(cert.subjectX500Principal.name.contains("CN=cc-khata-hub"))
        assertTrue(cert.notAfter.after(cert.notBefore), "the window is the right way round")
        assertTrue(cert.notAfter.time > System.currentTimeMillis(), "and it has not expired")
    }

    @Test fun theCertificateVerifiesAgainstItsOwnKey() {
        val ks = Tls.selfSigned()
        val cert = ks.getCertificate(Tls.ALIAS) as X509Certificate
        cert.verify(cert.publicKey)
    }

    @Test fun itCarriesTheNamesAPhoneNeeds() {
        val ks = Tls.selfSigned()
        val cert = ks.getCertificate(Tls.ALIAS) as X509Certificate
        val san = cert.subjectAlternativeNames?.toString() ?: ""
        assertTrue(san.contains("127.0.0.1"), "the loopback address must be in the subject alternative names")
        assertTrue(san.contains("localhost"))
    }

    @Test fun itCanBeSavedAndLoadedAgain() {
        val ks = Tls.selfSigned()
        Tls.save(ks, file, "changeit")
        assertTrue(file.length() > 0)
        val back = Tls.load(file, "changeit")
        assertTrue(back.containsAlias(Tls.ALIAS))
        assertEquals(
            (ks.getCertificate(Tls.ALIAS) as X509Certificate).serialNumber,
            (back.getCertificate(Tls.ALIAS) as X509Certificate).serialNumber,
            "the same certificate comes back"
        )
    }
}
