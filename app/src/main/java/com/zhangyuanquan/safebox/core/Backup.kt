package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 备份的导出与导入。
 *
 * 三条硬约束，每一条都对应一个真实会伤到人的场景：
 *
 *  1. **备份密码独立于主密码**。不绑定主密码，就不会出现「改过主密码之后，
 *     手上两份备份要用两个不同密码开」这种必然搞混的局面。
 *  2. **导入是合并，不是覆盖**。新机先录了两条再导入，那两条必须还在。
 *  3. **导入前先给预览**。写盘之前就能看到「新增 3、更新 1、不变 2」，
 *     不确认不动数据。
 *
 * 顺带兼容三种旧格式，因为真实数据在旧 App 里躺着：
 *  - OTPCHEST1.（身份验证器：PBKDF2-SHA256 310k + AES-GCM）
 *  - pwm-backup-v3 / pwm-backup-v2（Flutter 密码保险库：Argon2id 16MiB）
 *  - qwenwork-pwm-backup（更早的一版）
 *
 * 全部是纯函数，不碰文件、不碰 Context —— 所以能用真实样本做单元测试。
 */
object Backup {

    /** 本应用的备份前缀。后面跟 base64(JSON)。 */
    const val PREFIX = "OCV1."

    private const val OTPCHEST_PREFIX = "OTPCHEST1."
    private const val OTPCHEST_DEFAULT_ITER = 310_000

    const val MIN_PASSWORD = 8

    /** Flutter 版用来校验主密码的固定串（原样抄自 crypto_service.dart）。 */
    private const val FLUTTER_VERIFY_TEXT = "qwenwork-password-vault-verify"

    // ================= 导出 =================

    /**
     * 生成备份文本。**会跑 Argon2id（约 0.5 秒），必须在后台线程调用。**
     *
     * 内容用「备份密码派生的密钥」直接加密，中间不再套一层 DEK：
     * 这一层越简单越好，因为它是你换手机时唯一的指望。
     *
     * 备份只有账号密码和验证码，没有附件。前缀和版本号保持 OCV1 / v1 不变：
     * 旧版本的 App 读不到附件字段时按缺省处理，照样能导入这份备份。
     */
    fun export(entries: List<Entry>, password: String): String {
        require(password.length >= MIN_PASSWORD) { L.f("backup.0", MIN_PASSWORD) }

        val arr = JSONArray()
        for (e in entries) arr.put(e.toJson())

        val payload = JSONObject()
            .put("v", 1)
            .put("createdAt", System.currentTimeMillis())
            .put("entries", arr)
            .toString()

        val salt = Crypto.random(32)
        val kdf = KdfParams()
        val key = Crypto.argon2id(password.toByteArray(Charsets.UTF_8), salt, kdf)
        try {
            val ct = Crypto.encrypt(key, payload.toByteArray(Charsets.UTF_8))
            val env = JSONObject()
                .put("v", 1)
                .put(
                    "kdf", JSONObject()
                        .put("memKib", kdf.memKib)
                        .put("iterations", kdf.iterations)
                        .put("parallelism", kdf.parallelism)
                )
                .put("salt", b64(salt))
                .put("data", b64(ct))
            return PREFIX + b64(env.toString().toByteArray(Charsets.UTF_8))
        } finally {
            Crypto.wipe(key)
        }
    }

    // ================= 导入 =================

    /** 解密后的备份内容，还没写盘。 */
    data class Content(
        /** 来源说明，直接显示给用户：「章鱼安全箱备份」「身份验证器备份」…… */
        val kind: String,
        val createdAt: Long?,
        val entries: List<Entry>,
        val warnings: List<String> = emptyList()
    )

    /**
     * 识别并解密。**会跑 KDF，必须在后台线程调用。**
     * 格式不认识、密码不对、内容被改，一律抛异常，不返回"半个备份"。
     */
    fun parse(rawInput: String, password: String): Content {
        // 用户从文件或聊天窗口粘过来的内容经常带换行和首尾空白
        val raw = rawInput.trim()
        require(raw.isNotEmpty()) { L.t("backup.1") }

        return when {
            raw.startsWith(PREFIX) -> parseOwn(raw.substring(PREFIX.length), password)
            raw.startsWith(OTPCHEST_PREFIX) -> parseOtpChest(raw.substring(OTPCHEST_PREFIX.length), password)
            raw.startsWith("{") -> parseFlutter(raw, password)
            else -> throw IllegalArgumentException(L.t("backup.2"))
        }
    }

