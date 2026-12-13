package com.zhangyuanquan.safebox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {

    @Test
    fun entry_roundTripKeepsEverything() {
        val e = Entry(
            platform = "GitHub",
            account = "alice",
            password = "P@ss w0rd\n第二行",
            note = "备用邮箱是 QQ",
            secret = "JBSWY3DPEHPK3PXP",
            algo = "SHA256",
            digits = 8,
            period = 60
        )

        val back = Entry.fromJson(e.toJson())
        assertNotNull(back)
        back!!

        assertEquals("GitHub", back.platform)
        assertEquals("alice", back.account)
        assertEquals("P@ss w0rd\n第二行", back.password)
        assertEquals("备用邮箱是 QQ", back.note)
        assertEquals("JBSWY3DPEHPK3PXP", back.secret)
        assertEquals("SHA256", back.algo)
        assertEquals(8, back.digits)
        assertEquals(60, back.period)
        assertTrue(back.hasTotp)
    }

    /** 旧库（fmt 2，没有 TOTP 与附件字段）必须能读进来，缺的走默认值。 */
    @Test
    fun entry_readsLegacyJsonWithoutNewFields() {
        val legacy = """
            {"id":"old-1","platform":"淘宝","account":"abc","password":"123456",
             "url":"","notes":"","updatedAt":1700000000000}
        """.trimIndent()

        val e = Entry.fromJson(org.json.JSONObject(legacy))
        assertNotNull(e)
        e!!
        assertEquals("淘宝", e.platform)
        assertEquals("123456", e.password)
        assertEquals("", e.secret)
        assertTrue("老条目不该被误判为有 TOTP", !e.hasTotp)
        assertEquals(6, e.digits)
        assertEquals(30, e.period)
        assertEquals("SHA1", e.algo)
        assertEquals(1700000000000L, e.updatedAt)
    }

    /** 完全空的记录要被丢弃，不能变成空白卡片。 */
    @Test
    fun entry_dropsCompletelyEmpty() {
        assertNull(Entry.fromJson(org.json.JSONObject("{}")))
        assertNull(Entry.fromJson(org.json.JSONObject("""{"platform":"","account":""}""")))
    }

    /** 只有验证码、没有平台和账号的条目也要保留 —— 扫 TOTP 二维码时可能就是这样。 */
    @Test
    fun entry_keepsTotpOnlyEntry() {
        val o = org.json.JSONObject()
            .put("platform", "")
            .put("account", "")
            .put("secret", "JBSWY3DPEHPK3PXP")
        val e = Entry.fromJson(o)
        assertNotNull(e)
        assertTrue(e!!.hasTotp)
    }

    @Test
    fun vault_roundTrip() {
        val v = Vault(
            listOf(
                Entry(platform = "微信", account = "a", password = "1"),
                Entry(platform = "GitHub", account = "b", secret = "JBSWY3DPEHPK3PXP")
            )
        )
        val json = v.toJsonString()
        assertTrue(json.contains("\"fmt\":3"))

        val back = Vault.fromJsonString(json)
        assertEquals(2, back.entries.size)
        assertEquals(1, back.entries.count { it.hasTotp })
    }

    /** 合并去重的键：平台、账号、密钥都不区分大小写。 */
    @Test
    fun mergeKey_isCaseInsensitiveOnNames() {
        val a = Entry(platform = "GitHub", account = "Alice", secret = "ABC")
        val b = Entry(platform = "github ", account = "alice", secret = "ABC")
        val c = Entry(platform = "github", account = "alice", secret = "ABD")
        assertEquals(a.mergeKey, b.mergeKey)
        assertTrue(a.mergeKey != c.mergeKey)
        val lower = Entry(platform = "github", account = "alice", secret = "abc")
        assertEquals("密钥大小写不同也是同一条", a.mergeKey, lower.mergeKey)
    }

    /** 外部数据里的 TOTP 参数越界或算法不认识时，一律回退默认，不让坏参数进库。 */
    @Test
    fun entry_clampsBadTotpParams() {
        val o = org.json.JSONObject()
            .put("platform", "x")
            .put("secret", "JBSWY3DPEHPK3PXP")
            .put("algo", "md5")
            .put("digits", 99)
            .put("period", 0)
        val e = Entry.fromJson(o)!!
        assertEquals("SHA1", e.algo)
        assertEquals(6, e.digits)
        assertEquals(30, e.period)
    }
}
