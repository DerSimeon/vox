package lol.simeon.vox.core.crypto

import lol.simeon.vox.core.protocol.Protocol
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-128-GCM wrapper for one voice session. Not thread-safe: each thread that seals/opens must own its own
 * instance (Cipher objects are stateful). Sessions create one per direction/thread as needed.
 */
class SessionCipher(key: ByteArray) {
    init { require(key.size == Protocol.SESSION_KEY_BYTES) { "Session key must be ${Protocol.SESSION_KEY_BYTES} bytes" } }

    private val keySpec = SecretKeySpec(key, "AES")
    private val encrypt = Cipher.getInstance("AES/GCM/NoPadding")
    private val decrypt = Cipher.getInstance("AES/GCM/NoPadding")

    fun seal(nonce: ByteArray, aad: ByteArray, plaintext: ByteBuffer): ByteArray {
        encrypt.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(Protocol.GCM_TAG_BYTES * 8, nonce))
        encrypt.updateAAD(aad)
        val out = ByteArray(plaintext.remaining() + Protocol.GCM_TAG_BYTES)
        val n = encrypt.doFinal(plaintext.duplicate(), ByteBuffer.wrap(out))
        return if (n == out.size) out else out.copyOf(n)
    }

    /** Returns null when the auth tag does not verify. */
    fun open(nonce: ByteArray, aad: ByteArray, sealed: ByteBuffer): ByteBuffer? {
        if (sealed.remaining() < Protocol.GCM_TAG_BYTES) return null
        decrypt.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(Protocol.GCM_TAG_BYTES * 8, nonce))
        decrypt.updateAAD(aad)
        val out = ByteBuffer.allocate(sealed.remaining())
        return try {
            decrypt.doFinal(sealed.duplicate(), out)
            out.flip()
        } catch (e: AEADBadTagException) {
            null
        }
    }

    companion object {
        private val random = SecureRandom()
        fun randomKey(): ByteArray = ByteArray(Protocol.SESSION_KEY_BYTES).also { random.nextBytes(it) }
    }
}
