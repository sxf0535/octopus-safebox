package com.zhangyuanquan.safebox.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class CryptoTest {

    private val password = "一次性的测试主密码-2026".toByteArray(Charsets.UTF_8)

    /** Argon2id 必须确定性：同样的输入永远得到同一把钥匙，否则解不开自己写的库。 */
    @Test
    fun argon2id_isDeterministic() {
        val salt = ByteArray(32) { it.toByte() }
        val a = Crypto.argon2id(password, salt)
        val b = Crypto.argon2id(password, salt)
        assertArrayEquals(a, b)
        assertEquals(Crypto.KEY_LEN, a.size)
    }

    /** 换一个 salt 就必须得到完全不同的钥匙 —— 否则 salt 形同虚设。 */
    @Test
    fun argon2id_changesWithSalt() {
        val a = Crypto.argon2id(password, ByteArray(32) { 0 })
        val b = Crypto.argon2id(password, ByteArray(32) { 1 })
        assertNotEquals(a.toList(), b.toList())
    }

    /** 换密码也必须变。 */
    @Test
    fun argon2id_changesWithPassword() {
        val salt = ByteArray(32) { 7 }
        val a = Crypto.argon2id("aaaa".toByteArray(), salt)
        val b = Crypto.argon2id("aaab".toByteArray(), salt)
        assertNotEquals(a.toList(), b.toList())
    }

    /** 参数不同必须得到不同钥匙，否则改了参数会静默读坏旧库。 */
    @Test
    fun argon2id_changesWithParams() {
        val salt = ByteArray(32) { 3 }
        val a = Crypto.argon2id(password, salt, KdfParams(memKib = 8192, iterations = 1, parallelism = 1))
        val b = Crypto.argon2id(password, salt, KdfParams(memKib = 8192, iterations = 2, parallelism = 1))
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun gcm_roundTrip() {
        val key = Crypto.random(Crypto.KEY_LEN)
        val plain = "平台=GitHub 账号=alice 密码=P@ss w0rd 验证码=483920".toByteArray(Charsets.UTF_8)
        val packed = Crypto.encrypt(key, plain)

        // iv 在最前面，长度固定 12
        assertEquals(Crypto.IV_LEN + plain.size + 16, packed.size)
        assertArrayEquals(plain, Crypto.decrypt(key, packed))
    }

    @Test
    fun gcm_wrongKeyFails() {
        val packed = Crypto.encrypt(Crypto.random(Crypto.KEY_LEN), "机密".toByteArray())
        try {
            Crypto.decrypt(Crypto.random(Crypto.KEY_LEN), packed)
            fail("用错的钥匙竟然解开了")
        } catch (e: Exception) {
            assertTrue("应当是 GCM 校验失败，实际是 ${e.javaClass.simpleName}",
                e is AEADBadTagException || e.cause is AEADBadTagException)
        }
    }

    /** 改动密文里任何一个字节，都必须被拒绝，不能返回垃圾明文。 */
    @Test
    fun gcm_tamperDetected() {
        val key = Crypto.random(Crypto.KEY_LEN)
        val packed = Crypto.encrypt(key, "机密内容".toByteArray())
        packed[packed.size - 1] = (packed[packed.size - 1].toInt() xor 0xFF).toByte()
        try {
            Crypto.decrypt(key, packed)
            fail("篡改后的密文竟然解开了")
        } catch (e: Exception) {
            assertTrue(e is AEADBadTagException || e.cause is AEADBadTagException)
        }
    }

    /** 同一份明文两次加密必须得到不同密文（iv 不复用）。 */
    @Test
    fun gcm_ivIsNeverReused() {
        val key = Crypto.random(Crypto.KEY_LEN)
        val plain = "同样的内容".toByteArray()
        val a = Crypto.encrypt(key, plain)
        val b = Crypto.encrypt(key, plain)
        assertNotEquals(a.copyOfRange(0, Crypto.IV_LEN).toList(), b.copyOfRange(0, Crypto.IV_LEN).toList())
        assertNotEquals(a.toList(), b.toList())
    }

    /**
     * 旧 Flutter 版的封装是 nonce ‖ mac ‖ 密文，Java Cipher 却要求 tag 在末尾。
     * 这里手工按旧版顺序打包，验证重排逻辑能正确解开。
     */
    @Test
    fun legacyPacked_reorderWorks() {
        val key = Crypto.random(Crypto.KEY_LEN)
        val plain = "旧版备份里的条目 JSON".toByteArray(Charsets.UTF_8)
        val iv = Crypto.random(Crypto.IV_LEN)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val body = cipher.doFinal(plain)              // 密文 ‖ tag(16)
        val ct = body.copyOfRange(0, body.size - 16)
        val tag = body.copyOfRange(body.size - 16, body.size)

        val legacy = iv + tag + ct                    // 旧版顺序
        assertArrayEquals(plain, Crypto.decryptLegacyPacked(key, legacy))

        // 顺带证明新版布局直接解开旧格式是解不开的（否则说明格式判断写反了）
        try {
            Crypto.decrypt(key, legacy)
            fail("新版布局居然能直接解开旧格式，说明判断逻辑有问题")
        } catch (e: Exception) {
            assertNotNull(e)
        }
    }

    @Test
    fun wipe_clearsBuffer() {
        val b = byteArrayOf(1, 2, 3, 4)
        Crypto.wipe(b)
        assertArrayEquals(ByteArray(4), b)
        assertFalse(b.any { it != 0.toByte() })
    }

    private fun assertNotNull(o: Any?) = assertTrue("异常不该是 null", o != null)
}
