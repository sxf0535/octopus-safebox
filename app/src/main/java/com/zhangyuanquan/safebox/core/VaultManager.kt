package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class VaultState {
    /** 还没读盘，界面上只该有加载指示 */
    LOADING,

    /** 从没创建过，走「设置主密码」 */
    NEED_SETUP,

    /** 有库但锁着，走「解锁」 */
    LOCKED,

    /** 已解锁，明文在内存里 */
    UNLOCKED
}

/**
 * 保险箱的全部状态与读写逻辑。
 *
 * 只依赖一个目录，不依赖 Context —— 这样它能在普通 JVM 上被完整测试。
 *
 * 密钥结构：
 *   主密码 --Argon2id(salt)--> KEK
 *   KEK 包裹随机 32 字节 DEK（wrappedDek）
 *   KEK 另外加密一段固定串（verifyToken），用来在不碰数据的前提下判断密码对错
 *   DEK 加密整个库
 *
 * 这样做的好处：改主密码只需重新包裹 DEK，不用重加密全部数据。
 */
class VaultManager(private val root: File) {

    companion object {
        /** 用来验证主密码是否正确的固定串。它本身不是秘密，被 KEK 加密后才落盘。 */
        private val VERIFY_TEXT = "zhangyuanquan-safebox-verify-v1".toByteArray(Charsets.UTF_8)

        /** 用来验证「这把 DEK 是不是这把」的固定串，被 DEK 自己加密后落盘。 */
        private val DEK_VERIFY_TEXT = "zhangyuanquan-safebox-dek-v1".toByteArray(Charsets.UTF_8)

        const val MIN_PASSWORD_LEN = 8

        /** 解锁后 DEK 的另一种保存方式（指纹）会用到这个长度 */
        const val DEK_LEN = Crypto.KEY_LEN
    }

    private val _state = MutableStateFlow(VaultState.LOADING)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    /** 解锁期间才有值。锁定时清零。 */
    private var dek: ByteArray? = null
    private var meta: VaultMeta? = null

    /** 每次开库、每次锁定都 +1。写入用它识别「写盘的这段时间里发生过锁定」。 */
    private var epoch = 0L

    /** 写操作串行化，避免两次保存交错写坏文件 */
    private val writeLock = Mutex()

    /**
     * 保护 dek / meta / _entries / _state / epoch 的一致性。
     * 块里只有取值、赋值和清零，不做 IO，所以主线程在 lock() 里等也只是一瞬间。
     */
    private val stateLock = Any()

    /**
     * 仅供测试：在「拿到 DEK 副本」之后、写盘之前插一脚，
     * 用来确定性地复现「写盘途中被锁定」。
     */
    internal var beforePersistForTest: (() -> Unit)? = null

    fun init() {
        _state.value = if (VaultFile.hasVault(root)) VaultState.LOCKED else VaultState.NEED_SETUP
    }

    // ---------------- 创建 / 解锁 / 锁定 ----------------

    /** 首次创建。成功后直接进入已解锁状态。 */
    suspend fun create(password: String): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(password.length >= MIN_PASSWORD_LEN) { L.f("vaultmanager.0", MIN_PASSWORD_LEN) }
            check(!VaultFile.hasVault(root)) { L.t("vaultmanager.1") }

            val salt = Crypto.random(Crypto.SALT_LEN)
            val kek = Crypto.argon2id(password.toByteArray(Charsets.UTF_8), salt)
            val newDek = Crypto.random(DEK_LEN)
            val wrapped = Crypto.encrypt(kek, newDek)
            val verify = Crypto.encrypt(kek, VERIFY_TEXT)
            val m = VaultMeta(
                salt = salt,
                wrappedDek = wrapped,
                verifyToken = verify,
                dekCheck = Crypto.encrypt(newDek, DEK_VERIFY_TEXT)
            )
            try {
                // 先落空库再落 meta：中途失败时留下的是「有 data 没有 meta」，
                // 下次启动回到「设置主密码」，重新创建即可；
                // 反过来（有 meta 没有 data）会卡在打不开的状态。
                persistWith(newDek, emptyList())
                VaultFile.writeMeta(root, m)
            } finally {
                Crypto.wipe(kek)
            }

