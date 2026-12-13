package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Base64

/**
 * 保险箱的元数据。**不包含任何明文**。
 *
 * salt        → 给 Argon2id 用
 * wrappedDek  → 用派生出的 KEK 加密过的 DEK
 * verifyToken → 用 KEK 加密的一小段固定串，用来在不碰真实数据的前提下判断密码对不对
 * dekCheck    → 用 DEK 加密的另一段固定串，用来校验「某把 DEK 是否就是这把」
 *               （指纹路径靠它把关，否则数据文件为空时错误密钥会被放过）
 */
data class VaultMeta(
    val version: Int = VERSION,
    val kdf: KdfParams = KdfParams(),
    val salt: ByteArray,
    val wrappedDek: ByteArray,
    val verifyToken: ByteArray,
    val dekCheck: ByteArray = ByteArray(0),
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): String = JSONObject()
        .put("v", version)
        .put("kdf", JSONObject()
            .put("memKib", kdf.memKib)
            .put("iterations", kdf.iterations)
            .put("parallelism", kdf.parallelism))
        .put("salt", B64.encode(salt))
        .put("wrappedDek", B64.encode(wrappedDek))
        .put("verifyToken", B64.encode(verifyToken))
        .put("dekCheck", B64.encode(dekCheck))
        .put("createdAt", createdAt)
        .toString()

    companion object {
        const val VERSION = 1

        fun fromJson(raw: String): VaultMeta {
            val o = JSONObject(raw)
            val k = o.optJSONObject("kdf")
            val check = o.optString("dekCheck", "")
            return VaultMeta(
                version = o.optInt("v", 1),
                // 参数夹在合理范围内：文件损坏或被改过时，不至于让 App 卡死或 OOM
                kdf = KdfParams(
                    memKib = (k?.optInt("memKib", KdfParams.DEFAULT_MEM_KIB)
                        ?: KdfParams.DEFAULT_MEM_KIB).coerceIn(8 * 1024, 256 * 1024),
                    iterations = (k?.optInt("iterations", KdfParams.DEFAULT_ITERATIONS)
                        ?: KdfParams.DEFAULT_ITERATIONS).coerceIn(1, 16),
                    parallelism = (k?.optInt("parallelism", KdfParams.DEFAULT_PARALLELISM)
                        ?: KdfParams.DEFAULT_PARALLELISM).coerceIn(1, 16)
                ),
                salt = B64.decode(o.getString("salt")),
                wrappedDek = B64.decode(o.getString("wrappedDek")),
                verifyToken = B64.decode(o.getString("verifyToken")),
                dekCheck = if (check.isBlank()) ByteArray(0) else B64.decode(check),
                createdAt = o.optLong("createdAt", 0L)
            )
        }
    }
}

/**
 * Base64 封装。走 java.util.Base64 而不是 android.util.Base64，
 * 目的是让整个加密层的生命周期测试能脱离设备、在普通 JVM 上跑。
 * 代价是 minSdk 提到 26（Android 8.0）——那条线之前的机器本来也几乎见不到。
 */
internal object B64 {
    fun encode(b: ByteArray): String =
        Base64.getEncoder().withoutPadding().encodeToString(b)

    fun decode(s: String): ByteArray =
        Base64.getMimeDecoder().decode(s)
}

/**
 * 保险箱的磁盘布局。全部在应用私有目录，不碰外部存储。
 *
 * 刻意只接受 File 而不是 Context：这样单元测试可以用临时目录跑完整流程，
 * 不需要真机，也不需要 Robolectric。
 */
object VaultFile {

    private const val META_NAME = "vault_meta.json"
    private const val DATA_NAME = "vault.dat"

    fun metaFile(root: File): File = File(root, META_NAME)
    fun dataFile(root: File): File = File(root, DATA_NAME)

    fun hasVault(root: File): Boolean = metaFile(root).exists()

    /**
     * 原子写入：先写 .tmp 并 fsync，再 rename 覆盖目标。
     *
     * 这不是洁癖。改主密码的流程是「重新包裹 DEK → 覆盖 meta 文件」，
     * 如果写到一半断电，meta 就坏了，DEK 再也解不出来 —— 全部数据永久打不开。
     * 有了 rename，要么完整是新文件，要么完整是旧文件。
     */
    fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            // 有些文件系统 rename 不覆盖同名文件，退一步：删旧再改名
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException(L.f("vaultfile.0", target.name))
            }
        }
    }

    fun writeAtomic(target: File, text: String) =
        writeAtomic(target, text.toByteArray(Charsets.UTF_8))

    fun readMeta(root: File): VaultMeta {
        val f = metaFile(root)
        if (!f.exists()) throw IllegalStateException(L.t("vaultfile.1"))
        return VaultMeta.fromJson(f.readText(Charsets.UTF_8))
    }

    fun writeMeta(root: File, meta: VaultMeta) =
        writeAtomic(metaFile(root), meta.toJson())

    fun readData(root: File): ByteArray {
        val f = dataFile(root)
        if (!f.exists()) return ByteArray(0)
        return f.readBytes()
    }

    fun writeData(root: File, encrypted: ByteArray) =
        VaultFile.writeAtomic(dataFile(root), encrypted)
}
