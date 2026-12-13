package com.kenjigames.ividsmusic.platform

import com.kenjigames.ividsmusic.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.RandomAccessFile
import java.lang.management.ManagementFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Opt-in Windows Desktop Discord Rich Presence IPC client publishing the active track, artist,
 * and playback timestamps over `\\.\pipe\discord-ipc-0..9` when Discord is running locally.
 */
class DiscordRichPresenceService(
    private val json: Json = DefaultPlatformJson
) {
    private var pipe: RandomAccessFile? = null
    private var enabled: Boolean = false

    /**
     * Enables or disables Discord Rich Presence updates, clearing any active status when disabled.
     */
    suspend fun setEnabled(enabled: Boolean, activeTrack: Track?, isPlaying: Boolean) {
        this.enabled = enabled
        if (!enabled) {
            clearPresence()
            disconnect()
        } else {
            updatePresence(activeTrack, isPlaying)
        }
    }

    /**
     * Publishes [track] and [isPlaying] state to Discord when enabled, failing silently if Discord is absent.
     */
    suspend fun updatePresence(track: Track?, isPlaying: Boolean) {
        if (!enabled) return
        withContext(Dispatchers.IO) {
            if (track == null || !isPlaying) {
                clearPresence()
                return@withContext
            }
            val activePipe = ensureConnected() ?: return@withContext
            val pid = resolvePid()
            val nonce = UUID.randomUUID().toString()
            val payload = buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                putJsonObject("args") {
                    put("pid", pid)
                    putJsonObject("activity") {
                        put("details", track.title.take(120))
                        put("state", "by ${track.artist}".take(120))
                        put("type", 2)
                        putJsonObject("assets") {
                            put("large_text", track.album.ifBlank { "IVIDS Music" }.take(120))
                        }
                    }
                }
                put("nonce", nonce)
            }
            val ok = sendFrame(activePipe, OP_FRAME, json.encodeToString(payload))
            if (!ok) disconnect()
        }
    }

    /**
     * Clears Discord Rich Presence activity and closes the IPC pipe safely on shutdown.
     */
    suspend fun clearAndDisconnect() {
        clearPresence()
        disconnect()
    }

    /** Sends an empty `SET_ACTIVITY` frame to clear the listener's active status on Discord. */
    private suspend fun clearPresence() {
        val activePipe = pipe ?: return
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                putJsonObject("args") {
                    put("pid", resolvePid())
                }
                put("nonce", UUID.randomUUID().toString())
            }
            if (!sendFrame(activePipe, OP_FRAME, json.encodeToString(payload))) {
                disconnect()
            }
        }
    }

    /** Opens `\\.\pipe\discord-ipc-0..4` and sends the Discord RPC v1 handshake packet. */
    private fun ensureConnected(): RandomAccessFile? {
        pipe?.let { return it }
        if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return null
        for (slot in 0..4) {
            val candidate = runCatching { RandomAccessFile("""\\.\pipe\discord-ipc-$slot""", "rw") }.getOrNull()
                ?: continue
            val handshake = buildJsonObject {
                put("v", 1)
                put("client_id", DEFAULT_DISCORD_APP_ID)
            }
            if (sendFrame(candidate, OP_HANDSHAKE, json.encodeToString(handshake))) {
                pipe = candidate
                return candidate
            }
            runCatching { candidate.close() }
        }
        return null
    }

    /** Writes a little-endian `[opcode:4][length:4][utf8-json]` Discord IPC packet. */
    private fun sendFrame(target: RandomAccessFile, opcode: Int, jsonBody: String): Boolean = runCatching {
        val bytes = jsonBody.toByteArray(Charsets.UTF_8)
        val header = ByteBuffer.allocate(8)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(opcode)
            .putInt(bytes.size)
            .array()
        target.write(header)
        target.write(bytes)
        true
    }.getOrDefault(false)

    /** Closes the active IPC named pipe handle cleanly. */
    private fun disconnect() {
        runCatching { pipe?.close() }
        pipe = null
    }

    private fun resolvePid(): Int = runCatching {
        ManagementFactory.getRuntimeMXBean().name.substringBefore('@').toIntOrNull() ?: 1
    }.getOrDefault(1)

    private companion object {
        const val OP_HANDSHAKE = 0
        const val OP_FRAME = 1
        const val DEFAULT_DISCORD_APP_ID = "1290000000000000000"
    }
}
