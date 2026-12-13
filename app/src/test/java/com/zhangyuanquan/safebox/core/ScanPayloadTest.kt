package com.zhangyuanquan.safebox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扫码结果的解释层。
 *
 * 相机本身没法在单测里跑，但「拿到一串字符串之后该怎么办」是纯逻辑，
 * 而且现实里出错更多是出在这一层：扫到网址、扫到别家的码、扫到裸密钥。
 */
class ScanPayloadTest {

    // 用 RFC 6238 附录里那条公开的 SHA1 密钥，避免自己编一个"看起来像"的
    private val rfcKey = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test
    fun parsesStandardOtpauth() {
        val p = ScanPayload.parse(
            "otpauth://totp/GitHub:demo@example.com?secret=$rfcKey&issuer=GitHub"
        )
        assertEquals("GitHub", p.issuer)
        assertEquals("demo@example.com", p.account)
        assertEquals(rfcKey, p.secret)
        assertEquals("SHA1", p.algo)
        assertEquals(6, p.digits)
        assertEquals(30, p.period)
    }

    @Test
    fun parsesEncodedIssuerAndParams() {
        val p = ScanPayload.parse(
            "otpauth://totp/%E6%8B%9B%E5%95%86%E9%93%B6%E8%A1%8C:6225%40cmb?" +
                "secret=$rfcKey&issuer=%E6%8B%9B%E5%95%86%E9%93%B6%E8%A1%8C&algorithm=SHA256&digits=8&period=60"
        )
        assertEquals("招商银行", p.issuer)
        assertEquals("6225@cmb", p.account)
        assertEquals("SHA256", p.algo)
        assertEquals(8, p.digits)
        assertEquals(60, p.period)
    }

    @Test
    fun badParametersFallBackToDefaultNotClamp() {
        // period=0 必须回退 30，绝不能夹到 5 —— 那会变成每 5 秒换一次码，永远对不上
        val p = ScanPayload.parse("otpauth://totp/A?secret=$rfcKey&period=0&digits=0")
        assertEquals(30, p.period)
        assertEquals(6, p.digits)
    }

    @Test
    fun acceptsBareBase32Secret() {
        val p = ScanPayload.parse(rfcKey)
        assertEquals("", p.issuer)
        assertEquals("", p.account)
        assertEquals(rfcKey, p.secret)
        assertEquals(30, p.period)
    }

    @Test
    fun bareSecretToleratesSpacesAndDashesAndLowercase() {
        val messy = "gezd gnbv-gy3t qojq gezd gnbv gy3t qojq"
        val p = ScanPayload.parse(messy)
        assertEquals(rfcKey, p.secret)
    }

    @Test
    fun rejectsWebsiteQr() {
        val url = "https://example.com/login?redirect=home"
        assertFalse(ScanPayload.looksLikeOtp(url))
        assertThrows(IllegalArgumentException::class.java) { ScanPayload.parse(url) }
    }

    @Test
    fun rejectsTooShortSecret() {
        // 15 位以内基本是随手扫到的东西，不该被当成密钥
        assertFalse(ScanPayload.looksLikeOtp("JBSWY3DPEHPK3PX"))
        assertThrows(IllegalArgumentException::class.java) { ScanPayload.parse("JBSWY3DPEHPK3PX") }
    }

    @Test
    fun base32CharsetExcludes0189() {
        // base32 字母表里没有 0/1/8/9，含这些字符的绝不是合法密钥
        assertFalse(ScanPayload.looksLikeOtp("JBSWY3DPEHPK3PX1"))
        assertFalse(ScanPayload.looksLikeOtp("1234567890123456"))
    }

    @Test
    fun otpauthWithoutSecretIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ScanPayload.parse("otpauth://totp/GitHub:alice?issuer=GitHub")
        }
    }

    @Test
    fun hotpIsRejectedWithClearMessage() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            ScanPayload.parse("otpauth://hotp/A?secret=$rfcKey&counter=1")
        }
        assertTrue(e.message!!.contains("HOTP"))
    }

    @Test
    fun emptyPayloadRejected() {
        assertThrows(IllegalArgumentException::class.java) { ScanPayload.parse("   ") }
    }

    @Test
    fun parsedSecretActuallyProducesKnownRfcCode() {
        // 端到端：扫到的字符串 → 解析 → 算码，必须等于 RFC 6238 在 T=59 的官方值
        val p = ScanPayload.parse("otpauth://totp/RFC:test?secret=$rfcKey&issuer=RFC")
        val code = Totp.totp(p.secret, timeSec = 59, digits = 8, period = 30, algo = "SHA1")
        assertEquals("94287082", code)
    }
}
