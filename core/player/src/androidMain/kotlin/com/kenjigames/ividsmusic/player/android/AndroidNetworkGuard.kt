package com.kenjigames.ividsmusic.player.android

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Provides SSRF-safe OkHttp clients and redirect validation for Android ExoPlayer streaming and prefetching.
 * Blocks loopback, link-local, site-local, `0.0.0.0/8`, CGNAT, and cross-origin credential header leaks.
 */
internal object AndroidNetworkGuard {

    private const val MAX_REDIRECTS = 5
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    private val CONTROL_OR_CRLF_REGEX = Regex("[\\r\\n\\u0000]")
    private val SENSITIVE_CROSS_ORIGIN_HEADERS = setOf(
        "authorization",
        "proxy-authorization",
        "cookie",
        "cookie2"
    )

    /**
     * Builds an [OkHttpClient] with automatic redirects disabled and manual SSRF-validated redirect handling.
     */
    fun buildSafeStreamingClient(readTimeoutSeconds: Long = 30L): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15L, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(SafeRedirectInterceptor())
            .build()

    /**
     * Validates that [rawUrl] uses HTTP(S) without userinfo or control chars and targets a public host.
     */
    fun validatePublicHttpUri(rawUrl: String): URI? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(trimmed)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (isPrivateOrLoopbackHost(host)) return null
        return uri
    }

    /**
     * Validates a redirect hop from [currentUrl] to [location], blocking private/loopback targets and userinfo.
     */
    fun validateRedirectTarget(currentUrl: String, location: String): URI? {
        val cleanLocation = location.trim()
        if (cleanLocation.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(cleanLocation)) return null
        val currentUri = runCatching { URI(currentUrl) }.getOrNull() ?: return null
        val resolved = runCatching { currentUri.resolve(cleanLocation) }.getOrNull() ?: return null
        return validatePublicHttpUri(resolved.toString())
    }

    private fun isPrivateOrLoopbackHost(host: String): Boolean {
        val normalized = host.trim().lowercase().trim('[', ']')
        if (normalized.isEmpty() || normalized == "localhost" || normalized.endsWith(".localhost")) return true
        return try {
            val addresses = InetAddress.getAllByName(normalized)
            if (addresses.isEmpty()) return true
            addresses.any { addr ->
                addr.isAnyLocalAddress ||
                    addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress ||
                    isSpecialUseIp(addr)
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun isSpecialUseIp(addr: InetAddress): Boolean {
        val bytes = addr.address
        return when (bytes.size) {
            4 -> {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                b0 == 0 || (b0 == 100 && (b1 and 0xC0) == 64)
            }
            16 -> (bytes[0].toInt() and 0xFE) == 0xFC
            else -> true
        }
    }

    private class SafeRedirectInterceptor : Interceptor {
        /**
         * Validates the initial URL and manually follows up to [MAX_REDIRECTS] hops while blocking SSRF
         * targets and stripping credential headers across origin boundaries.
         */
        override fun intercept(chain: Interceptor.Chain): Response {
            var request = chain.request()
            val initialHost = request.url.host.lowercase()
            if (validatePublicHttpUri(request.url.toString()) == null) {
                throw IOException("Blocked unsafe Android stream URL host")
            }

            var response = chain.proceed(request)
            var hops = 0
            while (response.code in REDIRECT_CODES && hops < MAX_REDIRECTS) {
                val location = response.header("Location") ?: break
                val nextUri = validateRedirectTarget(request.url.toString(), location)
                    ?: run {
                        response.close()
                        throw IOException("Blocked unsafe redirect target")
                    }
                response.close()
                val nextHost = nextUri.host?.lowercase().orEmpty()
                val builder = request.newBuilder().url(nextUri.toString())
                if (nextHost != initialHost) {
                    for (headerName in request.headers.names()) {
                        if (headerName.lowercase() in SENSITIVE_CROSS_ORIGIN_HEADERS) {
                            builder.removeHeader(headerName)
                        }
                    }
                }
                if (response.code == 303 && request.method != "GET" && request.method != "HEAD") {
                    builder.method("GET", null)
                }
                request = builder.build()
                response = chain.proceed(request)
                hops++
            }
            return response
        }
    }
}