            synchronized(stateLock) {
                meta = m
                dek = newDek
                _entries.value = emptyList()
                _state.value = VaultState.UNLOCKED
                epoch++
                Unit
            }
        }
    }

    /** 主密码解锁。 */
    suspend fun unlock(password: String): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            val m = VaultFile.readMeta(root)
            val kek = Crypto.argon2id(password.toByteArray(Charsets.UTF_8), m.salt, m.kdf)
            val kekBytes = kek
            try {
                if (!verifyTokenMatches(kekBytes, m.verifyToken)) {
                    throw IllegalArgumentException(L.t("vaultmanager.2"))
                }
                val d = Crypto.decrypt(kekBytes, m.wrappedDek)
                open(m, d)
            } finally {
                Crypto.wipe(kekBytes)
            }
        }
    }

    /**
     * 用外部拿到的 DEK 解锁（指纹路径）。
     * 走到这里说明系统已经认证过用户，DEK 是从 Keystore 解出来或从内存取的。
     */
    suspend fun unlockWithDek(dekBytes: ByteArray): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(dekBytes.size == DEK_LEN) { L.t("vaultmanager.3") }
            val m = VaultFile.readMeta(root)
            // 用真实数据校验这把 DEK 对不对，错了会在 GCM 校验处失败
            open(m, dekBytes.copyOf())
        }
    }

    private suspend fun open(m: VaultMeta, d: ByteArray) {
        // 先验钥匙再动数据：数据文件为空或损坏时，这一步能挡住错的 DEK
        if (m.dekCheck.isNotEmpty() && !dekCheckMatches(d, m.dekCheck)) {
            Crypto.wipe(d)
            throw IllegalArgumentException(L.t("vaultmanager.4"))
        }
        // 有 meta 却没有数据文件：这不是「空库」，是文件丢了。宁可报错，
        // 也不要进一个空库，然后在第一次保存时把位置覆盖掉。
        //
        // 读盘必须拿 writeLock：若某次写入正在途中（先 lock 再 unlock 的间隙），
        // 不加锁会读到旧文件，出现「内存旧、磁盘新」，下一次保存就把那次写入覆盖丢。
        // unlock 是 suspend，等得起；主线程的 lock() 不受影响。
        val raw = writeLock.withLock { VaultFile.readData(root) }
        if (raw.isEmpty()) {
            Crypto.wipe(d)
            throw IllegalStateException(L.t("vaultmanager.5"))
        }
        val clear = Crypto.decrypt(d, raw)
        val vault = try {
            Vault.fromJsonString(String(clear, Charsets.UTF_8))
        } finally {
            Crypto.wipe(clear)
        }
        // 四个字段一起换，中间不能让 lock() 插进来
        synchronized(stateLock) {
            meta = m
            dek = d
            _entries.value = vault.sorted()
            _state.value = VaultState.UNLOCKED
            epoch++
        }
        // 旧版（0.9.x）的附件目录：功能已整体移除，没有任何代码再读它，
        // 解锁成功后顺手清掉，不留一堆永远看不到的加密图片占磁盘
        runCatching { File(root, "attachments").deleteRecursively() }
    }

    /** 锁定：密钥清零、明文清空。界面立刻回到锁屏。 */
    fun lock() {
        synchronized(stateLock) {
            Crypto.wipe(dek)
            dek = null
            _entries.value = emptyList()
            _state.value = if (VaultFile.hasVault(root)) VaultState.LOCKED else VaultState.NEED_SETUP
            epoch++
        }
    }

    // ---------------- 数据读写 ----------------

    /** 当前 DEK 的副本，交给指纹模块包裹用。未解锁时返回 null。 */
    fun copyDek(): ByteArray? = synchronized(stateLock) { dek?.copyOf() }

    suspend fun upsert(entry: Entry): Result<Unit> = mutate { list ->
        val idx = list.indexOfFirst { it.id == entry.id }
        val next = if (idx >= 0) {
            list.toMutableList().also { it[idx] = entry }
        } else {
            list + entry
        }
        next
    }

    suspend fun delete(id: String): Result<Unit> = mutate { list ->
        list.filterNot { it.id == id }
    }

    /** 整体替换（导入合并时用）。 */
    suspend fun replaceAll(next: List<Entry>): Result<Unit> = mutate { next }

    /** 应用一次导入：整库替换成合并后的结果。 */
    suspend fun applyImport(result: List<Entry>): Result<Unit> = mutate { result }

    private suspend fun mutate(block: (List<Entry>) -> List<Entry>): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                writeLock.withLock {
                    // 用 DEK 的副本加密：lock() 清零的是它自己手里那份。
                    // 就算锁定正好落在写盘途中，落盘的也还是真密钥，而不是一串零。
                    val (d, base, e0) = synchronized(stateLock) {
                        val k = dek?.copyOf() ?: throw IllegalStateException(L.t("vaultmanager.6"))
                        Triple(k, _entries.value, epoch)
                    }
                    try {
                        val next = Vault(block(base)).sorted()
                        beforePersistForTest?.invoke()
                        persistWith(d, next)
                        // 写盘期间被锁定过：数据已经落盘，但内存里的明文不再回填
                        synchronized(stateLock) { if (epoch == e0) _entries.value = next }
                    } finally {
                        Crypto.wipe(d)
                    }
                }
            }
        }

    private fun persistWith(key: ByteArray, list: List<Entry>) {
        val json = Vault(list).toJsonString()
        val clear = json.toByteArray(Charsets.UTF_8)
        try {
            VaultFile.writeData(root, Crypto.encrypt(key, clear))
        } finally {
            Crypto.wipe(clear)
        }
    }

    // ---------------- 改主密码 ----------------

    /**
     * 修改主密码：只重新包裹 DEK，数据本身不动。
     * meta 的写入是原子的，所以中途失败最多是「还是旧密码」，不会变成打不开。
     */
    suspend fun changePassword(oldPassword: String, newPassword: String): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                require(newPassword.length >= MIN_PASSWORD_LEN) { L.f("vaultmanager.7", MIN_PASSWORD_LEN) }

                val m = VaultFile.readMeta(root)
                val oldKek = Crypto.argon2id(oldPassword.toByteArray(Charsets.UTF_8), m.salt, m.kdf)
                val dekBytes: ByteArray
                try {
                    if (!verifyTokenMatches(oldKek, m.verifyToken)) {
                        throw IllegalArgumentException(L.t("vaultmanager.8"))
                    }
                    dekBytes = Crypto.decrypt(oldKek, m.wrappedDek)
                } finally {
                    Crypto.wipe(oldKek)
                }

                val newSalt = Crypto.random(Crypto.SALT_LEN)
                val newKek = Crypto.argon2id(newPassword.toByteArray(Charsets.UTF_8), newSalt)
                try {
                    val next = VaultMeta(
                        kdf = m.kdf,
                        salt = newSalt,
                        wrappedDek = Crypto.encrypt(newKek, dekBytes),
                        verifyToken = Crypto.encrypt(newKek, VERIFY_TEXT),
                        dekCheck = m.dekCheck,
                        createdAt = m.createdAt
                    )
                    VaultFile.writeMeta(root, next)
                    synchronized(stateLock) { meta = next }
                } finally {
                    Crypto.wipe(newKek, dekBytes)
                }
            }
        }

    private fun verifyTokenMatches(kek: ByteArray, token: ByteArray): Boolean {
        val got = try {
            Crypto.decrypt(kek, token)
        } catch (e: Exception) {
            return false
        }
        return try {
            got.contentEquals(VERIFY_TEXT)
        } finally {
            Crypto.wipe(got)
        }
    }

    private fun dekCheckMatches(d: ByteArray, check: ByteArray): Boolean {
        val got = try {
            Crypto.decrypt(d, check)
        } catch (e: Exception) {
            return false
        }
        return try {
            got.contentEquals(DEK_VERIFY_TEXT)
        } finally {
            Crypto.wipe(got)
        }
    }
}
