package com.kenjigames.ividsmusic.player.desktop

import kotlinx.coroutines.runBlocking
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Verifies [DesktopAudioCacheTranscoder] JavaFX container detection, YouTube cache key stability, and LRU pruning.
 * Operates purely against URIs and isolated temp folders without external network or `ffmpeg` process execution.
 */
class DesktopAudioCacheTranscoderTest {

    /**
     * Ensures local `.mp3` and `.wav` URIs bypass transcoding while `.m4a` and HTTP streams require MP3 preparation.
     */
    @Test
    fun isDirectlyPlayableByJavaFxDetectsMp3AndWavOnly() {
        assertTrue(DesktopAudioCacheTranscoder.isDirectlyPlayableByJavaFx("file:///C:/Music/track.mp3"))
        assertTrue(DesktopAudioCacheTranscoder.isDirectlyPlayableByJavaFx("file:///C:/Music/TRACK.WAV"))
        assertFalse(DesktopAudioCacheTranscoder.isDirectlyPlayableByJavaFx("file:///C:/Music/track.m4a"))
        assertFalse(DesktopAudioCacheTranscoder.isDirectlyPlayableByJavaFx("https://cdn.example.com/audio.mp3"))
    }

    /**
     * Verifies `googlevideo.com` URLs sharing `id` and `itag` yield identical cache keys across rotating signatures.
     */
    @Test
    fun buildCacheKeyDeduplicatesSignedYouTubeUrlsAndSeparatesDifferentTracks() {
        val urlA =
            "https://rr1---sn.googlevideo.com/videoplayback?expire=111&id=o-ABC123&itag=140&sig=SIG_ONE"
        val urlB =
            "https://rr9---sn.googlevideo.com/videoplayback?expire=222&id=o-ABC123&itag=140&sig=SIG_TWO"
        val otherTrack =
            "https://rr9---sn.googlevideo.com/videoplayback?expire=222&id=o-XYZ999&itag=140&sig=SIG_TWO"

        val keyA = DesktopAudioCacheTranscoder.buildCacheKey(urlA)
        val keyB = DesktopAudioCacheTranscoder.buildCacheKey(urlB)
        val keyOther = DesktopAudioCacheTranscoder.buildCacheKey(otherTrack)
        val hintedA = DesktopAudioCacheTranscoder.buildCacheKey(urlA, cacheKeyHint = "xy3AcmW0lrQ")
        val hintedB = DesktopAudioCacheTranscoder.buildCacheKey(otherTrack, cacheKeyHint = "xy3AcmW0lrQ")

        assertEquals(24, keyA.length)
        assertEquals(keyA, keyB)
        assertNotEquals(keyA, keyOther)
        assertEquals(hintedA, hintedB)
    }

    /**
     * Confirms `pruneOldCacheFiles` keeps only the newest `maxFiles` `.mp3` files while ignoring `.part.mp3` temp files.
     */
    @Test
    fun pruneOldCacheFilesRetainsNewestEntriesOnly() {
        val tempDir = Files.createTempDirectory("ivids-cache-prune-test").toFile()
        try {
            val f1 = File(tempDir, "old.mp3").apply {
                writeText("1")
                setLastModified(1_000L)
            }
            val f2 = File(tempDir, "mid.mp3").apply {
                writeText("2")
                setLastModified(2_000L)
            }
            val f3 = File(tempDir, "new.mp3").apply {
                writeText("3")
                setLastModified(3_000L)
            }
            val inFlightPart = File(tempDir, "active.part.mp3").apply {
                writeText("part")
                setLastModified(500L)
            }

            DesktopAudioCacheTranscoder.pruneOldCacheFiles(tempDir, maxFiles = 2)

            assertFalse(f1.exists())
            assertTrue(f2.exists())
            assertTrue(f3.exists())
            assertTrue(inFlightPart.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /**
     * Verifies fast-start chunk streaming stops at `maxBytes` instead of downloading the entire multi-megabyte track.
     */
    @Test
    fun streamRemoteChunksIntoStopsAtMaxBytesBudget() = runBlocking {
        val totalTrackBytes = 5L * 1024L * 1024L
        val maxBudget = 262_144L
        val bytesServed = AtomicLong(0L)
        val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    server.accept().use { client ->
                        val reader = client.getInputStream().bufferedReader(Charsets.US_ASCII)
                        var rangeHeader: String? = null
                        reader.readLine()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Range:", ignoreCase = true)) {
                                rangeHeader = line.substringAfter(':').trim()
                            }
                        }
                        val spec = rangeHeader?.removePrefix("bytes=")?.split('-')
                        val start = spec?.getOrNull(0)?.toLongOrNull() ?: 0L
                        val end = spec?.getOrNull(1)?.toLongOrNull() ?: (start + 262_143L)
                        val count = (end - start + 1L).coerceAtMost(totalTrackBytes - start).toInt()
                        val body = ByteArray(count) { 0x55 }
                        bytesServed.addAndGet(count.toLong())
                        val out = client.getOutputStream()
                        val headers = "HTTP/1.1 206 Partial Content\r\n" +
                            "Content-Range: bytes $start-${start + count - 1}/$totalTrackBytes\r\n" +
                            "Content-Length: $count\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(headers.toByteArray(Charsets.US_ASCII))
                        out.write(body)
                        out.flush()
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        try {
            val captured = ByteArrayOutputStream()
            BufferedOutputStream(captured).use { sink ->
                DesktopAudioCacheTranscoder.streamRemoteChunksInto(
                    mediaUri = "http://127.0.0.1:${server.localPort}/track.m4a",
                    headers = emptyMap(),
                    sink = sink,
                    chunkSizeBytes = 262_144L,
                    maxBytes = maxBudget,
                    allowPrivateHosts = true,
                )
                sink.flush()
            }
            assertEquals(maxBudget.toInt(), captured.size())
            assertEquals(maxBudget, bytesServed.get())
        } finally {
            runCatching { server.close() }
            serverThread.join(1_000L)
        }
    }
}
