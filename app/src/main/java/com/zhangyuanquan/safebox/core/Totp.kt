package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

import java.io.ByteArrayOutputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * TOTP / HOTP。只做纯计算，不碰界面和存储，方便用官方向量验证。
 *
 * 官方标准：
 *  - RFC 4226（HOTP：counter 型）
 *  - RFC 6238（TOTP：时间型，本项目只支持这个）
 *
 * 三个最容易写错的点，这里都单独注释了：
 *  1. 动态截断的偏移取的是**最后一个字节的低 4 位**
 *  2. 计数器是**8 字节大端**
 *  3. 取模后要**左侧补零**到指定位数
 */
object Totp {

    const val DEFAULT_DIGITS = 6
    const val DEFAULT_PERIOD = 30
    const val DEFAULT_ALGO = "SHA1"

    private const val B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** digits 只允许 6~10。10 位时 10^10 超出 Int 范围，所以用 Long。 */
    private val POW10 = longArrayOf(
        1L,
        10L,
        100L,
        1_000L,
        10_000L,
        100_000L,
        1_000_000L,
        10_000_000L,
        100_000_000L,
        1_000_000_000L,
        10_000_000_000L
    )

    val ALGOS = listOf("SHA1", "SHA256", "SHA512")
    val DIGITS_OPTIONS = listOf(6, 7, 8)
    val PERIOD_OPTIONS = listOf(30, 60)

    // ---------------- base32 ----------------

