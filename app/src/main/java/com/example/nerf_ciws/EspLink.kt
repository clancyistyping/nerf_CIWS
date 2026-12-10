package com.example.nerf_ciws

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.Locale

class EspLink(
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
) {
    // Newest messages win if the network falls behind
    private val outbox = Channel<String>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var job: Job? = null
    @Volatile private var lastPongAt = 0L

    val isConnected: Boolean
        get() = lastPongAt != 0L && SystemClock.elapsedRealtime() - lastPongAt < 2000

    fun connect(ip: String, port: Int = 4210) {
        disconnect()
        job = scope.launch(Dispatchers.IO) {
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = 200 // lets the receive loop notice cancellation
                    val address = InetAddress.getByName(ip)
                    log("UDP target $ip:$port")
                    launch { sendLoop(socket, address, port) }
                    launch { heartbeatLoop() }
                    receiveLoop(socket)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("ERR link: ${e.message}")
            }
        }
    }

    fun sendTrack(pan: Float, tilt: Float, fire: Boolean) {
        outbox.trySend("T,%.3f,%.3f,%d\n".format(Locale.US, pan, tilt, if (fire) 1 else 0))
    }

    fun disconnect() {
        job?.cancel()
        job = null
        lastPongAt = 0L
        while (outbox.tryReceive().isSuccess) { /* drop stale messages */ }
    }

    private suspend fun sendLoop(socket: DatagramSocket, address: InetAddress, port: Int) {
        for (message in outbox) {
            try {
                val bytes = message.toByteArray()
                socket.send(DatagramPacket(bytes, bytes.size, address, port))
            } catch (e: IOException) {
                log("ERR send: ${e.message}")
            }
        }
    }

    private suspend fun heartbeatLoop() {
        while (true) {
            outbox.trySend("H\n")
            delay(500)
        }
    }

    private suspend fun receiveLoop(socket: DatagramSocket) = coroutineScope {
        val buffer = ByteArray(64)
        while (isActive) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                val message = String(packet.data, 0, packet.length).trim()
                if (message == "PONG") lastPongAt = SystemClock.elapsedRealtime()
                else log("ESP: $message")
            } catch (_: SocketTimeoutException) {
                // nothing arrived in 200 ms, loop again
            } catch (e: IOException) {
                log("ERR recv: ${e.message}")
                delay(500)
            }
        }
    }
}