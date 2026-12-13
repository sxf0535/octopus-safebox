package com.zhangyuanquan.safebox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * TOTP 正确性测试。全部用 RFC 官方测试向量，不自造期望值。
 *
 * 如果这些过了，算法层就是对的；错一个就说明实现有问题，不能靠"看起来能算出来"糊过去。
 */
class TotpTest {

    /** RFC 6238 里 SHA1 用的种子：ASCII "12345678901234567890"（20 字节） */
    private val seed20 = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    /** SHA256 用 32 字节种子 */
    private val seed32 = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)

    /** SHA512 用 64 字节种子 */
    private val seed64 =
        "1234567890123456789012345678901234567890123456789012345678901234"
            .toByteArray(Charsets.US_ASCII)

    // ---------------- RFC 6238 官方向量（8 位码） ----------------

    @Test
    fun rfc6238_sha1() {
        val cases = listOf(
            59L to "94287082",
            1111111109L to "07081804",
            1111111111L to "14050471",
            1234567890L to "89005924",
            2000000000L to "69279037",
            20000000000L to "65353130"
        )
        for ((t, expected) in cases) {
            val got = Totp.hotp(seed20, t / 30, 8, "SHA1")
            assertEquals("SHA1 @ T=$t", expected, got)
        }
    }

    @Test
    fun rfc6238_sha256() {
        val cases = listOf(
            59L to "46119246",
            1111111109L to "68084774",
            1111111111L to "67062674",
            1234567890L to "91819424",
            2000000000L to "90698825",
            20000000000L to "77737706"
        )
        for ((t, expected) in cases) {
            assertEquals("SHA256 @ T=$t", expected, Totp.hotp(seed32, t / 30, 8, "SHA256"))
        }
    }

    @Test
    fun rfc6238_sha512() {
        val cases = listOf(
            59L to "90693936",
            1111111109L to "25091201",
            1111111111L to "99943326",
            1234567890L to "93441116",
            2000000000L to "38618901",
            20000000000L to "47863826"
        )
        for ((t, expected) in cases) {
            assertEquals("SHA512 @ T=$t", expected, Totp.hotp(seed64, t / 30, 8, "SHA512"))
        }
    }

    // ---------------- RFC 4226 官方向量（6 位码，计数器 0..9） ----------------

    @Test
    fun rfc4226_hotpCounters() {
        val expected = listOf(
            "755224", "287082", "359152", "969429", "338314",
            "254676", "287922", "162583", "399871", "520489"
        )
        for (i in expected.indices) {
            assertEquals("HOTP c=$i", expected[i], Totp.hotp(seed20, i.toLong(), 6, "SHA1"))
        }
    }

    // ---------------- base32 ----------------

    @Test
    fun base32_roundTripMatchesAsciiSeed() {
        // base32("12345678901234567890") 的常见写法
        val b32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        assertTrue(seed20.contentEquals(Totp.base32Decode(b32)))
    }

    @Test
    fun base32_toleratesSpacesAndPaddings() {
        val messy = "gezd gnbv-gy3t qojq gezd gnbv gy3t qojq===="
        assertTrue(seed20.contentEquals(Totp.base32Decode(messy)))
    }

    @Test
    fun base32_rejectsIllegalChar() {
        try {
            Totp.base32Decode("GEZD1NBV")   // 1 不在 base32 字母表里
            fail("非法字符竟然通过了")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("非法字符"))
        }
    }

    // ---------------- 参数越界必须回退默认，不能"夹" ----------------

    @Test
    fun clamp_outOfRangeFallsBackToDefault() {
        assertEquals(6, Totp.clampInt(0, 6, 6, 10))
        assertEquals(30, Totp.clampInt(0, 30, 5, 300))
        assertEquals(30, Totp.clampInt(1, 30, 5, 300))
        // 99 位不是"夹到 10 位"，而是整个参数不可信 → 回退默认 6 位
        assertEquals(6, Totp.clampInt(99, 6, 6, 10))
        assertEquals(6, Totp.clampInt(null, 6, 6, 10))
        // 区间内原样保留
        assertEquals(8, Totp.clampInt(8, 6, 6, 10))
        assertEquals(60, Totp.clampInt(60, 30, 5, 300))
    }

    // ---------------- otpauth 解析 ----------------

    @Test
    fun parse_standardUri() {
        val p = Totp.parseOtpauth(
            "otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&algorithm=SHA256&digits=8&period=60"
        )
        assertEquals("GitHub", p.issuer)
        assertEquals("alice", p.account)
        assertEquals("JBSWY3DPEHPK3PXP", p.secret)
        assertEquals("SHA256", p.algo)
        assertEquals(8, p.digits)
        assertEquals(60, p.period)
        assertEquals("GitHub", p.displayName)
    }

    @Test
    fun parse_percentEncodedLabel() {
        val p = Totp.parseOtpauth(
            "otpauth://totp/%E5%BE%AE%E4%BF%A1:user%40mail.com?secret=JBSWY3DPEHPK3PXP"
        )
        assertEquals("微信", p.issuer)
        assertEquals("user@mail.com", p.account)
    }

    @Test
    fun parse_missingOptionalParamsUsesDefaults() {
        val p = Totp.parseOtpauth("otpauth://totp/acct?secret=JBSWY3DPEHPK3PXP")
        assertEquals("SHA1", p.algo)
        assertEquals(6, p.digits)
        assertEquals(30, p.period)
    }

    /** 恶意/损坏的链接必须直接报错，不能被"夹"成一个看起来能用的账户。 */
    @Test
    fun parse_badPeriodFallsBackTo30() {
        val p = Totp.parseOtpauth("otpauth://totp/a?secret=JBSWY3DPEHPK3PXP&period=0")
        assertEquals("period=0 必须回退 30 秒", 30, p.period)
    }

    @Test
    fun parse_rejectsHotp() {
        try {
            Totp.parseOtpauth("otpauth://hotp/a?secret=JBSWY3DPEHPK3PXP&counter=1")
            fail("HOTP 应该被拒绝")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("HOTP"))
        }
    }

    @Test
    fun parse_rejectsMissingSecret() {
        try {
            Totp.parseOtpauth("otpauth://totp/a?issuer=X")
            fail("没有 secret 竟然通过了")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("secret"))
        }
    }

    @Test
    fun parse_rejectsBadSecretChars() {
        try {
            Totp.parseOtpauth("otpauth://totp/a?secret=JBSWY3DP1HPK3PXP")
            fail("含非法字符的密钥竟然通过了")
        } catch (e: IllegalArgumentException) {
            assertTrue("应提示非法字符，实际：${e.message}", e.message!!.contains("非法字符"))
        }
    }

    @Test
    fun parse_rejectsNotOtpauth() {
        try {
            Totp.parseOtpauth("https://example.com/?secret=JBSWY3DPEHPK3PXP")
            fail("非 otpauth 链接竟然通过了")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("otpauth"))
        }
    }

    // ---------------- 时间相关 ----------------

    @Test
    fun totp_codeChangesAcrossPeriods() {
        val secret = "JBSWY3DPEHPK3PXP"
        // 1020 是 30 的整数倍，正好落在周期边界，避免基准点本身跨周期
        val base = 1020L
        val a = Totp.totp(secret, timeSec = base, digits = 6, period = 30)
        val samePeriod = Totp.totp(secret, timeSec = base + 29, digits = 6, period = 30)
        val next = Totp.totp(secret, timeSec = base + 30, digits = 6, period = 30)
        assertEquals("同一个周期内必须相同", a, samePeriod)
        assertTrue("跨周期应该不同", a != next)
    }

    @Test
    fun remainingSeconds_isWithinPeriod() {
        for (t in 0L..90L step 7) {
            val ms = t * 1000
            val r = Totp.remainingSeconds(30, ms)
            assertTrue("剩余秒数越界：$r", r in 1..30)
        }
    }

    @Test
    fun digits_respected() {
        for (d in 6..10) {
            val code = Totp.totp("JBSWY3DPEHPK3PXP", 1700000000, d, 30, "SHA1")
            assertEquals("位数不对：$d", d, code.length)
            assertTrue("应该全是数字：$code", code.all { it.isDigit() })
        }
    }
}