    /**
     * Base32 解码（RFC 4648，不带填充也能解）。
     * 允许输入里带空格、连字符、换行 —— 用户从网页复制密钥时经常带这些。
     */
    fun base32Decode(input: String): ByteArray {
        val clean = input
            .uppercase()
            .replace(" ", "")
            .replace("-", "")
            .replace("\n", "")
            .replace("\r", "")
            .replace("\t", "")
            .trimEnd('=')

        require(clean.isNotEmpty()) { L.t("totp.0") }

        var buffer = 0
        var bits = 0
        val out = ByteArrayOutputStream(clean.length * 5 / 8 + 1)

        for (ch in clean) {
            val v = B32.indexOf(ch)
            require(v >= 0) { L.f("totp.1", ch) }
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    // ---------------- HOTP / TOTP ----------------

    fun hotp(
        key: ByteArray,
        counter: Long,
        digits: Int = DEFAULT_DIGITS,
        algo: String = DEFAULT_ALGO
    ): String {
        require(key.isNotEmpty()) { L.t("totp.2") }
        require(digits in 6..10) { L.t("totp.3") }

        val macName = macName(algo)
        val mac = Mac.getInstance(macName)
        mac.init(SecretKeySpec(key, macName))

        // 8 字节大端计数器
        val msg = ByteArray(8)
        var c = counter
        for (i in 7 downTo 0) {
            msg[i] = (c and 0xFF).toByte()
            c = c ushr 8
        }

        val sig = mac.doFinal(msg)

        // 动态截断：偏移 = 最后一字节的低 4 位
        val off = sig[sig.size - 1].toInt() and 0x0F
        val bin = ((sig[off].toInt() and 0x7F) shl 24) or
            ((sig[off + 1].toInt() and 0xFF) shl 16) or
            ((sig[off + 2].toInt() and 0xFF) shl 8) or
            (sig[off + 3].toInt() and 0xFF)

        val mod = POW10[digits]
        return (bin.toLong() % mod).toString().padStart(digits, '0')
    }

    /** 按秒级时间戳算验证码。timeSec 默认取当前时间。 */
    fun totp(
        secretB32: String,
        timeSec: Long = System.currentTimeMillis() / 1000,
        digits: Int = DEFAULT_DIGITS,
        period: Int = DEFAULT_PERIOD,
        algo: String = DEFAULT_ALGO
    ): String {
        val p = if (period > 0) period else DEFAULT_PERIOD
        val key = base32Decode(secretB32)
        return hotp(key, timeSec / p, digits, algo)
    }

    /** 当前这个验证码还剩多少秒。用于倒计时环。 */
    fun remainingSeconds(
        period: Int = DEFAULT_PERIOD,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val p = if (period > 0) period else DEFAULT_PERIOD
        // 用 Long：秒级时间戳到 2038 年会超出 Int
        val sec = nowMs / 1000L
        return p - (sec % p).toInt()
    }

    private fun macName(algo: String): String = when (algo.uppercase().replace("-", "")) {
        "SHA1" -> "HmacSHA1"
        "SHA256" -> "HmacSHA256"
        "SHA512" -> "HmacSHA512"
        else -> throw IllegalArgumentException(L.f("totp.4", algo))
    }

    fun normalizeAlgo(raw: String?): String {
        val a = (raw ?: DEFAULT_ALGO).uppercase().replace("-", "")
        return if (a in ALGOS) a else DEFAULT_ALGO
    }

    // ---------------- otpauth 解析 ----------------

    data class Parsed(
        val issuer: String,
        val account: String,
        val secret: String,
        val algo: String,
        val digits: Int,
        val period: Int
    ) {
        /** 列表里显示的名字：优先用 issuer，没有就退回账号。 */
        val displayName: String get() = issuer.ifBlank { account.ifBlank { L.t("totp.5") } }
    }

    /**
     * 外部来源的整数参数：**非法或越界一律回退默认值，不做静默夹取**。
     *
     * 这条不能改。旧版曾经把 period=0 "夹" 成 5 秒，结果二维码里写 period=0 就会
     * 变成每 5 秒换一次码 —— 看起来能用，实际永远对不上，比直接报错难查得多。
     */
    fun clampInt(value: Int?, fallback: Int, min: Int, max: Int): Int {
        if (value == null) return fallback
        if (value < min || value > max) return fallback
        return value
    }

    /**
     * 解析 otpauth://totp/... 链接。
     * 遇到不合法输入直接抛异常，不返回"半个账户"。
     */
    fun parseOtpauth(uri: String): Parsed {
        val s = uri.trim()
        require(s.startsWith("otpauth://", ignoreCase = true)) { L.t("totp.6") }

        val rest = s.substring("otpauth://".length)
        val type = rest.substringBefore('/', "")
        require(type.equals("totp", ignoreCase = true)) {
            if (type.equals("hotp", ignoreCase = true)) {
                L.t("totp.7")
            } else {
                L.f("totp.8", type)
            }
        }

        val afterType = rest.substringAfter('/', "")
        val labelPart = afterType.substringBefore('?')
        val queryPart = afterType.substringAfter('?', "")

        val params = HashMap<String, String>()
        if (queryPart.isNotBlank()) {
            for (pair in queryPart.split('&')) {
                if (pair.isBlank()) continue
                val k = pair.substringBefore('=')
                val v = pair.substringAfter('=', "")
                params[decode(k).lowercase()] = decode(v)
            }
        }

        val secret = (params["secret"] ?: "").replace(" ", "").replace("-", "")
        require(secret.isNotEmpty()) { L.t("totp.9") }

        val algo = normalizeAlgo(params["algorithm"])
        val digits = clampInt(params["digits"]?.toIntOrNull(), DEFAULT_DIGITS, 6, 10)
        val period = clampInt(params["period"]?.toIntOrNull(), DEFAULT_PERIOD, 5, 300)

        val issuerParam = (params["issuer"] ?: "").trim()
        val label = decodePath(labelPart)
        val parts = label.split(":", limit = 2)
        val labelIssuer = if (parts.size > 1) parts[0].trim() else ""
        val account = if (parts.size > 1) parts[1].trim() else label.trim()

        // 提前校验密钥，坏密钥不要进库
        base32Decode(secret)

        return Parsed(
            issuer = issuerParam.ifBlank { labelIssuer }.ifBlank { account },
            account = account,
            secret = secret,
            algo = algo,
            digits = digits,
            period = period
        )
    }

    private fun decode(s: String): String = try {
        java.net.URLDecoder.decode(s, "UTF-8")
    } catch (t: Throwable) {
        s
    }

    /** 路径段里的 '+' 是字面量（user+tag@x.com），不能像查询串那样解成空格。 */
    private fun decodePath(s: String): String = decode(s.replace("+", "%2B"))
}
