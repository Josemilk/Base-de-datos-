package com.example.security

import android.content.Context
import android.util.Base64
import com.example.data.local.KeyVault
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

data class CertInfo(
    val subject: String,
    val fingerprintSha256: String,
    val validFrom: Long,
    val validUntil: Long,
    val pemPath: String,
    val protocols: String = "TLSv1.3, TLSv1.2",
)

/**
 * Generador y gestor de certificados X.509 auto-firmados (CA + servidor MQTT TLS 1.2/1.3).
 * Usa una instancia aislada de BouncyCastle sin alterar proveedores globales de Android.
 */
class TlsCertManager(
    private val context: Context,
    private val keyVault: KeyVault,
) {
    private val bcProvider = BouncyCastleProvider()
    private val certsDir = File(context.filesDir, "certs").apply { mkdirs() }
    private val keystoreFile = File(certsDir, "coredb_broker.p12")
    val caPemFile = File(certsDir, "coredb_ca.crt")

    @Synchronized
    fun ensureCertificateExists(): CertInfo {
        if (keystoreFile.exists() && caPemFile.exists()) {
            try {
                return readCertInfo()
            } catch (_: Exception) {
                // Regenerar si el archivo local quedó corrupto
            }
        }
        return rotateCertificate()
    }

    @Synchronized
    fun rotateCertificate(): CertInfo {
        val random = SecureRandom()
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 60_000L)
        val notAfter = Date(now + 10L * 365L * 24L * 60L * 60L * 1000L) // 10 años

        val keyPairGen = KeyPairGenerator.getInstance("RSA")
        keyPairGen.initialize(2048, random)
        val keyPair = keyPairGen.generateKeyPair()

        val subject = X500Name("CN=CoreDB-Local-Broker,O=CoreDB,OU=TLS-Authority")
        val serial = BigInteger(128, random).abs().add(BigInteger.ONE)

        val certBuilder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            keyPair.public,
        )

        val extUtils = JcaX509ExtensionUtils()
        certBuilder.addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        certBuilder.addExtension(
            Extension.keyUsage,
            true,
            KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment or KeyUsage.keyCertSign or KeyUsage.cRLSign),
        )
        certBuilder.addExtension(
            Extension.extendedKeyUsage,
            false,
            ExtendedKeyUsage(arrayOf(KeyPurposeId.id_kp_serverAuth, KeyPurposeId.id_kp_clientAuth)),
        )
        certBuilder.addExtension(
            Extension.subjectKeyIdentifier,
            false,
            extUtils.createSubjectKeyIdentifier(keyPair.public),
        )
        // SAN para que Eclipse Paho valide correctamente localhost y 127.0.0.1 sobre mqtts://
        val san = GeneralNames(
            arrayOf(
                GeneralName(GeneralName.dNSName, "localhost"),
                GeneralName(GeneralName.iPAddress, "127.0.0.1"),
            )
        )
        certBuilder.addExtension(Extension.subjectAlternativeName, false, san)

        val signer = JcaContentSignerBuilder("SHA256withRSA")
            .setProvider(bcProvider)
            .build(keyPair.private)
        val cert: X509Certificate = JcaX509CertificateConverter()
            .setProvider(bcProvider)
            .getCertificate(certBuilder.build(signer))

        val password = keyVault.getOrCreateTlsKeystorePassword()
        val keyStore = KeyStore.getInstance("PKCS12")
        keyStore.load(null, password)
        keyStore.setKeyEntry(KEY_ALIAS, keyPair.private, password, arrayOf(cert))
        FileOutputStream(keystoreFile).use { out ->
            keyStore.store(out, password)
        }
        password.fill('\u0000')

        writePem(cert, caPemFile)
        return buildInfo(cert)
    }

    fun readCertInfo(): CertInfo {
        val cert = loadPublicCert()
        cert.checkValidity()
        return buildInfo(cert)
    }

    private fun buildInfo(cert: X509Certificate): CertInfo {
        val sha256 = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        val fp = sha256.joinToString(":") { "%02X".format(it) }
        return CertInfo(
            subject = cert.subjectX500Principal.name,
            fingerprintSha256 = fp,
            validFrom = cert.notBefore.time,
            validUntil = cert.notAfter.time,
            pemPath = caPemFile.absolutePath,
        )
    }

    private fun loadPublicCert(): X509Certificate {
        val cf = CertificateFactory.getInstance("X.509")
        return FileInputStream(caPemFile).use { input ->
            cf.generateCertificate(input) as X509Certificate
        }
    }

    private fun writePem(cert: X509Certificate, file: File) {
        val encoded = Base64.encodeToString(cert.encoded, Base64.DEFAULT)
        val pem = buildString {
            appendLine("-----BEGIN CERTIFICATE-----")
            append(encoded)
            if (!encoded.endsWith("\n")) appendLine()
            appendLine("-----END CERTIFICATE-----")
        }
        file.writeText(pem, Charsets.UTF_8)
    }

    fun createServerSslContext(): SSLContext {
        ensureCertificateExists()
        val password = keyVault.getOrCreateTlsKeystorePassword()
        return try {
            val keyStore = KeyStore.getInstance("PKCS12")
            FileInputStream(keystoreFile).use { keyStore.load(it, password) }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(keyStore, password)
            val context = SSLContext.getInstance("TLS")
            context.init(kmf.keyManagers, null, SecureRandom())
            context
        } finally {
            password.fill('\u0000')
        }
    }

    fun createClientSslSocketFactory(): SSLSocketFactory {
        ensureCertificateExists()
        val cert = loadPublicCert()
        val trustStore = KeyStore.getInstance(KeyStore.getDefaultType())
        trustStore.load(null, null)
        trustStore.setCertificateEntry("coredb_ca", cert)
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(trustStore)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, tmf.trustManagers, SecureRandom())
        return sslContext.socketFactory
    }

    companion object {
        private const val KEY_ALIAS = "coredb_broker"
    }
}
