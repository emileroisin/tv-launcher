package com.emile.tvlauncher.companion

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import kotlin.concurrent.thread

const val COMPANION_PORT = 8765

/**
 * Mini serveur HTTP local (Wi-Fi uniquement) pour l'app téléphone.
 * Volontairement minimal : quelques routes JSON, une requête à la fois, pas de dépendance.
 */
class LocalServer(private val handler: (method: String, path: String, body: JSONObject?) -> JSONObject) {

    @Volatile private var server: ServerSocket? = null

    fun start() {
        if (server != null) return
        val socket = try {
            ServerSocket(COMPANION_PORT, 8, InetAddress.getByName("0.0.0.0"))
        } catch (e: Exception) {
            return
        }
        server = socket
        thread(name = "companion-server", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: SocketException) {
                    break
                } catch (e: Exception) {
                    continue
                }
                thread(isDaemon = true) { serve(client) }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun serve(client: Socket) {
        client.use { s ->
            runCatching {
                s.soTimeout = 15000
                // Seulement le réseau local
                val remote = s.inetAddress
                if (!(remote.isSiteLocalAddress || remote.isLoopbackAddress || remote.isLinkLocalAddress)) return

                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')

                var contentLength = 0
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.lowercase().startsWith("content-length:")) {
                        contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                val body = if (contentLength in 1..(4 * 1024 * 1024)) {
                    // Content-Length compte des octets : on lit jusqu'à les avoir tous (accents compris)
                    val text = StringBuilder()
                    val chunk = CharArray(1024)
                    var bytes = 0
                    while (bytes < contentLength) {
                        val n = reader.read(chunk)
                        if (n < 0) break
                        val piece = String(chunk, 0, n)
                        text.append(piece)
                        bytes += piece.toByteArray(Charsets.UTF_8).size
                    }
                    runCatching { JSONObject(text.toString()) }.getOrNull()
                } else {
                    null
                }

                val response = runCatching { handler(method, path, body) }
                    .getOrElse { JSONObject().put("error", it.message ?: "erreur") }
                val bytes = response.toString().toByteArray(Charsets.UTF_8)
                val out = s.getOutputStream()
                out.write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
                )
                out.write(bytes)
                out.flush()
            }
        }
    }
}
