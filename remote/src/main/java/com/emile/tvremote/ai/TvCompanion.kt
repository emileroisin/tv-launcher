package com.emile.tvremote.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Ce qui est en cours de lecture sur la TV (fourni par le compagnon de TV Launcher). */
data class NowPlaying(
    val app: String,
    val packageName: String,
    val title: String,
    val subtitle: String,
    val positionMs: Long,
    val durationMs: Long,
    val paused: Boolean,
    /** Change quand le programme change : sert à savoir quand recharger l'image. */
    val artKey: String = "",
)

/** Client de la petite API locale de TV Launcher (port 8765, Wi-Fi uniquement). */
class TvCompanion(private val host: String) {

    private fun request(method: String, path: String, body: JSONObject? = null): JSONObject? = runCatching {
        val connection = URL("http://$host:8765$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 2500
            connection.readTimeout = 4000
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) { request("GET", "/ping")?.optBoolean("ok") == true }

    /** null si le compagnon ne répond pas ; NowPlaying vide (title "") si rien ne joue. */
    suspend fun nowPlaying(): NowPlaying? = withContext(Dispatchers.IO) {
        val json = request("GET", "/now-playing") ?: return@withContext null
        if (!json.optBoolean("playing")) return@withContext NowPlaying("", "", "", "", 0, 0, true)
        NowPlaying(
            app = json.optString("app"),
            packageName = json.optString("package"),
            title = json.optString("title"),
            subtitle = json.optString("subtitle"),
            positionMs = json.optLong("positionMs"),
            durationMs = json.optLong("durationMs"),
            paused = json.optBoolean("paused"),
            artKey = json.optString("artKey"),
        )
    }

    /** Image du programme en cours (affiche ou vignette), ou null si l'app n'en publie pas. */
    suspend fun artwork(): Bitmap? = withContext(Dispatchers.IO) {
        val json = request("GET", "/now-playing/art") ?: return@withContext null
        val b64 = json.optString("image")
        if (b64.isNotBlank()) {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            return@withContext BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
        val url = json.optString("url")
        if (url.startsWith("https://") || url.startsWith("http://")) {
            return@withContext runCatching {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 4000
                connection.readTimeout = 8000
                try {
                    connection.inputStream.use { BitmapFactory.decodeStream(it) }
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
        }
        null
    }

    suspend fun pause(): Boolean = withContext(Dispatchers.IO) { request("POST", "/pause", JSONObject())?.optBoolean("ok") == true }

    suspend fun play(): Boolean = withContext(Dispatchers.IO) { request("POST", "/play", JSONObject())?.optBoolean("ok") == true }

    suspend fun showOnTv(context: String, question: String, answer: String): Boolean = withContext(Dispatchers.IO) {
        request(
            "POST", "/overlay",
            JSONObject().put("context", context).put("question", question).put("answer", answer),
        )?.optBoolean("ok") == true
    }

    suspend fun hideOnTv() = withContext(Dispatchers.IO) { request("DELETE", "/overlay") }

    /* ---------- IA du foyer : la clé est gardée sur la TV ---------- */

    /** true si une clé Gemini est enregistrée sur la TV, false sinon, null si la TV ne répond pas. */
    suspend fun aiConfigured(): Boolean? = withContext(Dispatchers.IO) {
        request("GET", "/ai/status")?.optBoolean("configured")
    }

    /** Enregistre la clé sur la TV ; renvoie null si c'est bon, sinon le message d'erreur. */
    suspend fun saveKeyOnTv(key: String, model: String, previousKey: String, backupKey: String = ""): String? = withContext(Dispatchers.IO) {
        val reply = request(
            "POST", "/ai/key",
            JSONObject().put("key", key).put("model", model).put("previousKey", previousKey).put("backupKey", backupKey),
        ) ?: return@withContext "La TV ne répond pas (TV Launcher et son compagnon doivent être actifs)"
        if (reply.optBoolean("ok")) null else reply.optString("error", "Refusé par la TV")
    }

    /** Envoie une requête Gemini via la TV. Renvoie (statut HTTP, corps de la réponse). */
    fun generateBlocking(model: String, request: JSONObject): Pair<Int, String> {
        val connection = URL("http://$host:8765/ai/generate").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 3000
            connection.readTimeout = 70_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val payload = JSONObject().put("model", model).put("request", request)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val reply = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val status = reply.optInt("status", 503)
            val body = reply.optString("body")
            val error = reply.optString("error")
            return status to (if (body.isBlank() && error.isNotBlank()) JSONObject().put("error", JSONObject().put("message", error)).toString() else body)
        } finally {
            connection.disconnect()
        }
    }
}
