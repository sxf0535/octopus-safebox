package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

/**
 * 扫码 / 粘贴得到的原始文本 → 一条两步验证账户。
 *
 * 独立成纯函数放在 core 里，是为了能用真实样本做单元测试：
 * 扫码这条路最容易出问题的地方不是相机，而是"拿到的字符串到底该怎么解释"。
 */
object ScanPayload {

    /**
     * 扫到的东西是不是验证器码。
     *
     * 先认 otpauth 协议头；再容忍「只编码一串 base32 密钥」的码
     * —— 少数自建服务（以及一些老教程）会给这种裸密钥二维码。
     */
    fun looksLikeOtp(raw: String): Boolean {
        val s = raw.trim()
        if (s.startsWith(OTPAUTH, ignoreCase = true)) return true
        val key = normalizeKey(s)
        if (key.length < MIN_KEY || key.length > MAX_KEY) return false
        return key.all { it in BASE32_CHARS }
    }

    /**
     * 解析。
     *
     * otpauth 走标准解析（含参数校验、HOTP 明确拒绝）；
     * 裸 base32 返回一个「没有名字的账户」，让用户在编辑页自己补平台名
     * —— 比直接拒绝、让他手抄 32 位密钥合理。
     *
     * 任何不合法输入都抛异常，绝不返回"半个账户"。
     */
    fun parse(raw: String): Totp.Parsed {
        val s = raw.trim()
        if (s.isEmpty()) throw IllegalArgumentException(L.t("scanpayload.0"))

        if (s.startsWith(OTPAUTH, ignoreCase = true)) return Totp.parseOtpauth(s)

        val key = normalizeKey(s)
        if (key.length < MIN_KEY) throw IllegalArgumentException(L.t("scanpayload.1"))
        Totp.base32Decode(key) // 非法字符在这里抛，不让坏密钥进库

        return Totp.Parsed(
            issuer = "",
            account = "",
            secret = key,
            algo = Totp.DEFAULT_ALGO,
            digits = Totp.DEFAULT_DIGITS,
            period = Totp.DEFAULT_PERIOD
        )
    }

    private fun normalizeKey(s: String): String =
        s.uppercase().replace(" ", "").replace("-", "").replace("\n", "").replace("\r", "")

    private const val OTPAUTH = "otpauth://"

    /** 最短 16 位 ≈ 10 字节，比这个更短基本不可能是真密钥，多是随手扫到的网址。 */
    private const val MIN_KEY = 16
    private const val MAX_KEY = 128

    private val BASE32_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toSet()
}
