package com.emile.tvremote.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

const val DEFAULT_MODEL = "gemini-3.8-flash"

class GeminiException(message: String) : Exception(message)

data class Turn(val role: String, val text: String)

/**
 * Client minimal de l'API Gemini (generateContent), sans SDK.
 * Deux façons d'envoyer la requête :
 * - avec la clé enregistrée sur ce téléphone (directement chez Google) ;
 * - sinon via la TV (IA du foyer), qui ajoute elle-même la clé : le téléphone ne la connaît pas.
 * La clé n'est jamais dans le code ni dans les APK.
 */
class Gemini(private val apiKey: String, private val model: String, private val viaTv: TvCompanion? = null) {

    suspend fun generate(
        system: String,
        history: List<Turn>,
        imageJpegBase64: String? = null,
        useSearch: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && viaTv == null) throw GeminiException("Ajoute ta clé Google (Gemini) dans les réglages")
        try {
            call(system, history, imageJpegBase64, useSearch)
        } catch (e: GeminiException) {
            // Si la recherche Google n'est pas disponible pour ce modèle ou cette clé, on réessaie sans
            if (useSearch) call(system, history, imageJpegBase64, false) else throw e
        }
    }

    private fun call(system: String, history: List<Turn>, image: String?, useSearch: Boolean): String {
        val contents = JSONArray()
        history.forEachIndexed { index, turn ->
            val parts = JSONArray().put(JSONObject().put("text", turn.text))
            if (image != null && index == history.lastIndex && turn.role == "user") {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().put("mime_type", "image/jpeg").put("data", image)
                    )
                )
            }
            contents.put(JSONObject().put("role", turn.role).put("parts", parts))
        }
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
        if (useSearch) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))

        try {
            val (code, text) = if (apiKey.isBlank() && viaTv != null) {
                viaTv.generateBlocking(model.trim(), body)
            } else {
                direct(body)
            }
            if (code == 412) throw GeminiException("Aucune clé Gemini sur la TV : ajoute-la depuis Réglages (une seule fois)")
            if (code !in 200..299) {
                val message = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
                throw GeminiException(
                    when (code) {
                        400 -> "Requête refusée par Gemini : ${message ?: "erreur 400"}"
                        401, 403 -> "Clé Google refusée. Vérifie-la dans les réglages."
                        404 -> "Modèle « $model » introuvable. Change-le dans les réglages."
                        429 -> "Quota Gemini atteint pour le moment. Réessaie dans un instant."
                        else -> message ?: "Erreur Gemini ($code)"
                    }
                )
            }
            val json = JSONObject(text)
            val candidates = json.optJSONArray("candidates") ?: throw GeminiException("Pas de réponse de Gemini")
            if (candidates.length() == 0) throw GeminiException("Pas de réponse de Gemini")
            val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
                ?: throw GeminiException("Réponse vide")
            val answer = buildString {
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    if (part.optBoolean("thought", false)) continue
                    append(part.optString("text"))
                }
            }.trim()
            if (answer.isEmpty()) throw GeminiException("Réponse vide")
            return answer
        } catch (e: GeminiException) {
            throw e
        } catch (e: Exception) {
            throw GeminiException(
                if (apiKey.isBlank()) "La TV ne répond pas : TV Launcher doit être installé et son compagnon actif"
                else "Gemini injoignable : vérifie la connexion internet du téléphone"
            )
        }
    }

    private fun direct(body: JSONObject): Pair<Int, String> {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("x-goog-api-key", apiKey.trim())
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to text
        } finally {
            connection.disconnect()
        }
    }
}

/* ---------- Consignes données à l'IA ---------- */

object Prompts {

    const val GENERAL = """Tu es l'assistant cinéma et séries de la TV d'Emile, en France.
Réponds en français, de façon naturelle et concise (2 à 6 phrases), sans markdown ni listes à puces.
Ses applications : Netflix, Prime Video, Canal+, Crunchyroll, YouTube, M6+, TF1+ et Stremio.
Si on te demande où regarder quelque chose, vérifie la disponibilité actuelle en France."""

    fun film(nowPlaying: NowPlaying): String = """Tu es l'assistant cinéma intégré à la TV d'Emile.
Il regarde en ce moment : « ${nowPlaying.title} »${if (nowPlaying.subtitle.isNotBlank()) " (${nowPlaying.subtitle})" else ""} sur ${nowPlaying.app}.
Il a mis en pause à ${formatTime(nowPlaying.positionMs)}${if (nowPlaying.durationMs > 0) " sur ${formatTime(nowPlaying.durationMs)}" else ""}.
Règles :
- Réponds en français, en 2 à 5 phrases, sans markdown.
- Règle absolue : ne révèle RIEN de ce qui se passe après ce moment (aucun spoiler), sauf s'il le demande explicitement.
- Tu ne vois pas l'image. Si la question porte sur un détail visuel précis, dis-le et propose-lui d'envoyer une photo de l'écran.
- Si tu n'es pas sûr de l'œuvre ou de ce qui s'est passé à ce moment, dis-le honnêtement plutôt que d'inventer."""

    const val FIND = """Tu aides Emile à choisir quoi regarder ce soir, en France.
Ses applications : Netflix, Prime Video, Canal+, Crunchyroll, YouTube, M6+, TF1+, et Stremio pour le reste.
Propose 4 films ou séries qui correspondent à sa demande. Vérifie la disponibilité actuelle en France avec la recherche.
Réponds UNIQUEMENT avec un tableau JSON, sans texte autour, au format :
[{"titre":"...","annee":"2024","duree":"1 h 34","pourquoi":"une phrase courte","plateforme":"Netflix"}]
"plateforme" doit être une de ses applications ; mets "Stremio" si le titre n'est sur aucune autre."""
}

fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

data class FilmIdea(val title: String, val year: String, val duration: String, val why: String, val platform: String)

/** Extrait le tableau JSON de la réponse (Gemini ajoute parfois du texte ou des balises autour). */
fun parseFilmIdeas(text: String): List<FilmIdea> {
    val start = text.indexOf('[')
    val end = text.lastIndexOf(']')
    if (start < 0 || end <= start) return emptyList()
    return runCatching {
        val array = JSONArray(text.substring(start, end + 1))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            FilmIdea(
                title = o.optString("titre"),
                year = o.optString("annee"),
                duration = o.optString("duree"),
                why = o.optString("pourquoi"),
                platform = o.optString("plateforme", "Stremio"),
            )
        }.filter { it.title.isNotBlank() }
    }.getOrElse { emptyList() }
}
