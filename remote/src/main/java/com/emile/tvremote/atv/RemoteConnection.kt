package com.emile.tvremote.atv

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data class Failed(val message: String, val maybeUnpaired: Boolean) : ConnectionState
}

/**
 * Connexion de télécommande (port 6466) : garde la liaison ouverte, répond aux "ping" de la TV,
 * se reconnecte toute seule, et envoie touches, texte et liens d'ouverture d'apps.
 */
class RemoteConnection(
    private val identity: Identity,
    private val host: String,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state

    private val _currentApp = MutableStateFlow("")
    val currentApp: StateFlow<String> = _currentApp

    private val _tvModel = MutableStateFlow("")
    val tvModel: StateFlow<String> = _tvModel

    @Volatile private var socket: SSLSocket? = null
    private val writeLock = Any()
    private var job: Job? = null

    // Fonctions demandées à la TV : ping, touches, clavier, alimentation, volume, liens d'apps
    private val wanted = 1 or 2 or 4 or 32 or 64 or 512
    private var active = wanted
    private var imeCounter = 0
    private var fieldCounter = 0
    private var hasImeCounter = false
    private var hasFieldCounter = false

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            var failures = 0
            while (isActive) {
                try {
                    _state.value = ConnectionState.Connecting
                    val s = identity.connect(host, REMOTE_PORT)
                    socket = s
                    failures = 0
                    readLoop(s)
                } catch (e: SSLException) {
                    failures++
                    _state.value = ConnectionState.Failed(
                        "La TV refuse la connexion sécurisée",
                        maybeUnpaired = failures >= 2,
                    )
                } catch (e: Exception) {
                    failures++
                    _state.value = ConnectionState.Failed(
                        "TV injoignable (allumée et sur le même Wi-Fi ?)",
                        maybeUnpaired = false,
                    )
                } finally {
                    closeSocket()
                }
                delay((1000L * failures).coerceAtMost(8000L))
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        closeSocket()
        _state.value = ConnectionState.Idle
    }

    private fun closeSocket() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun readLoop(s: SSLSocket) {
        val input = s.inputStream
        while (true) {
            handle(parseProto(readFramed(input)))
        }
    }

    private fun handle(msg: ProtoMessage) {
        msg.message(1)?.let { cfg ->
            // remote_configure : on répond avec les fonctions communes
            active = wanted and (cfg.int(1) ?: wanted)
            _tvModel.value = cfg.message(2)?.string(1).orEmpty()
            send(proto {
                message(1) {
                    int(1, active)
                    message(2) {
                        int(3, 1)
                        string(4, "1")
                        string(5, "atvremote")
                        string(6, "1.0.0")
                    }
                }
            })
        }
        if (msg.has(2)) {
            // remote_set_active : la télécommande est prête
            send(proto { message(2) { int(1, active) } })
            _state.value = ConnectionState.Connected
        }
        msg.message(8)?.let { ping ->
            send(proto { message(9) { int(1, ping.int(1) ?: 0) } })
        }
        msg.message(20)?.let { inject ->
            val app = inject.message(1)
            app?.string(12)?.let { _currentApp.value = it }
            imeCounter = app?.int(1) ?: 0
            fieldCounter = inject.message(2)?.int(1) ?: 0
            hasImeCounter = imeCounter != 0
            hasFieldCounter = fieldCounter != 0
        }
        msg.message(22)?.let { show ->
            show.message(2)?.int(1)?.let {
                fieldCounter = it
                hasFieldCounter = true
            }
        }
        msg.message(21)?.let { edit ->
            if (!hasImeCounter) imeCounter = edit.int(1) ?: imeCounter
            if (!hasFieldCounter) fieldCounter = edit.int(2) ?: fieldCounter
        }
    }

    private fun send(payload: ByteArray) {
        val s = socket ?: return
        synchronized(writeLock) {
            runCatching { writeFramed(s.outputStream, payload) }
        }
    }

    private fun sendAsync(payload: ByteArray) {
        scope.launch(Dispatchers.IO) { send(payload) }
    }

    fun key(code: Int, direction: Int = KeyDirection.SHORT) = sendAsync(proto {
        message(10) {
            int(1, code)
            int(2, direction)
        }
    })

    /** Tape du texte dans le champ actif de la TV (recherche Netflix, YouTube…). */
    fun text(value: String) {
        if (value.isEmpty()) return
        sendAsync(proto {
            message(21) {
                int(1, imeCounter)
                int(2, fieldCounter)
                message(3) {
                    int(1, 1)
                    message(2) {
                        int(1, value.length)
                        int(2, value.length)
                        string(3, value)
                    }
                }
            }
        })
    }

    /** Ouvre un lien sur la TV (ouvre l'app qui sait le gérer). */
    fun openLink(link: String) = sendAsync(proto { message(90) { string(1, link) } })
}
