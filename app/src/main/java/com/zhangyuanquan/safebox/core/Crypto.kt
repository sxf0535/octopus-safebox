package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Argon2id 参数。跟着密文一起存，以后调参也能读旧库。
 *
 * 64 MiB 是刻意的选择：旧 Flutter 版只用了 16 MiB（纯 Dart 实现跑不动更大的），
 * 内存差 4 倍就是离线爆破成本差 4 倍。解锁多花 0.3 秒换这个，值得。
 */
data class KdfParams(
    val memKib: Int = DEFAULT_MEM_KIB,
    val iterations: Int = DEFAULT_ITERATIONS,
    val parallelism: Int = DEFAULT_PARALLELISM
) {
    companion object {
        const val DEFAULT_MEM_KIB = 65536
        const val DEFAULT_ITERATIONS = 3
        const val DEFAULT_PARALLELISM = 2

        /** 旧 Flutter 版写死的参数，导入它的备份时必须按这套派生，不能跟新库混淆。 */
        val LEGACY_FLUTTER = KdfParams(memKib = 16384, iterations = 3, parallelism = 4)
    }
}

/**
 * 加密原语。所有密钥都是 32 字节，所有对称加密都是 AES-256-GCM。
 *
 * 注意：Argon2id 在 64 MiB 参数下要跑 0.5 秒左右，**绝不能在主线程调用**，
 * 否则直接 ANR。调用方负责放到后台线程。
 */
object Crypto {

    const val KEY_LEN = 32
    const val IV_LEN = 12
    const val SALT_LEN = 32
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_LEN = 16

    private val rng = SecureRandom()

    fun random(size: Int): ByteArray = ByteArray(size).also { rng.nextBytes(it) }

    /** Argon2id 派生 32 字节密钥。刻意用显式参数构造，避免版本间重载歧义。 */
    fun argon2id(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams = KdfParams()
    ): ByteArray {
        val p = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withIterations(params.iterations)
            .withMemoryAsKB(params.memKib)
            .withParallelism(params.parallelism)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(p)
        val out = ByteArray(KEY_LEN)
        gen.generateBytes(password, out, 0, KEY_LEN)
        return out
    }

    /** 返回 iv(12) || 密文 || tag(16)，即 Java Cipher 的原生输出前面拼上 iv。 */
    fun encrypt(key: ByteArray, plain: ByteArray, iv: ByteArray = random(IV_LEN)): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        val body = cipher.doFinal(plain)
        val out = ByteArray(iv.size + body.size)
        System.arraycopy(iv, 0, out, 0, iv.size)
        System.arraycopy(body, 0, out, iv.size, body.size)
        return out
    }

    /**
     * 解开 encrypt() 的输出（iv 在前）。
     * 密码错、数据被改都会抛 AEADBadTagException —— 这正是我们要的：不静默返回垃圾。
     */
    fun decrypt(key: ByteArray, packed: ByteArray): ByteArray {
        require(packed.size >= IV_LEN + GCM_TAG_LEN) { L.t("crypto.0") }
        val iv = packed.copyOfRange(0, IV_LEN)
        val body = packed.copyOfRange(IV_LEN, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        return cipher.doFinal(body)
    }

    /**
     * 旧 Flutter 版的封装顺序是 nonce(12) || mac(16) || 密文，
     * 而 Java 的 Cipher 要求 tag 在末尾，所以必须先拆包重排。
     * 只供旧备份导入使用。
     */
    fun decryptLegacyPacked(key: ByteArray, packed: ByteArray): ByteArray {
        require(packed.size >= IV_LEN + GCM_TAG_LEN) { L.t("crypto.1") }
        val iv = packed.copyOfRange(0, IV_LEN)
        val mac = packed.copyOfRange(IV_LEN, IV_LEN + GCM_TAG_LEN)
        val cipherText = packed.copyOfRange(IV_LEN + GCM_TAG_LEN, packed.size)

        val body = ByteArray(cipherText.size + mac.size)
        System.arraycopy(cipherText, 0, body, 0, cipherText.size)
        System.arraycopy(mac, 0, body, cipherText.size, mac.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        return cipher.doFinal(body)
    }

    /**
     * 尽力清零。JVM 上不能保证不残留副本（GC、字符串常量池），
     * 但至少让这块数组在逻辑上立刻失效，缩小暴露窗口。
     */
    fun wipe(vararg buffers: ByteArray?) {
        for (b in buffers) b?.fill(0)
    }
}
