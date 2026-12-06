package lol.simeon.vox.server.web

import lol.simeon.vox.core.transport.Clock
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * One-time, short-lived tokens that let a browser open a voice session as a given player/admin.
 * Tokens are 192 random bits (base64url); redeemed or expired tokens are gone for good.
 */
class WebTokenStore(private val ttlMs: Long, private val clock: Clock = Clock.SYSTEM) {
    private class Entry(val grant: WebGrant, val expiresAt: Long)

    private val tokens = ConcurrentHashMap<String, Entry>()
    private val random = SecureRandom()

    fun issue(grant: WebGrant): String {
        prune()
        val bytes = ByteArray(24).also { random.nextBytes(it) }
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        tokens[token] = Entry(grant, clock.millis() + ttlMs)
        return token
    }

    /** @return the grant, or null if unknown, expired or already used. */
    fun redeem(token: String): WebGrant? {
        val entry = tokens.remove(token) ?: return null
        return if (clock.millis() <= entry.expiresAt) entry.grant else null
    }

    fun revokeAll() = tokens.clear()

    private fun prune() {
        val now = clock.millis()
        tokens.values.removeIf { it.expiresAt < now }
    }
}
