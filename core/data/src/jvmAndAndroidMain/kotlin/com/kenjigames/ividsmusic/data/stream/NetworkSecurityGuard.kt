package com.kenjigames.ividsmusic.data.stream

import java.net.InetAddress
import java.net.URI

/**
 * Platform-backed validator rejecting non-HTTP(S), userinfo-bearing, control-char, or private/loopback URLs
 * returned by external stream mirrors in `commonMain`.
 */
internal actual fun validateExternalStreamUrl(rawUrl: String): String? =
    NetworkSecurityGuard.validateHttpUri(rawUrl, allowPrivateHosts = false)?.toString()

/**
 * Validates outbound HTTP(S) URLs, redirect targets, and header values against SSRF and CRLF injection.
 * Blocks redirects from public hosts into loopback, link-local, or private network address ranges.
 */
internal object NetworkSecurityGuard {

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
     * Returns the validated [URI] or `null` when the target is malformed or violates network boundaries.
     */
    fun validateHttpUri(rawUrl: String, allowPrivateHosts: Boolean = false): URI? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(trimmed)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null

        if (!allowPrivateHosts && isPrivateOrLoopbackHost(host)) {
            return null
        }
        return uri
    }

    /**
     * Validates an `https://` URI with optional [allowedHosts] allowlist and strict private-host rejection.
     * Used by OTA update and external binary downloaders to prevent cleartext or untrusted host redirects.
     */
    fun validateHttpsUri(rawUrl: String, allowedHosts: Set<String> = emptySet()): URI? {
        val uri = validateHttpUri(rawUrl, allowPrivateHosts = false) ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (allowedHosts.isNotEmpty()) {
            val host = uri.host?.trim()?.lowercase().orEmpty()
            val matched = allowedHosts.any { allowed ->
                host == allowed || host.endsWith(".$allowed")
            }
            if (!matched) return null
        }
        return uri
    }

    /**
     * Validates a redirect hop from [currentUrl] to [location], blocking downgrades into private/loopback networks.
     * Preserves loopback redirects only when the initial [currentUrl] itself explicitly targets a loopback/private host.
     */
    fun validateRedirectTarget(currentUrl: String, location: String): URI? {
        val cleanLocation = location.trim()
        if (cleanLocation.isEmpty() || CONTROL_OR_CRLF_REGEX.containsMatchIn(cleanLocation)) return null
        val currentUri = runCatching { URI(currentUrl) }.getOrNull() ?: return null
        val resolved = runCatching { currentUri.resolve(cleanLocation) }.getOrNull() ?: return null
        val currentHostIsPrivate = currentUri.host?.let { isExplicitlyPrivateOrLoopback(it) } == true
        return validateHttpUri(resolved.toString(), allowPrivateHosts = currentHostIsPrivate)
    }

    /**
     * Strips CR, LF, and NUL bytes from HTTP header values to prevent HTTP response/request splitting.
     * Returns the sanitized single-line header string.
     */
    fun sanitizeHeaderValue(raw: String): String =
        raw.replace(CONTROL_OR_CRLF_REGEX, "")

    /**
     * Validates and normalizes an HTTP header [raw] name against RFC 7230 token characters.
     * Returns empty string when the header name contains invalid characters or control bytes.
     */
    fun sanitizeHeaderName(raw: String): String {
        val trimmed = raw.trim()
        return if (HEADER_NAME_TOKEN_REGEX.matches(trimmed)) trimmed else ""
    }

    /**
     * Returns `true` when [name] is a credential or hop-by-hop header that must not leak on cross-origin redirects.
     */
    fun isSensitiveCrossOriginHeader(name: String): Boolean =
        name.trim().lowercase() in SENSITIVE_CROSS_ORIGIN_HEADERS

    /**
     * Returns `true` when [host] is `localhost`/`.local`/`.internal`, an obfuscated/numeric IP literal, or resolves
     * to a loopback, link-local, site-local, `0.0.0.0/8`, CGNAT, or unique-local IP address.
     */
    internal fun isPrivateOrLoopbackHost(host: String): Boolean =
        checkHostPrivate(host, failClosedOnUnknownHost = false)

    /**
     * Checks whether [host] explicitly identifies a private/loopback host without treating offline DNS failure as private.
     */
    private fun isExplicitlyPrivateOrLoopback(host: String): Boolean =
        checkHostPrivate(host, failClosedOnUnknownHost = false)

    private fun checkHostPrivate(host: String, failClosedOnUnknownHost: Boolean): Boolean {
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
            looksLikeIpLiteral || failClosedOnUnknownHost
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
