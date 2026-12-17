package com.swamendu.cckhata.data

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The hub's own identity, kept across restarts.
 *
 * The hub used to make a brand new certificate every time it started. A phone that had pinned
 * yesterday's fingerprint refused to connect this morning, and the shopkeeper saw only "cannot
 * connect". The key now lives in a PKCS#12 file beside nothing else, and the certificate on top of
 * it is disposable: when it nears expiry the same key signs a fresh one, so the pin the phone
 * remembers never changes.
 */
object HubIdentity {

    const val ALIAS = "cc-khata-hub"
    const val DAYS = 3650L          // ten years, as KDE Connect uses for a device certificate
    const val RENEW_BEFORE_DAYS = 90L

    data class Identity(
        val keystore: KeyStore,
        val password: String,
        /** SHA-256 of the public key, Base64URL - the 43 characters a phone pins. */
        val pin: String,
        val notAfterMs: Long,
        val created: Boolean,
        val reSigned: Boolean
    )

    /** Where the keystore lives. Outside the database, so no shop backup can carry the key. */
    fun dir(): File {
        val local = System.getenv("LOCALAPPDATA")
        val base = if (!local.isNullOrBlank()) File(local) else File(System.getProperty("user.home"), ".local/share")
        return File(File(base, "cc-khata"), "tls")
    }

    /**
     * Loads the hub's identity, making one the first time.
     *
     * The keystore password is sealed on disk rather than written in clear. This is not Windows
     * DPAPI - that needs a native call this build does not carry - so the seal is a PBKDF2 key over
     * the machine and user the shop runs as, with AES-GCM. It stops a copied file from being opened
     * on another machine; it does not stop someone who already has that machine.
     */
    fun ensure(dir: File = dir(), cn: String = "cc-khata-hub", now: Long = System.currentTimeMillis()): Identity {
        dir.mkdirs()
        val p12 = File(dir, "hub.p12")
        val sealed = File(dir, "hub.p12.seal")

        if (p12.exists() && sealed.exists()) {
            val pw = try { unseal(sealed.readBytes()) } catch (e: Exception) { null }
            if (pw != null) {
                val ks = try { Tls.load(p12, pw) } catch (e: Exception) { null }
                if (ks != null) {
                    val left = daysLeft(ks, now)
                    if (left > RENEW_BEFORE_DAYS) {
                        return Identity(ks, pw, pinOf(ks), notAfter(ks), created = false, reSigned = false)
                    }
                    // same key, fresh certificate: the pin the phone pinned does not change
                    val fresh = reSign(ks, pw, cn, now)
                    write(p12, sealed, fresh, pw)
                    return Identity(fresh, pw, pinOf(fresh), notAfter(fresh), created = false, reSigned = true)
                }
            }
            // a file we cannot open is not a key we can use; it is moved aside, never deleted
            p12.renameTo(File(dir, "hub.p12.unreadable." + now))
            sealed.renameTo(File(dir, "hub.p12.seal.unreadable." + now))
        }

        val pw = newPassword()
        val ks = make(pw, cn, now)
        write(p12, sealed, ks, pw)
        return Identity(ks, pw, pinOf(ks), notAfter(ks), created = true, reSigned = false)
    }

    /** Writes both files through temporary names, so a power cut cannot leave half a keystore. */
    private fun write(p12: File, sealed: File, ks: KeyStore, pw: String) {
        val tmpP12 = File(p12.parentFile, p12.name + ".tmp")
        val tmpSeal = File(sealed.parentFile, sealed.name + ".tmp")
        tmpP12.outputStream().use { ks.store(it, pw.toCharArray()) }
        tmpSeal.writeBytes(seal(pw))
        // read back before replacing: a keystore that cannot be reloaded is worse than none
        Tls.load(tmpP12, pw)
        // File.renameTo does not replace an existing file on Windows, so a re-sign over a keystore
        // that was already there silently failed. Files.move with REPLACE_EXISTING is the only
        // portable way to put one file in another's place.
        move(tmpP12, p12)
        move(tmpSeal, sealed)
    }

    private fun move(from: File, to: File) {
        try {
            java.nio.file.Files.move(from.toPath(), to.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            // some filesystems refuse an atomic move; a plain replace is still whole-file
            java.nio.file.Files.move(from.toPath(), to.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun make(pw: String, cn: String, now: Long): KeyStore {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        return build(kpg.generateKeyPair(), pw, cn, now)
    }

    /** A fresh certificate over the key that is already there. */
    private fun reSign(ks: KeyStore, pw: String, cn: String, now: Long): KeyStore {
        val key = ks.getKey(ALIAS, pw.toCharArray()) as java.security.PrivateKey
        val pub = ks.getCertificate(ALIAS).publicKey
        return build(java.security.KeyPair(pub, key), pw, cn, now)
    }

    private fun build(pair: KeyPair, pw: String, cn: String, now: Long): KeyStore {
        val from = Date(now - 86_400_000L)
        val to = Date(now + DAYS * 86_400_000L)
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
        val signer = JcaContentSignerBuilder("SHA256withECDSA").build(pair.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry(ALIAS, pair.private, pw.toCharArray(), arrayOf(cert))
        return ks
    }

    /** The 43 characters a phone remembers: SHA-256 of the public key, Base64URL, no padding. */
    fun pinOf(ks: KeyStore): String {
        val spki = ks.getCertificate(ALIAS).publicKey.encoded
        val d = MessageDigest.getInstance("SHA-256").digest(spki)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(d)
    }

    fun notAfter(ks: KeyStore): Long =
        (ks.getCertificate(ALIAS) as java.security.cert.X509Certificate).notAfter.time

    fun daysLeft(ks: KeyStore, now: Long = System.currentTimeMillis()): Long =
        (notAfter(ks) - now) / 86_400_000L

    private fun newPassword(): String {
        val b = ByteArray(32)
        SecureRandom().nextBytes(b)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    private fun machineSecret(): ByteArray {
        val who = System.getProperty("user.name") ?: "shop"
        val home = System.getProperty("user.home") ?: "/"
        val os = System.getProperty("os.name") ?: "?"
        return ("cc-khata|" + who + "|" + home + "|" + os).toByteArray()
    }

    private fun key(): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec("cc-khata-hub-identity".toCharArray(), machineSecret(), 120_000, 256)
        return SecretKeySpec(f.generateSecret(spec).encoded, "AES")
    }

    private fun seal(pw: String): ByteArray {
        val iv = ByteArray(12); SecureRandom().nextBytes(iv)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return iv + c.doFinal(pw.toByteArray())
    }

    private fun unseal(b: ByteArray): String {
        val iv = b.copyOfRange(0, 12)
        val body = b.copyOfRange(12, b.size)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(c.doFinal(body))
    }
}
