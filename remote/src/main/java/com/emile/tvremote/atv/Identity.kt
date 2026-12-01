package com.emile.tvremote.atv

import android.content.Context
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Identité de la télécommande : une clé RSA et un certificat auto-signé, créés une fois
 * et gardés sur le téléphone. La TV mémorise ce certificat lors de l'appairage.
 */
class Identity(val privateKey: PrivateKey, val certificate: X509Certificate) {

    fun sslContext(): SSLContext {
        val password = "atv".toCharArray()
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry("atv", privateKey, password, arrayOf(certificate))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }
        // La TV présente un certificat auto-signé : on l'accepte (réseau local, comme l'app Google TV)
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
    }

    fun connect(host: String, port: Int, timeoutMs: Int = 6000): SSLSocket {
        val socket = sslContext().socketFactory.createSocket() as SSLSocket
        socket.connect(java.net.InetSocketAddress(host, port), timeoutMs)
        socket.soTimeout = 0
        socket.tcpNoDelay = true
        socket.startHandshake()
        return socket
    }

    companion object {
        private const val PREFS = "identity"

        fun loadOrCreate(context: Context): Identity {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val keyB64 = prefs.getString("key", null)
            val certB64 = prefs.getString("cert", null)
            if (keyB64 != null && certB64 != null) {
                runCatching {
                    val key = KeyFactory.getInstance("RSA")
                        .generatePrivate(PKCS8EncodedKeySpec(Base64.decode(keyB64, Base64.NO_WRAP)))
                    val cert = parseCertificate(Base64.decode(certB64, Base64.NO_WRAP))
                    return Identity(key, cert)
                }
            }
            val created = create()
            prefs.edit()
                .putString("key", Base64.encodeToString(created.privateKey.encoded, Base64.NO_WRAP))
                .putString("cert", Base64.encodeToString(created.certificate.encoded, Base64.NO_WRAP))
                .apply()
            return created
        }

        /** Oublie l'identité (pour réassocier la télécommande depuis zéro). */
        fun reset(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }

        private fun create(): Identity {
            val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val der = selfSignedCertificate(keyPair.public.encoded, keyPair.private, "atvremote")
            return Identity(keyPair.private, parseCertificate(der))
        }

        private fun parseCertificate(der: ByteArray): X509Certificate =
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }
}

/* ---------- Certificat X.509 v3 auto-signé, encodé en DER à la main ---------- */

private fun tlv(tag: Int, content: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(tag)
    val len = content.size
    when {
        len < 0x80 -> out.write(len)
        len < 0x100 -> { out.write(0x81); out.write(len) }
        len < 0x10000 -> { out.write(0x82); out.write(len shr 8); out.write(len and 0xFF) }
        else -> { out.write(0x83); out.write(len shr 16); out.write((len shr 8) and 0xFF); out.write(len and 0xFF) }
    }
    out.write(content)
    return out.toByteArray()
}

private fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { acc, p -> acc + p })
private fun set(vararg parts: ByteArray) = tlv(0x31, parts.fold(ByteArray(0)) { acc, p -> acc + p })
private fun derInt(value: BigInteger) = tlv(0x02, value.toByteArray())

private val SHA256_WITH_RSA = byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)
private val OID_COMMON_NAME = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)
private val DER_NULL = byteArrayOf(0x05, 0x00)

private fun utcTime(date: Date): ByteArray {
    val format = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    return tlv(0x17, format.format(date).toByteArray(Charsets.US_ASCII))
}

private fun selfSignedCertificate(publicKeyInfo: ByteArray, privateKey: PrivateKey, commonName: String): ByteArray {
    val algorithm = seq(SHA256_WITH_RSA, DER_NULL)
    val name = seq(set(seq(OID_COMMON_NAME, tlv(0x0C, commonName.toByteArray(Charsets.UTF_8)))))
    val now = System.currentTimeMillis()
    val validity = seq(
        utcTime(Date(now - 24L * 3600 * 1000)),
        utcTime(Date(now + 20L * 365 * 24 * 3600 * 1000)),
    )
    val version = tlv(0xA0, derInt(BigInteger.valueOf(2)))
    val serial = derInt(BigInteger(63, SecureRandom()).add(BigInteger.ONE))
    val tbs = seq(version, serial, algorithm, name, validity, name, publicKeyInfo)

    val signature = Signature.getInstance("SHA256withRSA").run {
        initSign(privateKey)
        update(tbs)
        sign()
    }
    return seq(tbs, algorithm, tlv(0x03, byteArrayOf(0) + signature))
}
