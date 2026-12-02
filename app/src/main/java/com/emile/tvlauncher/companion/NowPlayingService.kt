package com.emile.tvlauncher.companion

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Service "compagnon" du launcher.
 *
 * Android le garde actif en permanence une fois l'accès aux notifications accordé
 * (une fois, via ADB ou les paramètres). Il sert à deux choses :
 * - lire ce qui est en cours de lecture (titre, épisode, minute) dans Netflix, YouTube, Stremio…
 *   grâce aux sessions média que publient ces apps ;
 * - répondre à l'app téléphone sur le Wi-Fi (port 8765) : lecture en cours, pause, reprise,
 *   affichage d'une réponse de l'IA par-dessus le film, et relais vers Gemini avec la clé du foyer
 *   (gardée sur la TV) pour que les invités puissent utiliser l'IA sans connaître la clé.
 */
class NowPlayingService : NotificationListenerService() {

    private val main = Handler(Looper.getMainLooper())
    private var server: LocalServer? = null
    private var overlay: AnswerOverlay? = null
    private var ai: AiProxy? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        overlay = AnswerOverlay(this)
        ai = AiProxy(this)
        server = LocalServer(::handle).also { it.start() }
    }

    override fun onListenerDisconnected() {
        server?.stop()
        server = null
        onMain { overlay?.hide() }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        super.onDestroy()
    }

    private fun controllers(): List<MediaController> = runCatching {
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        manager.getActiveSessions(ComponentName(this, NowPlayingService::class.java))
    }.getOrElse { emptyList() }

    /** La session média "active" : en lecture d'abord, sinon en pause. */
    private fun current(): MediaController? {
        val all = controllers()
        return all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: all.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PAUSED ||
                    it.playbackState?.state == PlaybackState.STATE_BUFFERING
            }
    }

    private fun nowPlaying(): JSONObject {
        val controller = current() ?: return JSONObject().put("playing", false)
        val meta = controller.metadata
        val state = controller.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        val subtitle = meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L

        var position = state?.position ?: 0L
        if (state != null && state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
            position += (elapsed * state.playbackSpeed).toLong()
        }

        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(controller.packageName, 0)).toString()
        }.getOrDefault(controller.packageName)

        return JSONObject()
            .put("playing", true)
            .put("paused", state?.state != PlaybackState.STATE_PLAYING)
            .put("package", controller.packageName)
            .put("app", appLabel)
            .put("title", title ?: "")
            .put("subtitle", subtitle ?: "")
            .put("album", album ?: "")
            .put("positionMs", position.coerceAtLeast(0))
            .put("durationMs", duration.coerceAtLeast(0))
            .put("artKey", "${controller.packageName}|${title.orEmpty()}|${subtitle.orEmpty()}")
    }

    /**
     * Image du programme en cours (affiche, vignette) telle que l'app la publie.
     * Renvoie {"image": JPEG en base64} ou {"url": "https://..."} si l'app ne donne qu'une adresse.
     */
    private fun artwork(): JSONObject {
        val meta = current()?.metadata ?: return JSONObject()
        val bitmap = listOf(
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        ).firstNotNullOfOrNull { runCatching { meta.getBitmap(it) }.getOrNull() }
        if (bitmap != null) return JSONObject().put("image", encode(bitmap))

        val uri = listOf(
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        ).firstNotNullOfOrNull { meta.getString(it)?.takeIf { s -> s.isNotBlank() } } ?: return JSONObject()

        if (uri.startsWith("http://") || uri.startsWith("https://")) return JSONObject().put("url", uri)
        // Adresse interne à la TV (content://) : on essaie de la lire nous-mêmes
        val local = runCatching {
            contentResolver.openInputStream(Uri.parse(uri))?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }.getOrNull()
        return if (local != null) JSONObject().put("image", encode(local)) else JSONObject()
    }

    private fun encode(bitmap: Bitmap): String {
        val scale = minOf(1f, 720f / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
        val small = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun handle(method: String, path: String, body: JSONObject?): JSONObject = when {
        path == "/ping" -> JSONObject().put("ok", true).put("app", "TV Launcher")
        // IA du foyer : la clé reste sur la TV, les téléphones passent par elle
        path == "/ai/status" -> ai?.status() ?: JSONObject().put("configured", false)
        path == "/ai/key" && method == "POST" -> ai?.configure(body) ?: JSONObject().put("ok", false)
        path == "/ai/key" && method == "DELETE" -> ai?.clear(body) ?: JSONObject().put("ok", false)
        path == "/ai/generate" && method == "POST" -> ai?.generate(body) ?: JSONObject().put("status", 503)
        path == "/now-playing" -> nowPlaying()
        path == "/now-playing/art" -> runCatching { artwork() }.getOrElse { JSONObject() }
        path == "/pause" && method == "POST" -> {
            onMain { current()?.transportControls?.pause() }
            JSONObject().put("ok", true)
        }
        path == "/play" && method == "POST" -> {
            onMain {
                overlay?.hide()
                current()?.transportControls?.play()
            }
            JSONObject().put("ok", true)
        }
        path == "/overlay" && method == "POST" -> {
            val shown = onMain {
                overlay?.show(
                    context = body?.optString("context").orEmpty(),
                    question = body?.optString("question").orEmpty(),
                    answer = body?.optString("answer").orEmpty(),
                )
            } == true
            JSONObject().put("ok", shown).apply {
                if (!shown) put("error", "Affichage par-dessus les apps non autorisé sur la TV")
            }
        }
        path == "/overlay" && method == "DELETE" -> {
            onMain { overlay?.hide() }
            JSONObject().put("ok", true)
        }
        else -> JSONObject().put("error", "route inconnue")
    }

    /** Exécute sur le thread principal et attend le résultat (max 2 s). */
    private fun <T> onMain(block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        var result: T? = null
        val latch = CountDownLatch(1)
        main.post {
            result = runCatching(block).getOrNull()
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        return result
    }
}
