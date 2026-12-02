package com.kenjigames.ividsmusic.player.desktop

import java.net.InetAddress
import java.net.URI

/**
 * Validates HTTP(S) redirect hops and strips CRLF/NUL characters from headers in desktop playback.
 * Prevents SSRF into loopback/private networks from public redirects and blocks HTTP header splitting.
 */
internal object DesktopNetworkGuard {

    private val CONTROL_OR_CRLF_REGEX = Regex("[\\r\\n\\u0000]")
    private val HEADER_NAME_TOKEN_REGEX = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]+$")
    private val OBFUSCATED_IP_HOST_REGEX = Regex("^(?:\\d+|0x[0-9a-f]+|0[0-7]+)(?:\\.(?:\\d+|0x[0-9a-f]+|0[0-7]+))*$", RegexOption.IGNORE_CASE)
    private val SENSITIVE_CROSS_ORIGIN_HEADERS = setOf(
        "authorization",
        "proxy-authorization",
        "cookie",
        "cookie2",
        "host",
        "content-length",
        "transfer-encoding",
        "connection"
    )

    /**
     * Parses [rawUrl], verifies an `http`/`https` scheme without userinfo or control chars, and optionally blocks private IPs.
     * Returns the validated [URI] or `null` when malformed or violating network boundaries.
     */
    fun validateHttpUri(rawUrl: String, allowPrivateHosts: Boolean = false): URI? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(trimmed)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (!allowPrivateHosts && isPrivateOrLoopbackHost(host)) return null
        return uri
    }

    /**
     * Validates a redirect hop from [currentUrl] to [location], blocking public-to-private/loopback downgrades.
     * Allows loopback redirects only when [currentUrl] itself targeted a loopback/private address.
     */
    fun validateRedirectTarget(currentUrl: String, location: String): URI? {
        val cleanLocation = location.trim()
        if (cleanLocation.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(cleanLocation)) return null
        val currentUri = runCatching { URI(currentUrl) }.getOrNull() ?: return null
        val resolved = runCatching { currentUri.resolve(cleanLocation) }.getOrNull() ?: return null
        val scheme = resolved.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!resolved.rawUserInfo.isNullOrEmpty()) return null
        val host = resolved.host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val currentIsPrivate = currentUri.host?.let(::isPrivateOrLoopbackHost) == true
        if (!currentIsPrivate && isPrivateOrLoopbackHost(host)) return null
        return resolved
    }

    /**
     * Removes CR, LF, and NUL characters from HTTP header values to prevent header injection.
     * Returns the sanitized single-line header string.
     */
    fun sanitizeHeaderValue(raw: String): String = raw.replace(CONTROL_OR_CRLF_REGEX, "")

    /**
     * Validates and normalizes an HTTP header [raw] name against RFC 7230 token characters.
     * Returns empty string when invalid.
     */
    fun sanitizeHeaderName(raw: String): String {
        val trimmed = raw.trim()
        return if (HEADER_NAME_TOKEN_REGEX.matches(trimmed)) trimmed else ""
    }

    /**
     * Returns `true` when [name] is a credential or hop-by-hop header that must be stripped on cross-origin redirects.
     */
    fun isSensitiveCrossOriginHeader(name: String): Boolean =
        name.trim().lowercase() in SENSITIVE_CROSS_ORIGIN_HEADERS

    /**
     * Checks whether [host] is `localhost`/`.local`/`.internal`, an obfuscated/numeric IP literal, or resolves
     * to a loopback, link-local, site-local, `0.0.0.0/8`, CGNAT, or unique-local IP address.
     */
    private fun isPrivateOrLoopbackHost(host: String): Boolean {
        val normalized = host.trim().lowercase().trim('[', ']')
        if (normalized.isEmpty() ||
            normalized == "localhost" ||
            normalized.endsWith(".localhost") ||
            normalized.endsWith(".local") ||
            normalized.endsWith(".internal")
        ) {
            return true
        }
        if (normalized == "example" || normalized.endsWith(".example")) {
            return false
        }
        val looksLikeIpLiteral = normalized.contains(':') || OBFUSCATED_IP_HOST_REGEX.matches(normalized)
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
        } catch (_: SecurityException) {
            true
        } catch (_: Exception) {
            looksLikeIpLiteral
        }
    }

    /**
     * Checks whether [addr] falls within IPv4 `0.0.0.0/8`, CGNAT (`100.64.0.0/10`), or IPv6 Unique Local (`fc00::/7`).
     */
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
}
