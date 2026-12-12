package com.gyroslash.mobile.net

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.gyroslash.mobile.sensor.Sample
import com.gyroslash.mobile.sensor.SensorSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

private const val PC_PORT = 9000
private const val PREFS_NAME = "gyroslash"
private const val LAST_IP_KEY = "last_pc_ip"

enum class LinkStatus {
    IDLE,
    CONNECTING,
    CONNECTED,
    LOST
}

data class ConnectionState(
    val status: LinkStatus = LinkStatus.IDLE,
    val detail: String? = null
)

class PhoneConnection(
    context: Context,
    private val sensorSource: SensorSource
) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generation = AtomicLong()
    private val sequence = AtomicLong()
    private val _state = MutableStateFlow(ConnectionState())

    @Volatile
    private var sessionJob: Job? = null

    @Volatile
    private var outbound: Channel<String>? = null

    val state: StateFlow<ConnectionState> = _state.asStateFlow()
    val lastAddress: String
        get() = preferences.getString(LAST_IP_KEY, "").orEmpty()

    @Synchronized
    fun connect(address: String) {
        val host = address.trim()
        if (host.isEmpty()) {
            _state.value = ConnectionState(LinkStatus.LOST, "PC IP adresini girin.")
            return
        }

        val session = generation.incrementAndGet()
        sessionJob?.cancel()
        outbound?.close()
        outbound = null
        sensorSource.stop()
        _state.value = ConnectionState(LinkStatus.CONNECTING)
        preferences.edit().putString(LAST_IP_KEY, host).apply()
        sessionJob = scope.launch {
            runSession(session, host)
        }
    }

    @Synchronized
    fun disconnect() {
        generation.incrementAndGet()
        sessionJob?.cancel()
        sessionJob = null
        outbound?.close()
        outbound = null
        sensorSource.stop()
        _state.value = ConnectionState(LinkStatus.IDLE)
    }

    fun recenter(): Boolean =
        outbound?.trySend("""{"type":"recenter"}""")?.isSuccess == true

    fun close() {
        disconnect()
        scope.coroutineContext[Job]?.cancel()
    }

    private suspend fun runSession(session: Long, host: String) {
        var socket: DatagramSocket? = null
        var sampleQueue: Channel<String>? = null
        try {
            val remoteAddress = InetAddress.getByName(host)
            val sessionSocket = DatagramSocket()
            socket = sessionSocket
            sessionSocket.soTimeout = 250
            var lastHello = -1_000L
            var acknowledged = false

            while (!acknowledged) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastHello >= 1_000L) {
                    send(sessionSocket, remoteAddress, """{"type":"hello","device":${JSONObject.quote(Build.MODEL)}}""")
                    lastHello = now
                }

                try {
                    val packet = receive(sessionSocket)
                    if (packet.address == remoteAddress &&
                        packet.port == PC_PORT &&
                        JSONObject(packet.text).optString("type") == "ack"
                    ) {
                        acknowledged = true
                    }
                } catch (_: SocketTimeoutException) {
                    // Retry hello until the PC acknowledges the connection.
                }
            }

            if (generation.get() != session) return
            val queue = Channel<String>(Channel.UNLIMITED)
            sampleQueue = queue
            outbound = queue
            sequence.set(0L)
            sensorSource.start { sample ->
                if (generation.get() == session) {
                    queue.trySend(encodeSample(sequence.incrementAndGet(), sample))
                }
            }
            _state.value = ConnectionState(LinkStatus.CONNECTED)

            coroutineScope {
                launch(Dispatchers.IO) {
                    for (message in queue) {
                        send(sessionSocket, remoteAddress, message)
                    }
                }
                awaitCancellation()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (generation.get() == session) {
                _state.value = ConnectionState(LinkStatus.LOST, error.message ?: "Bağlantı hatası.")
            }
        } finally {
            sampleQueue?.close()
            if (generation.get() == session) {
                outbound = null
                sensorSource.stop()
                _state.value = if (_state.value.status == LinkStatus.LOST) {
                    _state.value
                } else {
                    ConnectionState(LinkStatus.IDLE)
                }
            }
            socket?.close()
        }
    }

    private fun encodeSample(sequence: Long, sample: Sample): String {
        require(sample.q.size == 4) { "Quaternion must contain [x, y, z, w]." }
        require(sample.g.size == 3) { "Gyroscope vector must contain [x, y, z]." }
        return JSONObject()
            .put("type", "s")
            .put("seq", sequence)
            .put("t", sample.t)
            .put("q", JSONArray(sample.q.toList()))
            .put("g", JSONArray(sample.g.toList()))
            .toString()
    }

    private fun send(socket: DatagramSocket, address: InetAddress, message: String) {
        val bytes = message.toByteArray(StandardCharsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, address, PC_PORT))
    }

    private fun receive(socket: DatagramSocket): ReceivedMessage {
        val bytes = ByteArray(1_024)
        val packet = DatagramPacket(bytes, bytes.size)
        socket.receive(packet)
        return ReceivedMessage(
            address = packet.address,
            port = packet.port,
            text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
        )
    }

    private data class ReceivedMessage(
        val address: InetAddress,
        val port: Int,
        val text: String
    )
}
