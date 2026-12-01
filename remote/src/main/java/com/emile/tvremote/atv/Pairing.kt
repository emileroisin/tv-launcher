package com.emile.tvremote.atv

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

const val PAIRING_PORT = 6467
const val REMOTE_PORT = 6466

class PairingException(message: String) : Exception(message)

/**
 * Appairage avec la TV (port 6467), en deux temps :
 * 1. start() : la TV affiche un code de 6 caractères.
 * 2. finish(code) : on prouve qu'on a vu le code, la TV mémorise notre certificat.
 * Fonctions bloquantes : à appeler hors du thread principal.
 */
class PairingSession(private val identity: Identity, private val host: String) {

    private var socket: SSLSocket? = null

    private fun header(block: ProtoWriter.() -> Unit) = proto {
        int(1, 2)   // protocol_version
        int(2, 200) // status OK
        block()
    }

    private fun exchange(message: ByteArray, expectedField: Int): ProtoMessage {
        val s = socket ?: throw PairingException("Connexion fermée")
        writeFramed(s.outputStream, message)
        val reply = parseProto(readFramed(s.inputStream))
        val status = reply.int(2) ?: 0
        if (status != 200) {
            throw PairingException(
                when (status) {
                    402 -> "Code incorrect"
                    401 -> "Configuration refusée par la TV"
                    else -> "La TV a refusé l'appairage (statut $status)"
                }
            )
        }
        if (!reply.has(expectedField)) throw PairingException("Réponse inattendue de la TV")
        return reply
    }

    private val hexEncoding: ProtoWriter.() -> Unit = {
        int(1, 3) // ENCODING_TYPE_HEXADECIMAL
        int(2, 6) // 6 caractères
    }

    fun start(clientName: String) {
        socket = identity.connect(host, PAIRING_PORT)
        // pairing_request -> pairing_request_ack
        exchange(header {
            message(10) {
                string(1, "atvremote")
                string(2, clientName)
            }
        }, 11)
        // options -> options
        exchange(header {
            message(20) {
                message(1, hexEncoding) // input_encodings
                int(3, 1)               // preferred_role = INPUT
            }
        }, 20)
        // configuration -> configuration_ack : la TV affiche alors le code
        exchange(header {
            message(30) {
                message(1, hexEncoding)
                int(2, 1) // client_role = INPUT
            }
        }, 31)
    }

    fun finish(code: String) {
        val s = socket ?: throw PairingException("Relance l'appairage")
        val clean = code.trim().uppercase()
        if (!Regex("[0-9A-F]{6}").matches(clean)) throw PairingException("Le code fait 6 caractères (0-9, A-F)")

        val client = identity.certificate.publicKey as RSAPublicKey
        val server = s.session.peerCertificates.first().publicKey as RSAPublicKey
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(hex(clean.substring(2)))
        }.digest()

        if ((digest[0].toInt() and 0xFF) != clean.substring(0, 2).toInt(16)) {
            throw PairingException("Code incorrect")
        }
        exchange(header { message(40) { bytes(1, digest) } }, 41)
        close()
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun unsigned(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
