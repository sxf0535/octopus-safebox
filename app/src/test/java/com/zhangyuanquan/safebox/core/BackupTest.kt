package com.zhangyuanquan.safebox.core

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 备份的导出、导入、合并。
 *
 * 重点不在「自己导出再自己导入」——那条路太容易自己证明自己。
 * 真正的验证对象是**三种旧格式**：测试里按旧版源码逐字节复刻了它们的
 * KDF 参数、密文封装顺序、字段名，再喂给导入器。
 * 如果这些样本能进得来，说明迁移这条路是通的。
 */
class BackupTest {

    private fun e(
        platform: String,
        account: String = "",
        password: String = "",
        note: String = "",
        secret: String = "",
        algo: String = "SHA1",
        digits: Int = 6,
        period: Int = 30,
        updatedAt: Long = 1_700_000_000_000
    ) = Entry(
        platform = platform, account = account, password = password,
        note = note, secret = secret, algo = algo, digits = digits, period = period,
        createdAt = updatedAt, updatedAt = updatedAt
    )

    // ================= 本应用往返 =================

    @Test
    fun exportThenImportKeepsEverything() {
        val origin = listOf(
            e("GitHub", "demo@example.com", "p@ss word!", "工作号",
                secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", algo = "SHA256", digits = 8, period = 60),
            e("招商银行", "6225", "bank-pwd")
        )
        val text = Backup.export(origin, "backup-pass-123")
        assertTrue("必须带前缀", text.startsWith(Backup.PREFIX))

        val got = Backup.parse(text, "backup-pass-123")
        assertEquals(2, got.entries.size)
        val gh = got.entries.first { it.platform == "GitHub" }
        assertEquals("demo@example.com", gh.account)
        assertEquals("p@ss word!", gh.password)
        assertEquals("工作号", gh.note)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", gh.secret)
        assertEquals("SHA256", gh.algo)
        assertEquals(8, gh.digits)
        assertEquals(60, gh.period)
    }

    @Test
    fun wrongPasswordIsRejected() {
        val text = Backup.export(listOf(e("A", "b", "c")), "backup-pass-123")
        val ex = assertThrows(IllegalArgumentException::class.java) {
            Backup.parse(text, "backup-pass-999")
        }
        assertTrue(ex.message!!.contains("密码"))
    }

    @Test
    fun tamperedBackupIsRejected() {
        val text = Backup.export(listOf(e("A", "b", "c")), "backup-pass-123")
        // 改掉密文中的一位（末尾补位字符不算有效数据，改中间）
        val body = text.substring(Backup.PREFIX.length)
        val arr = body.toCharArray()
        val mid = arr.size / 2
        arr[mid] = if (arr[mid] == 'A') 'B' else 'A'
        val broken = Backup.PREFIX + String(arr)
        assertThrows(IllegalArgumentException::class.java) {
            Backup.parse(broken, "backup-pass-123")
        }
    }

    @Test
    fun exportContainsNoPlaintext() {
        val text = Backup.export(
            listOf(e("SecretPlatformName", "user@mail.com", "MyPlainPassword")),
            "backup-pass-123"
        )
        assertTrue("平台名不能明文出现", !text.contains("SecretPlatformName"))
        assertTrue("账号不能明文出现", !text.contains("user@mail.com"))
        assertTrue("密码不能明文出现", !text.contains("MyPlainPassword"))
    }

    @Test
    fun shortPasswordRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            Backup.export(listOf(e("A")), "1234567")
        }
    }

    @Test
    fun unknownFormatRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            Backup.parse("这就是一段随手粘的文字", "backup-pass-123")
        }
    }

    // ================= 旧格式：身份验证器 OTPCHEST1 =================

    /**
     * 按 www/crypto.js 原样复刻：
     *   deriveKek = PBKDF2-SHA256(310000, 256bit)
     *   aesEncrypt = iv(12) || ct+tag     ← 刚好就是 Java Cipher 的原生布局
     *   envelope   = base64(JSON{v,iter,salt,data})，前面加 "OTPCHEST1."
     *   payload    = JSON{v,at,accounts:[{id,name,account,secret,digits,period,algo}]}
     */
    private fun makeOtpChest(password: String, accountsJson: String): String {
        val salt = Crypto.random(16)
        val spec = PBEKeySpec(password.toCharArray(), salt, 310_000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
        spec.clearPassword()

        val payload = """{"v":1,"at":"2026-12-13T00:00:00.000Z","accounts":$accountsJson}"""
        val ct = Crypto.encrypt(key, payload.toByteArray(Charsets.UTF_8))
        val env = JSONObject()
            .put("v", 1)
            .put("iter", 310_000)
            .put("salt", b64(salt))
            .put("data", b64(ct))
        return "OTPCHEST1." + b64(env.toString().toByteArray(Charsets.UTF_8))
    }

    @Test
    fun importsOtpChestBackup() {
        val accounts = """
            [{"id":"a1","name":"GitHub","account":"alice","secret":"GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
              "digits":6,"period":30,"algo":"SHA1"},
             {"id":"a2","name":"微软","account":"demo@outlook.com","secret":"JBSWY3DPEHPK3PXP",
              "digits":8,"period":60,"algo":"SHA256"}]
        """.trimIndent()
        val text = makeOtpChest("old-master-123", accounts)

        val got = Backup.parse(text, "old-master-123")
        assertEquals("身份验证器备份", got.kind)
        assertEquals(2, got.entries.size)

        val gh = got.entries.first { it.platform == "GitHub" }
        assertEquals("alice", gh.account)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", gh.secret)
        assertEquals("SHA1", gh.algo)

        val ms = got.entries.first { it.platform == "微软" }
        assertEquals("demo@outlook.com", ms.account)
        assertEquals(8, ms.digits)
        assertEquals(60, ms.period)
        assertEquals("SHA256", ms.algo)
    }

    @Test
    fun otpChestWrongPasswordRejected() {
        val text = makeOtpChest("old-master-123", """[{"name":"A","account":"b","secret":"JBSWY3DPEHPK3PXP"}]""")
        assertThrows(IllegalArgumentException::class.java) {
            Backup.parse(text, "wrong-pass-999")
        }
    }

    // ================= 旧格式：Flutter 密码保险库 =================

    /** 把 Java 的 iv‖ct‖tag 转成旧版的 nonce‖mac‖ct。 */
    private fun legacyPack(java: ByteArray): ByteArray {
        val iv = java.copyOfRange(0, 12)
        val tag = java.copyOfRange(java.size - 16, java.size)
        val ct = java.copyOfRange(12, java.size - 16)
        return iv + tag + ct
    }

    /** 旧版 encryptString 的产物：JSON{v,nonce,cipher,mac}。 */
    private fun flutterEncryptString(key: ByteArray, text: String): String {
        val packed = Crypto.encrypt(key, text.toByteArray(Charsets.UTF_8))
        val nonce = packed.copyOfRange(0, 12)
        val tag = packed.copyOfRange(packed.size - 16, packed.size)
        val cipher = packed.copyOfRange(12, packed.size - 16)
        return JSONObject()
            .put("v", 1)
            .put("nonce", b64(nonce))
            .put("cipher", b64(cipher))
            .put("mac", b64(tag))
            .toString()
    }

    private class FlutterKeys(val salt: ByteArray, val mk: ByteArray, val dek: ByteArray)

    private fun flutterKeys(password: String): FlutterKeys {
        val salt = Crypto.random(16)
        val mk = Crypto.argon2id(
            password.toByteArray(Charsets.UTF_8), salt, KdfParams.LEGACY_FLUTTER
        )
        return FlutterKeys(salt, mk, Crypto.random(32))
    }

    private fun flutterVerify(k: FlutterKeys): String =
        flutterEncryptString(k.mk, "qwenwork-password-vault-verify")

    private fun flutterWrapped(k: FlutterKeys): String =
        b64(legacyPack(Crypto.encrypt(k.mk, k.dek)))

    private fun makeFlutterV3(password: String, entriesJson: String): String {
        val k = flutterKeys(password)
        val pkg = """{"format":"pwm-backup-v3","entries":$entriesJson,"attachments":{}}"""
        val data = b64(legacyPack(Crypto.encrypt(k.dek, pkg.toByteArray(Charsets.UTF_8))))
        return JSONObject()
            .put("format", "pwm-backup-v3")
            .put("salt", b64(k.salt))
            .put("wrappedDek", flutterWrapped(k))
            .put("verifyToken", flutterVerify(k))
            .put("data", data)
            .toString()
    }

    private fun makeFlutterV2(password: String, entriesJson: String): String {
        val k = flutterKeys(password)
        val pkg = """{"entries":$entriesJson,"attachments":{}}"""
        // v2 直接用 MK 解数据，没有 DEK 这一层
        val data = b64(legacyPack(Crypto.encrypt(k.mk, pkg.toByteArray(Charsets.UTF_8))))
        return JSONObject()
            .put("format", "pwm-backup-v2")
            .put("salt", b64(k.salt))
            .put("data", data)
            .toString()
    }

    private fun makeQwenwork(password: String, entriesJson: String): String {
        val k = flutterKeys(password)
        val vault = b64(legacyPack(Crypto.encrypt(k.dek, entriesJson.toByteArray(Charsets.UTF_8))))
        return JSONObject()
            .put("format", "qwenwork-pwm-backup")
            .put("salt", b64(k.salt))
            .put("wrappedDek", flutterWrapped(k))
            .put("verifyToken", flutterVerify(k))
            .put("vault", vault)
            .put("attachments", JSONObject())
            .toString()
    }

    private val flutterEntries = """
        [{"id":"p1","title":"微信","username":"13800000000","password":"wx-pass",
          "url":"","notes":"常用","createdAt":1700000000000,"updatedAt":1700000005000,"attachments":[]},
         {"id":"p2","title":"淘宝","username":"taobao_user","password":"tb-pass",
          "url":"https://taobao.com","notes":"","createdAt":1700000000000,"updatedAt":1700000004000,
          "attachments":["p2_1700000000000_身份证.jpg"]}]
    """.trimIndent()

    @Test
    fun importsFlutterV3() {
        val text = makeFlutterV3("old-master-123", flutterEntries)
        val got = Backup.parse(text, "old-master-123")

        assertEquals("密码保险库备份 v3", got.kind)
        assertEquals(2, got.entries.size)

        val wx = got.entries.first { it.platform == "微信" }
        assertEquals("13800000000", wx.account)   // username → account
        assertEquals("wx-pass", wx.password)
        assertEquals("常用", wx.note)             // notes → note
        assertEquals(1_700_000_005_000L, wx.updatedAt)

        val tb = got.entries.first { it.platform == "淘宝" }
        assertEquals("taobao_user", tb.account)
    }

    @Test
    fun importsFlutterV2() {
        val text = makeFlutterV2("old-master-123", flutterEntries)
        val got = Backup.parse(text, "old-master-123")
        assertEquals("密码保险库备份 v2", got.kind)
        assertEquals(2, got.entries.size)
        assertEquals("taobao_user", got.entries.first { it.platform == "淘宝" }.account)
    }

    @Test
    fun importsQwenworkBackup() {
        val arr = """
            [{"id":"q1","title":"邮箱","username":"me@mail.com","password":"mail-pass",
              "url":"","notes":"","createdAt":1700000000000,"updatedAt":1700000001000,"attachments":[]}]
        """.trimIndent()
        val text = makeQwenwork("old-master-123", arr)
        val got = Backup.parse(text, "old-master-123")
        assertEquals("密码保险库备份（早期）", got.kind)
        assertEquals(1, got.entries.size)
        assertEquals("邮箱", got.entries[0].platform)
        assertEquals("mail-pass", got.entries[0].password)
    }

    @Test
    fun flutterWrongPasswordRejected() {
        val text = makeFlutterV3("old-master-123", flutterEntries)
        assertThrows(IllegalArgumentException::class.java) {
            Backup.parse(text, "wrong-master-999")
        }
    }

    @Test
    fun flutterUnknownFormatRejected() {
        val bogus = """{"format":"pwm-backup-v9","salt":"AAAA"}"""
        val ex = assertThrows(IllegalArgumentException::class.java) {
            Backup.parse(bogus, "anything-123")
        }
        assertTrue(ex.message!!.contains("pwm-backup-v9"))
    }

    // ================= 合并 =================

    @Test
    fun planAddsEverythingIntoEmptyVault() {
        val incoming = listOf(e("GitHub", "a"), e("微信", "b"))
        val p = Backup.plan(emptyList(), incoming)
        assertEquals(2, p.add.size)
        assertEquals(0, p.update.size)
        assertEquals(0, p.unchanged)
    }

    @Test
    fun planSkipsIdenticalEntry() {
        val cur = listOf(e("GitHub", "a", "pwd", updatedAt = 1_700_000_000_000))
        val inc = listOf(e("GitHub", "a", "pwd", updatedAt = 1_700_000_000_000))
        val p = Backup.plan(cur, inc)
        assertEquals(0, p.add.size)
        assertEquals(0, p.update.size)
        assertEquals(1, p.unchanged)
    }

    @Test
    fun planUpdatesWhenIncomingIsNewer() {
        val cur = listOf(e("GitHub", "a", "old-pwd", updatedAt = 1_700_000_000_000))
        val inc = listOf(e("GitHub", "a", "new-pwd", updatedAt = 1_700_000_009_000))
        val p = Backup.plan(cur, inc)
        assertEquals(0, p.add.size)
        assertEquals(1, p.update.size)
        assertEquals("new-pwd", p.update[0].password)
    }

    @Test
    fun planKeepsCurrentWhenCurrentIsNewer() {
        val cur = listOf(e("GitHub", "a", "newer", updatedAt = 1_700_000_009_000))
        val inc = listOf(e("GitHub", "a", "older", updatedAt = 1_700_000_000_000))
        val p = Backup.plan(cur, inc)
        assertEquals(0, p.add.size)
        assertEquals(0, p.update.size)
        assertEquals(1, p.unchanged)
    }

    @Test
    fun planMergesTwoHalvesOfSameAccount() {
        // 旧 App 里只存了密码，新 App 里补了 TOTP —— 必须合成一条，不是两条
        val cur = listOf(e("GitHub", "alice", "pwd-only", updatedAt = 1_700_000_005_000))
        val inc = listOf(
            e("GitHub", "alice", "", secret = "JBSWY3DPEHPK3PXP", algo = "SHA1",
                digits = 6, period = 30, updatedAt = 1_700_000_001_000)
        )
        val p = Backup.plan(cur, inc)
        assertEquals("不能新增一条", 0, p.add.size)
        assertEquals(1, p.update.size)
        assertEquals("JBSWY3DPEHPK3PXP", p.update[0].secret)
        assertEquals("pwd-only", p.update[0].password)
    }

    @Test
    fun halfMergeTakesNewerPasswordWhenBothHaveOne() {
        // 旧手机上改了密码再导出：本地密码非空也不能把导入的新密码静默丢掉
        val cur = listOf(e("GitHub", "alice", "old-pwd", secret = "JBSWY3DPEHPK3PXP", updatedAt = 1_700_000_001_000))
        val inc = listOf(e("GitHub", "alice", "new-pwd", updatedAt = 1_700_000_009_000))
        val p = Backup.plan(cur, inc)
        assertEquals(0, p.add.size)
        assertEquals(1, p.update.size)
        assertEquals("new-pwd", p.update[0].password)
        assertEquals("JBSWY3DPEHPK3PXP", p.update[0].secret)
    }

    @Test
    fun halfMergeKeepsNewerLocalPassword() {
        // 反方向：本地才是改过密码的一方，导入的旧密码不能覆盖回来
        val cur = listOf(e("GitHub", "alice", "new-pwd", secret = "JBSWY3DPEHPK3PXP", updatedAt = 1_700_000_009_000))
        val inc = listOf(e("GitHub", "alice", "old-pwd", updatedAt = 1_700_000_001_000))
        val p = Backup.plan(cur, inc)
        assertEquals(1, p.update.size)
        assertEquals("new-pwd", p.update[0].password)
    }

    @Test
    fun planDoesNotMergeDifferentAccountsOnSamePlatform() {
        val cur = listOf(e("GitHub", "a@x.com", "pwd-a"))
        val inc = listOf(e("GitHub", "b@x.com", "pwd-b"))
        val p = Backup.plan(cur, inc)
        assertEquals("不同账号不能合并", 1, p.add.size)
        assertEquals(0, p.update.size)
    }

    @Test
    fun planNeverLosesDataOnFullFlow() {
        // 完整走一遍：新机先录一条 → 导入旧备份 → 两条都在
        val current = listOf(e("新加的", "me", "pwd-new", updatedAt = 1_800_000_000_000))
        val text = Backup.export(
            listOf(e("旧账户", "old", "pwd-old"), e("旧账户2", "old2", "pwd-old2")),
            "backup-pass-123"
        )
        val incoming = Backup.parse(text, "backup-pass-123").entries
        val p = Backup.plan(current, incoming)

        assertEquals(2, p.add.size)
        val merged = current + p.add
        assertEquals(3, merged.size)
        assertTrue("新录的必须还在", merged.any { it.platform == "新加的" })
    }

    @Test
    fun planIsDeterministicAndDoesNotMutateInput() {
        val cur = listOf(e("A", "b"))
        val inc = listOf(e("A", "b", "newer", updatedAt = 1_900_000_000_000))
        val before = cur[0]
        Backup.plan(cur, inc)
        assertEquals("plan 不能改输入", before, cur[0])
    }

    // ================= 跨运行时验证 =================

    /**
     * 这份样本是 `tools/make-otpchest-sample.js` 用 Node 的 WebCrypto 生成的，
     * 生成逻辑逐行照抄身份验证器的 `www/crypto.js`（PBKDF2-SHA256 310k + AES-GCM，
     * 密文布局 iv‖ct+tag，envelope 为 base64(JSON{v,iter,salt,data})）。
     *
     * 它比在本文件里手工拼样本强得多：Kotlin 自己算、自己解，等于自己证明自己。
     * 换成另一套运行时生成，才算真的验证了「旧 App 导出的备份能被新 App 读进来」。
     */
    @Test
    fun importsOtpChestSampleProducedByWebCrypto() {
        val raw = javaClass.classLoader!!
            .getResourceAsStream("otpchest-sample.txt")!!
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
            .trim()

        assertTrue("样本必须是身份验证器格式", raw.startsWith("OTPCHEST1."))

        val got = Backup.parse(raw, "sample-pass-123")
        assertEquals("身份验证器备份", got.kind)
        assertEquals(2, got.entries.size)

        val gh = got.entries.first { it.platform == "GitHub" }
        assertEquals("demo@example.com", gh.account)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", gh.secret)
        assertEquals(6, gh.digits)
        assertEquals(30, gh.period)
        assertEquals("SHA1", gh.algo)

        val cmb = got.entries.first { it.platform == "招商银行" }
        assertEquals("6225880000000000", cmb.account)
        assertEquals(8, cmb.digits)
        assertEquals(60, cmb.period)
        assertEquals("SHA256", cmb.algo)

        // 端到端：这份密钥算出来的码必须等于 RFC 6238 在 T=59 的官方值
        val code = Totp.totp(gh.secret, timeSec = 59, digits = 8, period = 30, algo = "SHA1")
        assertEquals("94287082", code)
    }

    // ================= 工具 =================

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

    @Test
    fun differentExportsNeverShareCiphertext() {
        // 同样的数据导出两次，salt 与 IV 都必须是新的，否则两次备份会撞在一起
        val entries = listOf(e("A", "b", "c"))
        val a = Backup.export(entries, "backup-pass-123")
        val b = Backup.export(entries, "backup-pass-123")
        assertNotEquals(a, b)
    }

    // ================= 附件已经下线 =================

    /** 按本应用的信封格式把一段明文 payload 包成备份文本（手工拼，用来看清结构）。 */
    private fun makeOwnBackup(password: String, payload: JSONObject): String {
        val salt = Crypto.random(32)
        val key = Crypto.argon2id(password.toByteArray(Charsets.UTF_8), salt)
        val ct = Crypto.encrypt(key, payload.toString().toByteArray(Charsets.UTF_8))
        val env = JSONObject()
            .put("v", 1)
            .put("kdf", JSONObject().put("memKib", 65536).put("iterations", 3).put("parallelism", 2))
            .put("salt", b64(salt))
            .put("data", b64(ct))
        return Backup.PREFIX + b64(env.toString().toByteArray(Charsets.UTF_8))
    }

    /** 把备份文本解回明文 payload。 */
    private fun readOwnPayload(text: String, password: String): JSONObject {
        val env = JSONObject(String(Base64.getMimeDecoder().decode(text.substring(Backup.PREFIX.length))))
        val salt = Base64.getMimeDecoder().decode(env.getString("salt"))
        val key = Crypto.argon2id(password.toByteArray(Charsets.UTF_8), salt)
        val clear = Crypto.decrypt(key, Base64.getMimeDecoder().decode(env.getString("data")))
        return JSONObject(String(clear, Charsets.UTF_8))
    }

    @Test
    fun newBackupHasNoAttachmentFields() {
        val text = Backup.export(listOf(e("GitHub", "alice", "pwd")), "backup-pass-123")
        val payload = readOwnPayload(text, "backup-pass-123")
        assertTrue("新备份不该再带附件表", !payload.has("attachments"))
        assertTrue("也不该带附件标记", !payload.has("attachmentsIncluded"))
        assertEquals(1, payload.getJSONArray("entries").length())
    }

    @Test
    fun oldBackupWithAttachmentsStillImports() = runBlocking {
        // 旧版本导出的备份：条目挂着附件、带着附件表和「带图」标记
        val payload = JSONObject()
            .put("v", 1)
            .put("createdAt", 1_700_000_000_000)
            .put("entries", JSONArray().put(
                JSONObject()
                    .put("id", "old-1")
                    .put("platform", "旧平台")
                    .put("account", "old")
                    .put("password", "old-pwd")
                    .put("attachments", JSONArray().put(
                        JSONObject().put("file", "a_1_id.jpg").put("name", "id.jpg").put("size", 3)
                    ))
            ))
            .put("attachments", JSONObject().put("a_1_id.jpg", b64(byteArrayOf(1, 2, 3))))
            .put("attachmentsIncluded", true)
        val text = makeOwnBackup("backup-pass-123", payload)

        val content = Backup.parse(text, "backup-pass-123")
        assertEquals("章鱼安全箱备份", content.kind)
        assertEquals(1, content.entries.size)
        assertEquals("old-pwd", content.entries[0].password)

        // 走完整流程：合并 → 写盘 → 重新解锁读回，附件字段不留任何痕迹
        val plan = Backup.plan(emptyList(), content.entries)
        val root = Files.createTempDirectory("safebox-import").toFile()
        try {
            val vm = VaultManager(root)
            vm.init()
            vm.create("master-pass-123").getOrThrow()
            vm.applyImport(plan.result).getOrThrow()

            val again = VaultManager(root)
            again.init()
            again.unlock("master-pass-123").getOrThrow()
            assertEquals(1, again.entries.value.size)
            assertEquals("旧平台", again.entries.value[0].platform)
            assertTrue("条目里不该再出现附件", !again.entries.value[0].toJson().has("attachments"))
        } finally {
            root.deleteRecursively()
        }
    }
}
