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
 * and album status over `\\.\pipe\discord-ipc-0..4` when Discord is running locally and a
 * valid Discord Application ID is configured via `-Divids.discord.appId` or `IVIDSMUSIC_DISCORD_APP_ID`.
 */
class DiscordRichPresenceService(
    private val json: Json = DefaultPlatformJson,
    private val clientId: String? = resolveConfiguredClientId()
) {
    private var pipe: RandomAccessFile? = null
    private var enabled: Boolean = false

    /**
     * Enables or disables Discord Rich Presence updates, clearing any active status when disabled.
     */
    suspend fun setEnabled(enabled: Boolean, activeTrack: Track?, isPlaying: Boolean) {
        this.enabled = enabled && !clientId.isNullOrBlank()
        if (!this.enabled) {
            clearPresence()
            disconnect()
        } else {
            updatePresence(activeTrack, isPlaying)
        }
    }

    /**
     * Publishes [track] and [isPlaying] state to Discord when enabled and configured, failing safely otherwise.
     */
    suspend fun updatePresence(track: Track?, isPlaying: Boolean) {
        if (!enabled || clientId.isNullOrBlank()) return
        withContext(Dispatchers.IO) {
            if (track == null || !isPlaying) {
                clearPresence()
                return@withContext
            }
            val activePipe = ensureConnected(clientId) ?: return@withContext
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
            if (ok) drainReplyFrame(activePipe) else disconnect()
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
                putJsonObject("args") { put("pid", resolvePid()) }
                put("nonce", UUID.randomUUID().toString())
            }
            if (sendFrame(activePipe, OP_FRAME, json.encodeToString(payload))) {
                drainReplyFrame(activePipe)
            } else {
                disconnect()
            }
        }
    }

    /** Opens `\\.\pipe\discord-ipc-0..4`, performs the Discord RPC v1 handshake, and validates the response frame. */
    private fun ensureConnected(appId: String): RandomAccessFile? {
        pipe?.let { return it }
        if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return null
        for (slot in 0..4) {
            val candidate = runCatching { RandomAccessFile("""\\.\pipe\discord-ipc-$slot""", "rw") }.getOrNull()
                ?: continue
            val handshake = buildJsonObject {
                put("v", 1)
                put("client_id", appId)
            }
            if (sendFrame(candidate, OP_HANDSHAKE, json.encodeToString(handshake)) && drainReplyFrame(candidate)) {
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

    /** Reads and discards a bounded Discord IPC reply frame so the pipe buffer never stalls. */
    private fun drainReplyFrame(target: RandomAccessFile): Boolean = runCatching {
        val header = ByteArray(8)
        target.readFully(header)
        val length = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
        if (length !in 0..MAX_IPC_REPLY_BYTES) return false
        if (length > 0) {
            val body = ByteArray(length)
            target.readFully(body)
        }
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
        const val MAX_IPC_REPLY_BYTES = 64 * 1024

        fun resolveConfiguredClientId(): String? {
            val raw = System.getProperty("ivids.discord.appId")
                ?: System.getenv("IVIDSMUSIC_DISCORD_APP_ID")
                ?: return null
            val trimmed = raw.trim()
            return trimmed.takeIf { it.length in 17..20 && it.all(Char::isDigit) }
        }
    }
}