    private fun parseOwn(body: String, password: String): Content {
        // 前缀后面先是一层 base64（把整段 JSON 摊平成一行，方便复制粘贴）
        val env = json(String(b64d(body), Charsets.UTF_8), L.t("backup.3"))
        val kdfObj = env.optJSONObject("kdf")
        // 备份是外部输入：KDF 参数必须夹在合理范围内，否则一份坏文件就能让 App 卡死或 OOM
        val kdf = KdfParams(
            memKib = (kdfObj?.optInt("memKib", KdfParams.DEFAULT_MEM_KIB) ?: KdfParams.DEFAULT_MEM_KIB)
                .coerceIn(8 * 1024, 256 * 1024),
            iterations = (kdfObj?.optInt("iterations", KdfParams.DEFAULT_ITERATIONS)
                ?: KdfParams.DEFAULT_ITERATIONS).coerceIn(1, 16),
            parallelism = (kdfObj?.optInt("parallelism", KdfParams.DEFAULT_PARALLELISM)
                ?: KdfParams.DEFAULT_PARALLELISM).coerceIn(1, 16)
        )
        val salt = b64d(env.getString("salt"))
        val key = Crypto.argon2id(password.toByteArray(Charsets.UTF_8), salt, kdf)
        val clear = try {
            Crypto.decrypt(key, b64d(env.getString("data")))
        } catch (e: Exception) {
            throw IllegalArgumentException(L.t("backup.4"))
        } finally {
            Crypto.wipe(key)
        }
        val payload = try {
            json(String(clear, Charsets.UTF_8), L.t("backup.5"))
        } finally {
            Crypto.wipe(clear)
        }
        val arr = payload.optJSONArray("entries") ?: JSONArray()
        return Content(
            kind = L.t("backup.6"),
            createdAt = payload.optLong("createdAt", 0L).takeIf { it > 0 },
            entries = readEntries(arr)
        )
    }

