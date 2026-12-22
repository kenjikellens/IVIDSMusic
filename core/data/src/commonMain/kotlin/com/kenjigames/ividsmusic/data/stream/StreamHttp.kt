package com.kenjigames.ividsmusic.data.stream

import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable

/**
 * Platform-specific HTTP(S) URL validator blocking private, loopback, userinfo-bearing, and control-char URLs.
 */
internal expect fun validateExternalStreamUrl(rawUrl: String): String?

/**
 * Reads an HTTP response body up to [maxBytes] UTF-8 bytes so oversized or malicious responses cannot exhaust heap.
 */
internal suspend fun readBoundedResponseText(response: HttpResponse, maxBytes: Int = MAX_JSON_RESPONSE_BYTES): String {
    val declared = response.contentLength()
    if (declared != null && declared > maxBytes) {
        throw IllegalStateException("Response payload exceeds $maxBytes bytes ($declared)")
    }
    val channel = response.bodyAsChannel()
    val chunks = ArrayList<ByteArray>()
    var total = 0
    val buffer = ByteArray(16_384)
    while (!channel.isClosedForRead) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read < 0) break
        if (read == 0) continue
        total += read
        if (total > maxBytes) {
            throw IllegalStateException("Response payload exceeds $maxBytes bytes")
        }
        chunks += buffer.copyOf(read)
    }
    val combined = ByteArray(total)
    var offset = 0
    for (chunk in chunks) {
        chunk.copyInto(combined, offset)
        offset += chunk.size
    }
    return combined.decodeToString()
}

private const val MAX_JSON_RESPONSE_BYTES = 4 * 1024 * 1024
