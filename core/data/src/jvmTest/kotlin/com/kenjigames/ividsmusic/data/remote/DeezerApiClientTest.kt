package com.kenjigames.ividsmusic.data.remote

import com.kenjigames.ividsmusic.domain.model.AppResult
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies [DeezerApiClient] quota rate-limit retry behavior against a local mock HTTP server.
 */
class DeezerApiClientTest {

    /**
     * Confirms Deezer error code `4` (Quota limit exceeded) triggers automatic retry and succeeds cleanly.
     */
    @Test
    fun retriesAutomaticallyOnDeezerQuotaErrorCode4() = runTest {
        val calls = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/search") { exchange ->
            val attempt = calls.incrementAndGet()
            val body = if (attempt == 1) {
                """{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}"""
            } else {
                """{"data":[{"id":123,"title":"Midnight City","duration":243,"rank":50000,"artist":{"id":10,"name":"M83"},"album":{"id":20,"title":"Hurry Up"}}]}"""
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val client = HttpClient(OkHttp)
        try {
            val api = DeezerApiClient(
                httpClient = client,
                json = Json { ignoreUnknownKeys = true },
                baseUrl = "http://127.0.0.1:${server.address.port}"
            )
            val result = api.searchTracks("M83")
            assertTrue(result is AppResult.Success)
            assertEquals(2, calls.get())
            assertEquals("Midnight City", result.data.single().title)
        } finally {
            client.close()
            server.stop(0)
        }
    }
}
