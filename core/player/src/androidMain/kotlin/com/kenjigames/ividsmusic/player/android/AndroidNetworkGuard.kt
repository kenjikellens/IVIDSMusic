package com.kenjigames.ividsmusic.player.android

import com.kenjigames.ividsmusic.player.JvmNetworkSecurityPolicy
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Provides SSRF-safe OkHttp clients and main-thread-safe URI validation for Android ExoPlayer streaming and prefetching.
 * Delegates host/redirect security checks to [JvmNetworkSecurityPolicy] while enforcing manual redirect inspection in [SafeRedirectInterceptor].
 */
internal object AndroidNetworkGuard {

    private const val MAX_REDIRECTS = 5
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    /**
     * Builds an [OkHttpClient] with automatic redirects disabled and manual SSRF-validated redirect handling.
     * Attaches [SafeRedirectInterceptor] so ExoPlayer and prefetcher traffic share strict redirect validation on IO threads.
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
     * Validates that [rawUrl] uses HTTP(S) without userinfo or control chars and avoids main-thread DNS lookups.
     * Safe to call inside Android's main-thread `MediaSession.Callback.onAddMediaItems`; DNS resolution runs later in [SafeRedirectInterceptor].
     */
    fun validatePublicHttpUriSyntax(rawUrl: String): URI? =
        JvmNetworkSecurityPolicy.validateHttpUri(rawUrl, allowPrivateHosts = false, resolveDns = false)

    /**
     * Validates that [rawUrl] uses HTTP(S) without userinfo or control chars and resolves to a public host.
     * Performs DNS resolution via [JvmNetworkSecurityPolicy] and must only be invoked from background IO threads.
     */
    fun validatePublicHttpUri(rawUrl: String): URI? =
        JvmNetworkSecurityPolicy.validateHttpUri(rawUrl, allowPrivateHosts = false, resolveDns = true)

    /**
     * Validates a redirect hop from [currentUrl] to [location], blocking private/loopback targets and userinfo.
     * Invoked on IO threads during manual redirect following inside [SafeRedirectInterceptor].
     */
    fun validateRedirectTarget(currentUrl: String, location: String): URI? =
        JvmNetworkSecurityPolicy.validateRedirectTarget(currentUrl, location, allowLoopbackChain = false)

    private class SafeRedirectInterceptor : Interceptor {
        /**
         * Validates the initial URL via DNS and manually follows up to [MAX_REDIRECTS] hops while blocking SSRF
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
                        if (JvmNetworkSecurityPolicy.isSensitiveCrossOriginHeader(headerName)) {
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
