package com.kenjigames.ividsmusic.player.desktop

import com.kenjigames.ividsmusic.player.JvmNetworkSecurityPolicy
import java.net.URI

/**
 * Desktop facade over [JvmNetworkSecurityPolicy] for stream URI validation, redirect checks, and HTTP header sanitization.
 * Keeps desktop callers decoupled from cross-platform security policy internals while eliminating duplicated validation code.
 */
internal object DesktopNetworkGuard {

    /**
     * Parses [rawUrl], verifies HTTP(S) without userinfo or control chars, and blocks private hosts unless [allowPrivateHosts] is `true`.
     * Delegates to [JvmNetworkSecurityPolicy.validateHttpUri] for consistent SSRF filtering.
     */
    fun validateHttpUri(rawUrl: String, allowPrivateHosts: Boolean = false): URI? =
        JvmNetworkSecurityPolicy.validateHttpUri(rawUrl, allowPrivateHosts = allowPrivateHosts, resolveDns = true)

    /**
     * Validates a redirect hop from [currentUrl] to [location], blocking public-to-private/loopback downgrades.
     * Preserves loopback redirects only when [currentUrl] itself points to a local proxy/loopback endpoint.
     */
    fun validateRedirectTarget(currentUrl: String, location: String): URI? =
        JvmNetworkSecurityPolicy.validateRedirectTarget(currentUrl, location, allowLoopbackChain = true)

    /**
     * Strips CR, LF, and NUL control characters from [raw] HTTP header values.
     * Prevents HTTP header injection on desktop upstream requests and proxy responses.
     */
    fun sanitizeHeaderValue(raw: String): String = JvmNetworkSecurityPolicy.sanitizeHeaderValue(raw)

    /**
     * Normalizes and validates an HTTP header [raw] name against RFC 7230 token characters.
     * Returns an empty string when the header key contains disallowed characters.
     */
    fun sanitizeHeaderName(raw: String): String = JvmNetworkSecurityPolicy.sanitizeHeaderName(raw)

    /**
     * Returns `true` when [name] is a credential or hop-by-hop header restricted on cross-origin redirects.
     * Delegates to [JvmNetworkSecurityPolicy.isSensitiveCrossOriginHeader].
     */
    fun isSensitiveCrossOriginHeader(name: String): Boolean =
        JvmNetworkSecurityPolicy.isSensitiveCrossOriginHeader(name)
}
