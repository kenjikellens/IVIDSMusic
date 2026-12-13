package com.kenjigames.ividsmusic.platform

import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Enforces a single running Windows Desktop `.exe` instance using an OS file lock and local
 * loopback control socket so subsequent launches restore and focus the active window instead
 * of spawning duplicate player processes.
 */
class DesktopSingleInstanceGuard(
    private val dataDir: File
) {
    private var lockFileChannel: RandomAccessFile? = null
    private var fileLock: FileLock? = null
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)

    /**
     * Attempts to claim the single-instance lock. Returns `true` for the primary instance and starts
     * listening for restore commands invoking [onRestoreRequested]; returns `false` after signaling
     * an already-running instance to show its window.
     */
    fun acquireOrSignalExisting(onRestoreRequested: () -> Boolean): Boolean {
        dataDir.mkdirs()
        val lockFile = File(dataDir, LOCK_FILENAME)
        val portFile = File(dataDir, PORT_FILENAME)

        val channel = runCatching { RandomAccessFile(lockFile, "rw") }.getOrNull()
        val lock = channel?.let { runCatching { it.channel.tryLock() }.getOrNull() }
        if (lock == null) {
            runCatching { channel?.close() }
            signalExistingInstance(portFile)
            return false
        }

        lockFileChannel = channel
        fileLock = lock
        running.set(true)

        val server = runCatching { ServerSocket(0, 8, InetAddress.getLoopbackAddress()) }.getOrNull()
        if (server != null) {
            serverSocket = server
            runCatching { portFile.writeText(server.localPort.toString()) }
            thread(isDaemon = true, name = "ivids-single-instance") {
                while (running.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    runCatching {
                        client.use { socket ->
                            socket.soTimeout = CLIENT_READ_TIMEOUT_MS
                            val buffer = ByteArray(MAX_COMMAND_BYTES)
                            val read = socket.getInputStream().read(buffer)
                            if (read > 0) {
                                val line = String(buffer, 0, read, Charsets.UTF_8).lineSequence().firstOrNull()?.trim()
                                if (line == CMD_SHOW) {
                                    val restored = runCatching { onRestoreRequested() }.getOrDefault(false)
                                    val reply = if (restored) "OK\n" else "DEAD\n"
                                    runCatching {
                                        socket.getOutputStream().write(reply.toByteArray(Charsets.UTF_8))
                                        socket.getOutputStream().flush()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return true
    }

    /**
     * Releases the loopback socket, file lock, and port marker on clean application shutdown.
     */
    fun release() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { fileLock?.release() }
        fileLock = null
        runCatching { lockFileChannel?.close() }
        lockFileChannel = null
        runCatching { File(dataDir, PORT_FILENAME).delete() }
    }

    /** Connects to the active instance's loopback port and sends a `SHOW` restore signal. */
    private fun signalExistingInstance(portFile: File) {
        val port = runCatching { portFile.readText().trim().toIntOrNull() }.getOrNull() ?: return
        if (port !in 1024..65535) return
        runCatching {
            Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
                socket.soTimeout = 1_000
                socket.getOutputStream().write("$CMD_SHOW\n".toByteArray(Charsets.UTF_8))
                socket.getOutputStream().flush()
            }
        }
    }

    private companion object {
        const val LOCK_FILENAME = "instance.lock"
        const val PORT_FILENAME = "instance.port"
        const val CMD_SHOW = "SHOW"
        const val MAX_COMMAND_BYTES = 32
        const val CLIENT_READ_TIMEOUT_MS = 500
    }
}