    /** 身份验证器（OTPCHEST1）：PBKDF2-SHA256 310k → AES-256-GCM。 */
    private fun parseOtpChest(body: String, password: String): Content {
        val env = json(String(b64d(body), Charsets.UTF_8), L.t("backup.7"))
        val iter = env.optInt("iter", OTPCHEST_DEFAULT_ITER).coerceIn(1_000, 5_000_000)
        val salt = b64d(env.getString("salt"))
        val key = pbkdf2(password, salt, iter)
        val clear = try {
            Crypto.decrypt(key, b64d(env.getString("data")))
        } catch (e: Exception) {
            throw IllegalArgumentException(L.t("backup.8"))
        } finally {
            Crypto.wipe(key)
        }
        val payload = try {
            json(String(clear, Charsets.UTF_8), L.t("backup.9"))
        } finally {
            Crypto.wipe(clear)
        }

        val arr = payload.optJSONArray("accounts") ?: JSONArray()
        val out = ArrayList<Entry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "")
            val account = o.optString("account", "")
            val secret = o.optString("secret", "")
            if (name.isBlank() && account.isBlank() && secret.isBlank()) continue
            out.add(
                Entry(
                    id = o.optString("id", "").ifBlank { java.util.UUID.randomUUID().toString() },
                    platform = name,
                    account = account,
                    secret = secret,
                    algo = Totp.normalizeAlgo(o.optString("algo", "SHA1")),
                    digits = Totp.clampInt(o.optInt("digits", 6), 6, 6, 10),
                    period = Totp.clampInt(o.optInt("period", 30), 30, 5, 300),
                    // 旧版没有存时间，给个 0 让合并规则偏向「不覆盖现有」
                    createdAt = 0L,
                    updatedAt = 0L
                )
            )
        }
        return Content(
            kind = L.t("backup.10"),
            createdAt = null,
            entries = out,
            warnings = listOf(L.t("backup.11"))
        )
    }

    /** Flutter 版三种格式。 */
    private fun parseFlutter(raw: String, password: String): Content {
        val o = json(raw, L.t("backup.12"))
        return when (val format = o.optString("format")) {
            "pwm-backup-v3" -> {
                val (mk, dek) = unlockFlutter(o, password)
                try {
                    val clear = try {
                        Crypto.decryptLegacyPacked(dek, b64d(o.getString("data")))
                    } catch (e: Exception) {
                        throw IllegalArgumentException(L.t("backup.13"))
                    }
                    val pkg = try {
                        json(String(clear, Charsets.UTF_8), L.t("backup.14"))
                    } finally {
                        Crypto.wipe(clear)
                    }
                    buildFlutter(kind = L.t("backup.15"), pkg = pkg)
                } finally {
                    Crypto.wipe(mk, dek)
                }
            }

            "pwm-backup-v2" -> {
                val salt = b64d(o.getString("salt"))
                val mk = Crypto.argon2id(
                    password.toByteArray(Charsets.UTF_8), salt, KdfParams.LEGACY_FLUTTER
                )
                try {
                    val clear = try {
                        Crypto.decryptLegacyPacked(mk, b64d(o.getString("data")))
                    } catch (e: Exception) {
                        throw IllegalArgumentException(L.t("backup.16"))
                    }
                    val pkg = try {
                        json(String(clear, Charsets.UTF_8), L.t("backup.17"))
                    } finally {
                        Crypto.wipe(clear)
                    }
                    buildFlutter(kind = L.t("backup.18"), pkg = pkg)
                } finally {
                    Crypto.wipe(mk)
                }
            }

            "qwenwork-pwm-backup" -> {
                val (mk, dek) = unlockFlutter(o, password)
                try {
                    val clear = try {
                        Crypto.decryptLegacyPacked(dek, b64d(o.getString("vault")))
                    } catch (e: Exception) {
                        throw IllegalArgumentException(L.t("backup.19"))
                    }
                    val list = try {
                        JSONArray(String(clear, Charsets.UTF_8))
                    } finally {
                        Crypto.wipe(clear)
                    }
                    // 旧版里的附件不再读取，密钥层照常解开
                    val out = ArrayList<Entry>(list.length())
                    for (i in 0 until list.length()) {
                        val e = list.optJSONObject(i) ?: continue
                        flutterEntry(e)?.let { out.add(it) }
                    }
                    Content(
                        kind = L.t("backup.20"),
                        createdAt = null,
                        entries = out
                    )
                } finally {
                    Crypto.wipe(mk, dek)
                }
            }

            else -> throw IllegalArgumentException(L.f("backup.21", format.ifBlank { L.t("backup.25") }))
        }
    }

    /**
     * 解开 Flutter 版的钥匙层：主密码 → MK → 包裹的 DEK。
     * verifyToken 是一次 GCM 解密，所以密码错会在这里就被挡住，
     * 不会走到解密数据那一步才发现。
     */
    private fun unlockFlutter(o: JSONObject, password: String): Pair<ByteArray, ByteArray> {
        val salt = b64d(o.getString("salt"))
        val mk = Crypto.argon2id(
            password.toByteArray(Charsets.UTF_8), salt, KdfParams.LEGACY_FLUTTER
        )
        val token = o.optString("verifyToken", "")
        if (token.isNotBlank()) {
            val ok = runCatching { flutterVerifyMatches(mk, token) }.getOrDefault(false)
            if (!ok) {
                Crypto.wipe(mk)
                throw IllegalArgumentException(L.t("backup.22"))
            }
        }
        val dek = try {
            Crypto.decryptLegacyPacked(mk, b64d(o.getString("wrappedDek")))
        } catch (e: Exception) {
            Crypto.wipe(mk)
            throw IllegalArgumentException(L.t("backup.23"))
        }
        return mk to dek
    }

    /** Flutter 的 verifyToken 是 encryptString 的产物：{v,nonce,cipher,mac}。 */
    private fun flutterVerifyMatches(mk: ByteArray, tokenJson: String): Boolean {
        val t = JSONObject(tokenJson)
        val nonce = b64d(t.getString("nonce"))
        val cipher = b64d(t.getString("cipher"))
        val mac = b64d(t.getString("mac"))
        // 旧版顺序是 nonce‖mac‖密文
        val packed = ByteArray(nonce.size + mac.size + cipher.size)
        System.arraycopy(nonce, 0, packed, 0, nonce.size)
        System.arraycopy(mac, 0, packed, nonce.size, mac.size)
        System.arraycopy(cipher, 0, packed, nonce.size + mac.size, cipher.size)
        val clear = try {
            Crypto.decryptLegacyPacked(mk, packed)
        } catch (e: Exception) {
            return false
        }
        return try {
            String(clear, Charsets.UTF_8) == FLUTTER_VERIFY_TEXT
        } finally {
            Crypto.wipe(clear, packed)
        }
    }

    private fun buildFlutter(kind: String, pkg: JSONObject): Content {
        val arr = pkg.optJSONArray("entries") ?: JSONArray()
        val out = ArrayList<Entry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            flutterEntry(o)?.let { out.add(it) }
        }
        return Content(kind = kind, createdAt = null, entries = out)
    }

    /** Flutter 的 PasswordEntry：title / username / notes 要映射到我们的字段名。 */
    private fun flutterEntry(o: JSONObject): Entry? {
        val title = o.optString("title", "")
        val user = o.optString("username", "")
        val pwd = o.optString("password", "")
        val notes = o.optString("notes", "")
        if (title.isBlank() && user.isBlank() && pwd.isBlank() && notes.isBlank()) return null

        val updated = o.optLong("updatedAt", 0L)
        val created = o.optLong("createdAt", 0L).takeIf { it > 0 } ?: updated
        return Entry(
            id = o.optString("id", "").ifBlank { java.util.UUID.randomUUID().toString() },
            platform = title,
            account = user,
            password = pwd,
            note = notes,
            createdAt = created,
            updatedAt = updated
        )
    }

    // ================= 合并 =================

    /**
     * 合并计划。**纯计算，不写盘** —— 先给用户看数字，确认了再落盘。
     *
     * [result] 是合并后的完整列表，直接交给 VaultManager.replaceAll 即可。
     * 之所以由 plan 自己算出来而不是让调用方再拼一遍：两次计算必然会
     * 出现「预览显示 3 条、实际写进去 4 条」这种对不上的情况。
     */
    data class Plan(
        val add: List<Entry>,
        val update: List<Entry>,
        val unchanged: Int,
        val result: List<Entry>
    ) {
        val total: Int get() = add.size + update.size
    }

    /**
     * 合并规则，按优先级命中即止：
     *
     * 1. 平台 + 账号 + 密钥都相同 → 同一条。谁 updatedAt 更新用谁，否则跳过。
     * 2. 平台 + 账号相同，且其中一方没有密钥 → 视为同一条的两半，把缺的补上。
     *    这条解决真实情况：旧 App 里只存了密码，新 App 里补了 TOTP。
     *    两边都有密码/备注时按 updatedAt 取新 —— 旧版永远保留本地，
     *    会把「旧手机上刚改的新密码」静默丢掉。
     * 3. 都不匹配 → 新增。
     *
     * 冲突一律以新为准，不会静默丢掉更新的内容 —— 这是合并与覆盖的分界线。
     */
    fun plan(current: List<Entry>, incoming: List<Entry>): Plan {
        val pool = current.toMutableList()
        val add = ArrayList<Entry>()
        val update = ArrayList<Entry>()
        var unchanged = 0

        for (inc in incoming) {
            val exact = pool.indexOfFirst { it.mergeKey == inc.mergeKey }
            if (exact >= 0) {
                val cur = pool[exact]
                if (inc.updatedAt > cur.updatedAt) {
                    pool[exact] = inc
                    update.add(inc)
                } else {
                    unchanged++
                }
                continue
            }

            val half = pool.indexOfFirst {
                it.platform.equals(inc.platform, ignoreCase = true) &&
                    it.account.equals(inc.account, ignoreCase = true) &&
                    (it.secret.isBlank() || inc.secret.isBlank())
            }
            if (half >= 0) {
                val cur = pool[half]
                // 两边都有内容时取 updatedAt 更新的一方；只有一方有就直接补上
                val incNewer = inc.updatedAt > cur.updatedAt
                val password = if (incNewer) inc.password.ifBlank { cur.password }
                else cur.password.ifBlank { inc.password }
                val note = if (incNewer) inc.note.ifBlank { cur.note }
                else cur.note.ifBlank { inc.note }
                val merged = if (cur.secret.isBlank()) {
                    cur.copy(
                        secret = inc.secret,
                        algo = inc.algo,
                        digits = inc.digits,
                        period = inc.period,
                        password = password,
                        note = note,
                        updatedAt = maxOf(cur.updatedAt, inc.updatedAt)
                    )
                } else {
                    cur.copy(
                        password = password,
                        note = note,
                        updatedAt = maxOf(cur.updatedAt, inc.updatedAt)
                    )
                }
                pool[half] = merged
                update.add(merged)
                continue
            }

            pool.add(inc)
            add.add(inc)
        }

        return Plan(add = add, update = update, unchanged = unchanged, result = pool)
    }

    // ================= 工具 =================

    private fun readEntries(arr: JSONArray): List<Entry> {
        val out = ArrayList<Entry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            Entry.fromJson(o)?.let { out.add(it) }
        }
        return out
    }

    private fun json(text: String, error: String): JSONObject =
        try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalArgumentException(error)
        }

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)

    private fun b64d(s: String): ByteArray =
        try {
            Base64.getMimeDecoder().decode(s)
        } catch (e: Exception) {
            throw IllegalArgumentException(L.t("backup.24"))
        }
}
