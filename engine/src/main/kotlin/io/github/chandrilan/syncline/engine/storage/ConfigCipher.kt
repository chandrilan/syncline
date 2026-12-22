package io.github.chandrilan.syncline.engine.storage

import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Encrypts rclone.conf the way rclone does, so that it never lies on the phone in plain text and rclone can still
 * read it. The format is fixed by rclone: NaCl's secretbox, which is XSalsa20 with Poly1305. Java has neither.
 * Tested against NaCl's published example and against rclone itself.
 */
public object ConfigCipher {
    private const val HEADER = "RCLONE_ENCRYPT_V0:"
    private const val NONCE = 24
    private const val TAG = 16

    public fun isEncrypted(text: String): Boolean =
        text.lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(";") } == HEADER

    public fun encrypt(text: String, password: String, random: SecureRandom = SecureRandom()): String {
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val box = nonce + seal(text.toByteArray(), nonce, key(password))
        return "# Encrypted rclone configuration File\n\n$HEADER\n" + Base64.getEncoder().encodeToString(box) + "\n"
    }

    /** @throws GeneralSecurityException if the password is wrong or the file is damaged */
    public fun decrypt(text: String, password: String): String {
        val box = try {
            Base64.getMimeDecoder().decode(text.substringAfter(HEADER).trim())
        } catch (e: IllegalArgumentException) {
            throw GeneralSecurityException("not an encrypted rclone.conf", e)
        }
        if (box.size < NONCE + TAG) throw GeneralSecurityException("encrypted rclone.conf is cut off")
        return String(open(box.copyOfRange(NONCE, box.size), box.copyOf(NONCE), key(password)))
    }

    private fun key(password: String) = MessageDigest.getInstance("SHA-256").digest("[$password][rclone-config]".toByteArray())

    internal fun seal(message: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        val stream = stream(nonce, key, message.size + 32)
        val cipher = ByteArray(message.size) { (message[it].toInt() xor stream[it + 32].toInt()).toByte() }
        return poly1305(cipher, stream.copyOf(32)) + cipher
    }

    internal fun open(box: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        val cipher = box.copyOfRange(TAG, box.size)
        val stream = stream(nonce, key, cipher.size + 32)
        if (!MessageDigest.isEqual(poly1305(cipher, stream.copyOf(32)), box.copyOf(TAG))) throw GeneralSecurityException("wrong password")
        return ByteArray(cipher.size) { (cipher[it].toInt() xor stream[it + 32].toInt()).toByte() }
    }

    /** XSalsa20. */
    private fun stream(nonce: ByteArray, key: ByteArray, size: Int): ByteArray {
        val inner = state(key, IntArray(4) { nonce.int(it * 4) })
        val mixed = inner.copyOf().also(::rounds)
        val subkey = ByteArray(32)
        for ((i, word) in intArrayOf(0, 5, 10, 15, 6, 7, 8, 9).withIndex()) subkey.putInt(i * 4, mixed[word])
        val out = ByteArray((size + 63) / 64 * 64)
        for (block in 0 until out.size / 64) {
            val start = state(subkey, intArrayOf(nonce.int(16), nonce.int(20), block, 0))
            val end = start.copyOf().also(::rounds)
            for (i in 0 until 16) out.putInt(block * 64 + i * 4, start[i] + end[i])
        }
        return out.copyOf(size)
    }

    private fun state(key: ByteArray, input: IntArray) = intArrayOf(
        0x61707865, key.int(0), key.int(4), key.int(8),
        key.int(12), 0x3320646e, input[0], input[1],
        input[2], input[3], 0x79622d32, key.int(16),
        key.int(20), key.int(24), key.int(28), 0x6b206574,
    )

    private fun rounds(x: IntArray) {
        fun quarter(a: Int, b: Int, c: Int, d: Int) {
            x[b] = x[b] xor (x[a] + x[d]).rotateLeft(7)
            x[c] = x[c] xor (x[b] + x[a]).rotateLeft(9)
            x[d] = x[d] xor (x[c] + x[b]).rotateLeft(13)
            x[a] = x[a] xor (x[d] + x[c]).rotateLeft(18)
        }
        repeat(10) {
            quarter(0, 4, 8, 12); quarter(5, 9, 13, 1); quarter(10, 14, 2, 6); quarter(15, 3, 7, 11)
            quarter(0, 1, 2, 3); quarter(5, 6, 7, 4); quarter(10, 11, 8, 9); quarter(15, 12, 13, 14)
        }
    }

    private fun poly1305(message: ByteArray, key: ByteArray): ByteArray {
        val r = key.copyOf(16)
        for (i in intArrayOf(3, 7, 11, 15)) r[i] = (r[i].toInt() and 15).toByte()
        for (i in intArrayOf(4, 8, 12)) r[i] = (r[i].toInt() and 252).toByte()
        val factor = number(r)
        var sum = BigInteger.ZERO
        for (start in message.indices step 16) {
            val block = message.copyOfRange(start, minOf(start + 16, message.size)) + 1
            sum = (sum + number(block)) * factor % PRIME
        }
        val tag = (sum + number(key.copyOfRange(16, 32))).toByteArray().reversedArray()
        return ByteArray(TAG) { tag.getOrElse(it) { 0 } }
    }

    private val PRIME = BigInteger.ONE.shiftLeft(130) - BigInteger.valueOf(5)

    private fun number(littleEndian: ByteArray) = BigInteger(1, littleEndian.reversedArray())

    private fun ByteArray.int(at: Int) =
        (this[at].toInt() and 255) or ((this[at + 1].toInt() and 255) shl 8) or ((this[at + 2].toInt() and 255) shl 16) or (this[at + 3].toInt() shl 24)

    private fun ByteArray.putInt(at: Int, value: Int) {
        for (i in 0..3) this[at + i] = (value ushr (8 * i)).toByte()
    }
}
