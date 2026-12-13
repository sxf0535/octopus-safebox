package com.zhangyuanquan.safebox.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 一条账号记录。密码与两步验证共存于同一条 —— 现实中它们本来就是同一个账户的两半。
 * secret 为空表示这条没有 TOTP。
 */
data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val platform: String = "",
    val account: String = "",
    val password: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val secret: String = "",
    val algo: String = "SHA1",
    val digits: Int = 6,
    val period: Int = 30
) {
    val hasTotp: Boolean get() = secret.isNotBlank()

    /** 用于去重与合并的身份：同平台 + 同账号 + 同密钥视为同一条。密钥不区分大小写（base32 本来就不分）。 */
    val mergeKey: String
        get() = platform.trim().lowercase() + "|" + account.trim().lowercase() + "|" +
            secret.trim().uppercase()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("platform", platform)
        .put("account", account)
        .put("password", password)
        .put("note", note)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)
        .put("secret", secret)
        .put("algo", algo)
        .put("digits", digits)
        .put("period", period)

    companion object {
        fun fromJson(o: JSONObject): Entry? {
            val platform = o.optString("platform", "")
            val account = o.optString("account", "")
            val secret = o.optString("secret", "")
            if (platform.isBlank() && account.isBlank() && secret.isBlank()) return null

            val now = System.currentTimeMillis()
            return Entry(
                id = o.optString("id", UUID.randomUUID().toString()).ifBlank { UUID.randomUUID().toString() },
                platform = platform,
                account = account,
                password = o.optString("password", ""),
                note = o.optString("note", ""),
                createdAt = o.optLong("createdAt", 0L).takeIf { it > 0 } ?: now,
                updatedAt = o.optLong("updatedAt", 0L),
                secret = secret,
                // 外部数据里的算法、位数、周期一律过一遍范围：坏值回退默认，不让坏参数进库
                algo = Totp.normalizeAlgo(o.optString("algo", Totp.DEFAULT_ALGO)),
                digits = Totp.clampInt(o.optInt("digits", Totp.DEFAULT_DIGITS), Totp.DEFAULT_DIGITS, 6, 10),
                period = Totp.clampInt(o.optInt("period", Totp.DEFAULT_PERIOD), Totp.DEFAULT_PERIOD, 5, 300)
            )
        }
    }
}

/** 整个库。fmt 用于日后演进：读旧格式时缺字段走默认值，不破坏兼容。 */
data class Vault(val entries: List<Entry>) {

    fun sorted(): List<Entry> = entries.sortedWith(
        compareBy<Entry> { it.platform.lowercase() }
            .thenBy { it.account.lowercase() }
    )

    fun toJsonString(): String {
        val arr = JSONArray()
        for (e in sorted()) arr.put(e.toJson())
        return JSONObject().put("fmt", FMT).put("entries", arr).toString()
    }

    companion object {
        const val FMT = 3
        val EMPTY = Vault(emptyList())

        fun fromJsonString(raw: String): Vault {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("entries") ?: JSONArray()
            val out = ArrayList<Entry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                Entry.fromJson(o)?.let { out.add(it) }
            }
            return Vault(out)
        }
    }
}
