package com.emile.tvremote.atv

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/*
 * Encodage protobuf minimal, écrit à la main (pas de dépendance ni de génération de code).
 * Code Kotlin pur, réutilisable tel quel pour une future version iPhone (Kotlin Multiplatform).
 */

class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Int) {
        tag(field, 0)
        writeVarint(out, value.toLong() and 0xFFFFFFFFL)
    }

    fun bytes(field: Int, value: ByteArray) {
        tag(field, 2)
        writeVarint(out, value.size.toLong())
        out.write(value)
    }

    fun string(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun message(field: Int, block: ProtoWriter.() -> Unit) = bytes(field, ProtoWriter().apply(block).toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wireType: Int) = writeVarint(out, ((field shl 3) or wireType).toLong())
}

fun proto(block: ProtoWriter.() -> Unit): ByteArray = ProtoWriter().apply(block).toByteArray()

/** Message décodé : numéro de champ -> valeurs (Long pour les entiers, ByteArray pour le reste). */
class ProtoMessage(private val fields: Map<Int, List<Any>>) {
    fun has(field: Int) = fields.containsKey(field)
    fun int(field: Int): Int? = (fields[field]?.firstOrNull() as? Long)?.toInt()
    fun bytes(field: Int): ByteArray? = fields[field]?.firstOrNull() as? ByteArray
    fun string(field: Int): String? = bytes(field)?.toString(Charsets.UTF_8)
    fun message(field: Int): ProtoMessage? = bytes(field)?.let { parseProto(it) }
}

fun parseProto(data: ByteArray): ProtoMessage {
    val fields = HashMap<Int, MutableList<Any>>()
    var i = 0
    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (i >= data.size) throw IllegalStateException("varint tronqué")
            val b = data[i++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 63) throw IllegalStateException("varint trop long")
        }
    }
    while (i < data.size) {
        val key = readVarint()
        val field = (key ushr 3).toInt()
        when ((key and 7).toInt()) {
            0 -> fields.getOrPut(field) { mutableListOf() }.add(readVarint())
            1 -> i += 8
            2 -> {
                val len = readVarint().toInt()
                if (len < 0 || i + len > data.size) throw IllegalStateException("longueur invalide")
                fields.getOrPut(field) { mutableListOf() }.add(data.copyOfRange(i, i + len))
                i += len
            }
            5 -> i += 4
            else -> throw IllegalStateException("type de champ inconnu")
        }
    }
    return ProtoMessage(fields)
}

private fun writeVarint(out: OutputStream, value: Long) {
    var v = value
    while (true) {
        if (v and 0x7FL.inv() == 0L) {
            out.write(v.toInt())
            return
        }
        out.write(((v and 0x7F) or 0x80).toInt())
        v = v ushr 7
    }
}

/** Chaque message est précédé de sa longueur (varint). */
fun writeFramed(out: OutputStream, payload: ByteArray) {
    val buffer = ByteArrayOutputStream()
    writeVarint(buffer, payload.size.toLong())
    buffer.write(payload)
    out.write(buffer.toByteArray())
    out.flush()
}

fun readFramed(input: InputStream): ByteArray {
    var length = 0
    var shift = 0
    while (true) {
        val b = input.read()
        if (b < 0) throw EOFException("Connexion fermée par la TV")
        length = length or ((b and 0x7F) shl shift)
        if (b and 0x80 == 0) break
        shift += 7
        if (shift > 28) throw IllegalStateException("longueur de message invalide")
    }
    val data = ByteArray(length)
    var read = 0
    while (read < length) {
        val n = input.read(data, read, length - read)
        if (n < 0) throw EOFException("Connexion fermée par la TV")
        read += n
    }
    return data
}
