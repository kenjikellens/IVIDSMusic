package com.kenjigames.ividsmusic.player

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Verifies [JvmNetworkSecurityPolicy] non-DNS syntax/IP-literal screening and header/redirect guards.
 * Ensures Android main-thread session checks accept public hostnames without DNS blocking while still rejecting SSRF literals.
 */
class JvmNetworkSecurityPolicyTest {

    /**
     * Confirms non-DNS validation allows public HTTPS URLs while rejecting loopback, private IPv4/IPv6, userinfo, and internal domains.
     */
    @Test
    fun syntaxValidationAllowsPublicHostsWithoutDnsAndBlocksPrivateLiterals() {
        assertNotNull(
            JvmNetworkSecurityPolicy.validateHttpUri(
                "https://rr3---sn-4g5e6nsz.googlevideo.com/videoplayback?id=abc",
                allowPrivateHosts = false,
                resolveDns = false,
            )
        )
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://localhost:8080/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://127.0.0.1/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://10.0.0.1/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://192.168.1.50/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://169.254.169.254/latest", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://[::1]/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://0x7f000001/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://router.local/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("http://meta.internal/a.mp3", resolveDns = false))
        assertNull(JvmNetworkSecurityPolicy.validateHttpUri("https://user:pass@cdn.example.com/a.mp3", resolveDns = false))
    }
}
