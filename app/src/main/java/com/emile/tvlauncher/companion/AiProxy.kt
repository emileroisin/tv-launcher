package com.emile.tvlauncher.companion

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * L'IA du foyer : la clé Gemini est gardée sur la TV, jamais dans le code ni dans les APK.
 * Les téléphones (le tien et ceux des invités) envoient leur requête à la TV sur le Wi-Fi,
 * et c'est la TV qui la transmet à Google avec la clé. Personne d'autre ne voit la clé.
 */
class AiProxy(context: Context) {

    private val prefs = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    private val key: String get() = prefs.getString("key", "").orEmpty()
    /** Clé de secours (projet relié à la facturation), utilisée seulement quand le quota gratuit est épuisé. */
    private val backupKey: String get() = prefs.getString("backupKey", "").orEmpty()
    private val model: String get() = prefs.getString("model", "").orEmpty().ifBlank { DEFAULT_MODEL }

    fun status(): JSONObject = JSONObject()
        .put("configured", key.isNotBlank())
        .put("backup", backupKey.isNotBlank())
        .put("model", model)

    /** Enregistre la clé sur la TV. Remplacer une clé existante demande de connaître l'ancienne. */
    fun configure(body: JSONObject?): JSONObject {
        val newKey = body?.optString("key").orEmpty().trim()
        val newModel = body?.optString("model").orEmpty().trim()
        val previous = body?.optString("previousKey").orEmpty().trim()
        if (newKey.isEmpty()) return JSONObject().put("ok", false).put("error", "Clé vide")
        if (key.isNotBlank() && key != newKey && previous != key) {
            return JSONObject().put("ok", false).put("error", "Une clé est déjà enregistrée sur la TV")
        }
        val newBackup = body?.optString("backupKey").orEmpty().trim()
        prefs.edit()
            .putString("key", newKey)
            .putString("model", newModel.ifBlank { DEFAULT_MODEL })
            .apply { if (newBackup.isNotEmpty()) putString("backupKey", newBackup) }
            .apply()
        return JSONObject().put("ok", true)
    }

    fun clear(body: JSONObject?): JSONObject {
        if (key.isNotBlank() && body?.optString("previousKey").orEmpty().trim() != key) {
            return JSONObject().put("ok", false).put("error", "Il faut la clé actuelle pour l'effacer")
        }
        prefs.edit().remove("key").remove("backupKey").apply()
        return JSONObject().put("ok", true)
    }

    /**
     * Transmet une requête generateContent à Gemini et renvoie le statut et la réponse brute.
     * Seul ce point d'accès est autorisé : la TV ne sert pas de relais vers autre chose.
     */
    fun generate(body: JSONObject?): JSONObject {
        if (key.isBlank()) {
            return JSONObject().put("status", 412).put("body", "").put("error", "Aucune clé Gemini enregistrée sur la TV")
        }
        val request = body?.optJSONObject("request")
            ?: return JSONObject().put("status", 400).put("body", "").put("error", "Requête vide")
        val wantedModel = body.optString("model").trim().ifBlank { model }
        if (!Regex("[A-Za-z0-9._-]{1,64}").matches(wantedModel)) {
            return JSONObject().put("status", 400).put("body", "").put("error", "Nom de modèle invalide")
        }

        // D'abord la clé gratuite ; si son quota est épuisé (429), la clé de secours payante
        val first = send(key, wantedModel, request)
        if (first.optInt("status") == 429 && backupKey.isNotBlank()) {
            return send(backupKey, wantedModel, request).put("usedBackup", true)
        }
        return first
    }

    private fun send(apiKey: String, wantedModel: String, request: JSONObject): JSONObject {
        val connection = URL("https://generativelanguage.googleapis.com/v1beta/models/$wantedModel:generateContent")
            .openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("x-goog-api-key", apiKey)
            connection.outputStream.use { it.write(request.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            JSONObject().put("status", status).put("body", text)
        } catch (e: Exception) {
            JSONObject().put("status", 503).put("body", "").put("error", "La TV n'arrive pas à joindre Google")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-3.8-flash"
    }
}
