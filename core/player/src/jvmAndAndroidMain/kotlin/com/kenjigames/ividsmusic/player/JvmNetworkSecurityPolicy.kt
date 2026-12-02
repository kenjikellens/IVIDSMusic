package com.kenjigames.ividsmusic.player

import java.net.InetAddress
import java.net.URI

/**
 * Shared JVM/Android network security policy for validating stream URIs, redirect chains, and HTTP headers.
 * Centralizes SSRF and header-splitting protections so Desktop and Android playback share identical guards without DNS blocking on UI threads.
 */
internal object JvmNetworkSecurityPolicy {

    private val CONTROL_OR_CRLF_REGEX = Regex("[\\r\\n\\u0000]")
    private val HEADER_NAME_TOKEN_REGEX = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]+$")
    private val DOTTED_IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val OBFUSCATED_IP_HOST_REGEX = Regex(
        "^(?:\\d+|0x[0-9a-f]+|0[0-7]+)(?:\\.(?:\\d+|0x[0-9a-f]+|0[0-7]+))*$",
        RegexOption.IGNORE_CASE,
    )
    private val SENSITIVE_CROSS_ORIGIN_HEADERS = setOf(
        "authorization",
        "proxy-authorization",
        "cookie",
        "cookie2",
        "host",
        "content-length",
        "transfer-encoding",
        "connection",
    )

    /**
     * Parses [rawUrl], enforces HTTP(S) without userinfo or control chars, and blocks loopback/private targets unless [allowPrivateHosts] is `true`.
     * Set [resolveDns] to `false` on main-thread UI/session entry points so hostnames do not trigger blocking DNS lookups before network dispatch.
     */
    fun validateHttpUri(
        rawUrl: String,
        allowPrivateHosts: Boolean = false,
        resolveDns: Boolean = true,
    ): URI? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(trimmed)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (!allowPrivateHosts && isPrivateOrLoopbackHost(host, resolveDns = resolveDns)) return null
        return uri
    }

    /**
     * Validates a redirect hop from [currentUrl] to [location], blocking unsafe schemes, userinfo, control chars, and SSRF targets.
     * When [allowLoopbackChain] is `true`, private targets remain permitted only if [currentUrl] itself originated from a private/loopback host.
     */
    fun validateRedirectTarget(
        currentUrl: String,
        location: String,
        allowLoopbackChain: Boolean = false,
    ): URI? {
        val cleanLocation = location.trim()
        if (cleanLocation.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(cleanLocation)) return null
        val currentUri = runCatching { URI(currentUrl) }.getOrNull() ?: return null
        val resolved = runCatching { currentUri.resolve(cleanLocation) }.getOrNull() ?: return null
        val currentIsPrivate = allowLoopbackChain &&
            currentUri.host?.let { isPrivateOrLoopbackHost(it, resolveDns = true) } == true
        return validateHttpUri(resolved.toString(), allowPrivateHosts = currentIsPrivate, resolveDns = true)
    }

    /**
     * Removes CR, LF, and NUL characters from [raw] header values to prevent HTTP header injection.
     * Returns the single-line sanitized value for upstream proxy or media requests.
     */
    fun sanitizeHeaderValue(raw: String): String = raw.replace(CONTROL_OR_CRLF_REGEX, "")

    /**
     * Validates and trims an HTTP header [raw] name against RFC 7230 token characters.
     * Returns empty string when invalid so callers omit malformed header keys.
     */
    fun sanitizeHeaderName(raw: String): String {
        val trimmed = raw.trim()
        return if (HEADER_NAME_TOKEN_REGEX.matches(trimmed)) trimmed else ""
    }

    /**
     * Returns `true` when [name] is a credential or hop-by-hop header that must not cross redirect origins.
     * Used by proxy and OkHttp redirect handlers when hostnames change mid-redirect.
     */
    fun isSensitiveCrossOriginHeader(name: String): Boolean =
        name.trim().lowercase() in SENSITIVE_CROSS_ORIGIN_HEADERS

    /**
     * Checks whether [host] targets `localhost`, `.local`, `.internal`, an obfuscated/private IP literal, or resolves to a non-public IP when [resolveDns] is enabled.
     * Uses pure literal inspection when [resolveDns] is `false` so Android main-thread session callbacks never raise `NetworkOnMainThreadException`.
     */
    internal fun isPrivateOrLoopbackHost(host: String, resolveDns: Boolean = true): Boolean {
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
        DOTTED_IPV4_REGEX.matchEntire(normalized)?.let { match ->
            val octets = (1..4).mapNotNull { idx ->
                match.groupValues[idx].toIntOrNull()?.takeIf { it in 0..255 }
            }
            if (octets.size == 4) {
                return isUnsafeIpv4Bytes(octets[0], octets[1], octets[2], octets[3])
            }
        }
        val looksLikeIpLiteral = normalized.contains(':') || OBFUSCATED_IP_HOST_REGEX.matches(normalized)
        if (!resolveDns) {
            if (!looksLikeIpLiteral) return false
            if (!normalized.contains(':')) return true
            return isUnsafeIpv6LiteralWithoutDns(normalized)
        }
        return try {
            val addresses = InetAddress.getAllByName(normalized)
            if (addresses.isEmpty()) return true
            addresses.any(::isNonPublicAddress)
        } catch (_: SecurityException) {
            true
        } catch (_: Exception) {
            looksLikeIpLiteral
        }
    }

    /**
     * Evaluates an [InetAddress] against loopback, link-local, site-local, multicast, `0.0.0.0/8`, CGNAT, and unique-local ranges.
     * Keeps public routable unicast addresses permitted while blocking internal infrastructure ranges.
     */
    private fun isNonPublicAddress(addr: InetAddress): Boolean =
        addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress ||
            isSpecialUseIp(addr)

    /**
     * Inspects bracket-stripped IPv6 literals via Java's numeric parser without invoking remote DNS lookups.
     * Falls back to blocking when numeric parsing fails so malformed IPv6 host literals are rejected offline.
     */
    private fun isUnsafeIpv6LiteralWithoutDns(normalized: String): Boolean {
        val withoutZone = normalized.substringBefore('%')
        val isHexOrPunctOnly = withoutZone.all { ch ->
            ch in '0'..'9' || ch in 'a'..'f' || ch == ':' || ch == '.'
        }
        if (!isHexOrPunctOnly) return true
        return try {
            isNonPublicAddress(InetAddress.getByName(withoutZone))
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Checks IPv4 octets offline for `0.0.0.0/8`, `10/8`, `127/8`, `169.254/16`, `172.16/12`, `192.168/16`, CGNAT `100.64/10`, and multicast `224/4`.
     * Prevents blocking DNS or numeric parsing calls during main-thread MediaSession URL checks.
     */
    private fun isUnsafeIpv4Bytes(b0: Int, b1: Int, b2: Int, b3: Int): Boolean {
        val isMulticastOrReserved = b0 >= 224
        val isPrivate = b0 == 0 ||
            b0 == 10 ||
            b0 == 127 ||
            (b0 == 100 && (b1 and 0xC0) == 64) ||
            (b0 == 169 && b1 == 254) ||
            (b0 == 172 && b1 in 16..31) ||
            (b0 == 192 && b1 == 168) ||
            (b0 == 192 && b1 == 0 && b2 == 0) ||
            (b0 == 198 && (b1 == 18 || b1 == 19))
        return isPrivate || isMulticastOrReserved || (b0 == 255 && b1 == 255 && b2 == 255 && b3 == 255)
    }

    /**
     * Checks whether [addr] falls within IPv4 `0.0.0.0/8`, CGNAT (`100.64.0.0/10`), or IPv6 Unique Local (`fc00::/7`).
     * Supplements Java's built-in [InetAddress] flags for carrier-grade NAT and unspecified networks.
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
