package com.emile.tvremote

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.emile.tvremote.ai.TvCompanion
import com.emile.tvremote.ai.DEFAULT_MODEL
import com.emile.tvremote.ai.FilmIdea
import com.emile.tvremote.ai.Gemini
import com.emile.tvremote.ai.GeminiException
import com.emile.tvremote.ai.NowPlaying
import com.emile.tvremote.ai.Prompts
import com.emile.tvremote.ai.Turn
import com.emile.tvremote.ai.formatTime
import com.emile.tvremote.ai.parseFilmIdeas
import com.emile.tvremote.atv.Identity
import com.emile.tvremote.atv.KeyCodes
import com.emile.tvremote.atv.PairingException
import com.emile.tvremote.atv.PairingSession
import com.emile.tvremote.atv.RemoteConnection
import com.emile.tvremote.atv.TvDiscovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Setup, Code, Remote }

/** Un raccourci : ouvre l'app sur la TV via TV Launcher (lien tvlauncher://). */
data class Shortcut(val label: String) {
    val link get() = "tvlauncher://open?name=" + android.net.Uri.encode(label)
}

val DefaultShortcuts = listOf(
    "Stremio", "Netflix", "YouTube", "Canal+", "Prime Video", "Crunchyroll",
    "M6+", "TF1+", "Spotify", "SoundCloud",
).map { Shortcut(it) }

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val context get() = getApplication<Application>()
    private val prefs = context.getSharedPreferences("remote", Context.MODE_PRIVATE)

    val discovery = TvDiscovery(context)

    var screen by mutableStateOf(if (prefs.getString("host", null) != null) Screen.Remote else Screen.Setup)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var tvName by mutableStateOf(prefs.getString("name", "") ?: "")
        private set

    private val _connection = MutableStateFlow<RemoteConnection?>(null)
    val connection: StateFlow<RemoteConnection?> = _connection

    private var identity: Identity? = null
    private var pairing: PairingSession? = null
    private var pendingHost: String? = null
    private var pendingName: String = ""

    private suspend fun identity(): Identity =
        identity ?: withContext(Dispatchers.Default) { Identity.loadOrCreate(context) }.also { identity = it }

    /** Appelé quand l'app passe au premier plan. */
    fun resume() {
        when (screen) {
            Screen.Remote -> connect()
            Screen.Setup -> discovery.start()
            Screen.Code -> Unit
        }
    }

    /** Appelé quand l'app passe en arrière-plan : on coupe pour économiser la batterie. */
    fun pause() {
        discovery.stop()
        _connection.value?.stop()
    }

    fun clearError() {
        error = null
    }

    fun startPairing(host: String, name: String) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) {
            error = "Indique l'adresse IP de la TV"
            return
        }
        busy = true
        error = null
        viewModelScope.launch {
            try {
                val id = identity()
                val session = PairingSession(id, cleanHost)
                withContext(Dispatchers.IO) { session.start("Télécommande TV Launcher") }
                pairing = session
                pendingHost = cleanHost
                pendingName = name.ifBlank { cleanHost }
                discovery.stop()
                screen = Screen.Code
            } catch (e: PairingException) {
                error = e.message
            } catch (e: Exception) {
                error = "Impossible de joindre la TV à $cleanHost. Elle doit être allumée et sur le même Wi-Fi."
            } finally {
                busy = false
            }
        }
    }

    fun submitCode(code: String) {
        val session = pairing ?: run {
            cancelPairing()
            return
        }
        busy = true
        error = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { session.finish(code) }
                pairing = null
                prefs.edit().putString("host", pendingHost).putString("name", pendingName).apply()
                tvName = pendingName
                screen = Screen.Remote
                connect()
            } catch (e: PairingException) {
                error = e.message
            } catch (e: Exception) {
                error = "La connexion avec la TV a été coupée. Relance l'association."
            } finally {
                busy = false
            }
        }
    }

    fun cancelPairing() {
        val session = pairing
        pairing = null
        viewModelScope.launch(Dispatchers.IO) { session?.close() }
        screen = Screen.Setup
        discovery.start()
    }

    private fun connect() {
        val host = prefs.getString("host", null) ?: return
        viewModelScope.launch {
            val id = identity()
            val existing = _connection.value
            if (existing != null) {
                existing.start()
            } else {
                _connection.value = RemoteConnection(id, host, viewModelScope).also { it.start() }
            }
        }
    }

    /** Oublie la TV (et, si demandé, la clé de la télécommande) puis revient à l'association. */
    fun forgetTv(resetIdentity: Boolean) {
        _connection.value?.stop()
        _connection.value = null
        prefs.edit().clear().apply()
        if (resetIdentity) {
            Identity.reset(context)
            identity = null
        }
        tvName = ""
        error = null
        screen = Screen.Setup
        discovery.start()
    }

    /* ======================= IA (Gemini) ======================= */

    private val aiPrefs = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    var apiKey by mutableStateOf(aiPrefs.getString("key", "") ?: "")
        private set
    var model by mutableStateOf(aiPrefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL)
        private set
    var showOnTv by mutableStateOf(aiPrefs.getBoolean("showOnTv", true))
        private set

    fun saveAiSettings(key: String, modelName: String, onTv: Boolean) {
        apiKey = key.trim()
        model = modelName.trim().ifBlank { DEFAULT_MODEL }
        showOnTv = onTv
        aiPrefs.edit().putString("key", apiKey).putString("model", model).putBoolean("showOnTv", showOnTv).apply()
    }

    /** La TV a-t-elle une clé Gemini (IA du foyer) ? null tant qu'on ne sait pas. */
    var tvAiConfigured by mutableStateOf<Boolean?>(null)
        private set

    fun refreshTvAi() {
        val c = companion() ?: return
        viewModelScope.launch { tvAiConfigured = c.aiConfigured() }
    }

    /**
     * Enregistre la clé. onTv = true : sur la TV pour tout le foyer (le téléphone ne la garde pas).
     * Renvoie le message à afficher via onDone.
     */
    fun saveKey(key: String, modelName: String, onTvToo: Boolean, keepOnPhone: Boolean, backupKey: String = "", onDone: (String) -> Unit) {
        val cleanKey = key.trim()
        val cleanModel = modelName.trim().ifBlank { DEFAULT_MODEL }
        viewModelScope.launch {
            var message = ""
            if (onTvToo && cleanKey.isNotBlank()) {
                val error = companion()?.saveKeyOnTv(cleanKey, cleanModel, previousKey = apiKey.ifBlank { cleanKey }, backupKey = backupKey.trim())
                    ?: "TV non associée"
                message = if (error == null) "Clé enregistrée sur la TV : tout le foyer peut utiliser l'IA." else error
                if (error == null) tvAiConfigured = true
            }
            // Champ vide = on ne touche pas à la clé déjà enregistrée sur le téléphone
            val phoneKey = if (!keepOnPhone) "" else cleanKey.ifBlank { apiKey }
            saveAiSettings(phoneKey, cleanModel, showOnTv)
            if (message.isBlank()) message = if (keepOnPhone) "Clé enregistrée sur ce téléphone." else "Enregistré."
            onDone(message)
        }
    }

    var nowPlaying by mutableStateOf<NowPlaying?>(null)
        private set
    /** Image du film en cours, en fond de la carte « En cours sur la TV ». */
    var nowPlayingArt by mutableStateOf<ImageBitmap?>(null)
        private set
    private var artKey = ""

    private suspend fun refreshArt(c: TvCompanion, np: NowPlaying?) {
        val key = np?.artKey.orEmpty()
        if (key == artKey) return
        artKey = key
        nowPlayingArt = if (np == null) null else c.artwork()?.asImageBitmap()
    }
    var companionReachable by mutableStateOf<Boolean?>(null)
        private set
    var aiBusy by mutableStateOf(false)
        private set
    var aiError by mutableStateOf<String?>(null)
        private set
    var lastQuestion by mutableStateOf("")
        private set
    var lastAnswer by mutableStateOf("")
        private set
    var ideas by mutableStateOf<List<FilmIdea>>(emptyList())
        private set
    /** Titre à taper dans l'app une fois ouverte (proposé dans le clavier de la télécommande). */
    var keyboardPrefill by mutableStateOf("")

    /** Contexte figé au moment de la pause : les questions portent sur ce moment du film. */
    private var filmContext: NowPlaying? = null
    private val history = mutableListOf<Turn>()

    private fun companion(): TvCompanion? = prefs.getString("host", null)?.let { TvCompanion(it) }

    fun refreshNowPlaying() {
        val c = companion() ?: return
        viewModelScope.launch {
            val np = c.nowPlaying()
            companionReachable = np != null
            if (np != null) nowPlaying = np.takeIf { it.title.isNotBlank() }
            if (np != null) refreshArt(c, nowPlaying)
            if (tvAiConfigured == null) tvAiConfigured = c.aiConfigured()
        }
    }

    /** Met la TV en pause et fige le contexte (titre + minute) pour les questions qui suivent. */
    fun pauseForQuestion() {
        viewModelScope.launch {
            val c = companion()
            val paused = c?.pause() == true
            if (!paused) _connection.value?.key(KeyCodes.MEDIA_PAUSE)
            val np = c?.nowPlaying()
            companionReachable = np != null
            nowPlaying = np?.takeIf { it.title.isNotBlank() }
            filmContext = nowPlaying
            history.clear()
            ideas = emptyList()
            lastQuestion = ""
            lastAnswer = ""
        }
    }

    fun resumePlayback() {
        viewModelScope.launch {
            val c = companion()
            c?.hideOnTv()
            val ok = c?.play() == true
            if (!ok) _connection.value?.key(KeyCodes.MEDIA_PLAY)
            filmContext = null
            history.clear()
        }
    }

    fun clearFilmContext() {
        filmContext = null
        history.clear()
    }

    private val findPattern = Regex(
        "(trouve|propose|recommande|conseille|cherche|suggère|suggere).*(film|série|serie|anime|docu|regarder)|" +
            "^(un|une|des) (film|série|serie|anime|documentaire)",
        RegexOption.IGNORE_CASE,
    )

    /** Pose une question à Gemini. imageBase64 : photo de l'écran prise avec le téléphone (facultatif). */
    fun ask(question: String, imageBase64: String? = null) {
        val q = question.trim()
        if (q.isEmpty() && imageBase64 == null) return
        val text = q.ifEmpty { "Qu'est-ce qu'on voit sur cette image ? Si tu reconnais l'œuvre ou l'acteur, dis-le." }
        aiBusy = true
        aiError = null
        lastQuestion = text
        lastAnswer = ""
        viewModelScope.launch {
            try {
                val gemini = Gemini(apiKey, model, companion())
                val film = filmContext
                if (imageBase64 == null && findPattern.containsMatchIn(text)) {
                    val raw = gemini.generate(Prompts.FIND, listOf(Turn("user", text)), useSearch = true)
                    ideas = parseFilmIdeas(raw)
                    if (ideas.isEmpty()) lastAnswer = raw
                } else {
                    ideas = emptyList()
                    history += Turn("user", text)
                    val system = if (film != null) Prompts.film(film) else Prompts.GENERAL
                    val answer = gemini.generate(system, history.takeLast(8), imageBase64, useSearch = film == null)
                    history += Turn("model", answer)
                    lastAnswer = answer
                    if (film != null && showOnTv) {
                        val where = "${film.title} · ${film.app} · ${formatTime(film.positionMs)}"
                        companion()?.showOnTv(where, text, answer)
                    }
                }
            } catch (e: GeminiException) {
                dropPendingQuestion()
                aiError = e.message
            } catch (e: Exception) {
                dropPendingQuestion()
                aiError = "Erreur inattendue : ${e.message}"
            } finally {
                aiBusy = false
            }
        }
    }

    private fun dropPendingQuestion() {
        if (history.lastOrNull()?.role == "user") history.removeAt(history.lastIndex)
    }

    /** Ouvre l'app proposée sur la TV et prépare le titre dans le clavier de la télécommande. */
    fun openIdea(idea: FilmIdea) {
        _connection.value?.openLink("tvlauncher://open?name=" + android.net.Uri.encode(idea.platform))
        keyboardPrefill = idea.title
    }

    override fun onCleared() {
        discovery.stop()
        _connection.value?.stop()
    }
}
