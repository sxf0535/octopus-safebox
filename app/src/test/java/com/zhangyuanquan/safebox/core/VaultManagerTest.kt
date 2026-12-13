package com.zhangyuanquan.safebox.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch

/**
 * 保险箱的完整生命周期测试。用临时目录跑，不需要真机。
 *
 * 这些测试覆盖的是「能不能真的用」而不是「函数返回值对不对」：
 * 建库 → 存数据 → 锁定 → 解锁 → 数据还在；改密码 → 旧密码失效、数据不动。
 */
class VaultManagerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val pw = "unit-test-9f3k2m"

    private fun newRoot(): File = tmp.newFolder()

    // ---------------- 创建 ----------------

    @Test
    fun init_onEmptyDir_needsSetup() {
        val vm = VaultManager(newRoot())
        vm.init()
        assertEquals(VaultState.NEED_SETUP, vm.state.value)
    }

    @Test
    fun create_putsIntoUnlocked_andWritesBothFiles() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.init()

        val r = vm.create(pw)
        assertTrue("创建失败：${r.exceptionOrNull()}", r.isSuccess)
        assertEquals(VaultState.UNLOCKED, vm.state.value)
        assertTrue("应有 vault_meta.json", VaultFile.metaFile(root).exists())
        assertTrue("应有 vault.dat", VaultFile.dataFile(root).exists())
        assertTrue("空库也该有加密数据文件", VaultFile.dataFile(root).length() > 0)
        assertEquals(0, vm.entries.value.size)
    }

    @Test
    fun create_rejectsShortPassword() = runBlocking {
        val vm = VaultManager(newRoot())
        val r = vm.create("1234567")   // 7 位
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("至少"))
        assertEquals(VaultState.LOADING, vm.state.value)
    }

    @Test
    fun create_twiceRejected() = runBlocking {
        val vm = VaultManager(newRoot())
        vm.create(pw)
        val again = vm.create("another-password")
        assertTrue(again.isFailure)
    }

    /** 落盘的元数据里不能出现主密码或任何明文串。 */
    @Test
    fun create_metaHasNoPlaintext() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.create(pw)
        vm.upsert(Entry(platform = "GitHub", account = "alice", password = "P@ssw0rd!"))

        val metaText = VaultFile.metaFile(root).readText()
        assertFalse("元数据里不该出现主密码", metaText.contains(pw))
        assertFalse("元数据里不该出现账号", metaText.contains("alice"))

        val dataText = String(VaultFile.dataFile(root).readBytes(), Charsets.ISO_8859_1)
        assertFalse("数据文件里不该出现平台名", dataText.contains("GitHub"))
        assertFalse("数据文件里不该出现密码", dataText.contains("P@ssw0rd!"))
    }

    // ---------------- 锁定 / 解锁 ----------------

    @Test
    fun lock_clearsMemory() = runBlocking {
        val vm = VaultManager(newRoot())
        vm.create(pw)
        vm.upsert(Entry(platform = "微信", account = "a"))

        vm.lock()
        assertEquals(VaultState.LOCKED, vm.state.value)
        assertEquals(0, vm.entries.value.size)
        assertNull("锁定时必须清掉 DEK", vm.copyDek())
    }

    @Test
    fun unlock_restoresEntries() = runBlocking {
        val root = newRoot()
        val first = VaultManager(root)
        first.create(pw)
        first.upsert(Entry(platform = "GitHub", account = "alice", password = "abc", secret = "JBSWY3DPEHPK3PXP"))
        first.lock()

        val second = VaultManager(root)
        second.init()
        assertEquals(VaultState.LOCKED, second.state.value)

        val r = second.unlock(pw)
        assertTrue("解锁失败：${r.exceptionOrNull()}", r.isSuccess)
        assertEquals(VaultState.UNLOCKED, second.state.value)
        assertEquals(1, second.entries.value.size)
        assertEquals("alice", second.entries.value[0].account)
        assertEquals("abc", second.entries.value[0].password)
        assertTrue(second.entries.value[0].hasTotp)
    }

    @Test
    fun unlock_wrongPassword_fails() = runBlocking {
        val root = newRoot()
        VaultManager(root).apply { create(pw); lock() }

        val vm = VaultManager(root)
        vm.init()
        val r = vm.unlock("猜错的密码-xxxx")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("主密码不对"))
        assertEquals(VaultState.LOCKED, vm.state.value)
    }

    /** 数据文件被改一个字节，解锁必须失败，绝不能返回半个库。 */
    @Test
    fun unlock_tamperedDataFails() = runBlocking {
        val root = newRoot()
        VaultManager(root).apply {
            create(pw)
            upsert(Entry(platform = "淘宝", account = "abc"))
            lock()
        }

        val f = VaultFile.dataFile(root)
        val bytes = f.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0xFF).toByte()
        f.writeBytes(bytes)

        val vm = VaultManager(root)
        vm.init()
        assertTrue("被篡改的库竟然解开了", vm.unlock(pw).isFailure)
        assertEquals(VaultState.LOCKED, vm.state.value)
    }

    // ---------------- 指纹路径 ----------------

    @Test
    fun unlockWithDek_worksAndRejectsWrongKey() = runBlocking {
        val root = newRoot()
        val first = VaultManager(root)
        first.create(pw)
        first.upsert(Entry(platform = "银行", account = "6222", password = "888888"))
        val dek = first.copyDek()
        assertNotNull(dek)
        first.lock()

        // 正确的 DEK：能开
        val byKey = VaultManager(root)
        byKey.init()
        val ok = byKey.unlockWithDek(dek!!)
        assertTrue("DEK 解锁失败：${ok.exceptionOrNull()}", ok.isSuccess)
        assertEquals(1, byKey.entries.value.size)
        byKey.lock()

        // 错误的 DEK：必须被 dekCheck 挡住，即使数据文件为空也不能放行
        val bad = VaultManager(root)
        bad.init()
        assertTrue(bad.unlockWithDek(ByteArray(Crypto.KEY_LEN) { 7 }).isFailure)
        assertEquals(VaultState.LOCKED, bad.state.value)
    }

    // ---------------- 增删改 ----------------

    @Test
    fun upsert_updatesInPlace() = runBlocking {
        val vm = VaultManager(newRoot())
        vm.create(pw)
        val e = Entry(platform = "QQ", account = "123", password = "old")
        vm.upsert(e)
        vm.upsert(e.copy(password = "new"))
        assertEquals(1, vm.entries.value.size)
        assertEquals("new", vm.entries.value[0].password)
    }

    @Test
    fun delete_removesEntry() = runBlocking {
        val vm = VaultManager(newRoot())
        vm.create(pw)
        val a = Entry(platform = "A", account = "1")
        val b = Entry(platform = "B", account = "2")
        vm.upsert(a)
        vm.upsert(b)
        vm.delete(a.id)
        assertEquals(1, vm.entries.value.size)
        assertEquals("B", vm.entries.value[0].platform)
    }

    // ---------------- 锁定与写入并发 ----------------

    /**
     * 写盘途中被锁定：数据文件必须仍然能用主密码解开。
     *
     * 旧实现里 lock() 会把正在用的 DEK 原地清零，于是落盘的是「全零密钥」加密的库，
     * 之后永远打不开。这里用测试钩子在「拿到密钥」和「写盘」之间确定性地插一脚。
     */
    @Test
    fun lockInTheMiddleOfWrite_keepsVaultOpenable() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.create(pw)
        vm.upsert(Entry(platform = "微信", account = "a", password = "p")).getOrThrow()

        vm.beforePersistForTest = { vm.lock() }
        val r = vm.upsert(Entry(platform = "淘宝", account = "b"))
        vm.beforePersistForTest = null
        assertTrue("写入本身应当成功", r.isSuccess)
        assertEquals("锁定后内存里不留明文", 0, vm.entries.value.size)
        assertEquals(VaultState.LOCKED, vm.state.value)

        val again = VaultManager(root)
        again.init()
        assertTrue("写盘途中锁定后，整库必须还能用主密码打开", again.unlock(pw).isSuccess)
        assertEquals(2, again.entries.value.size)
    }

    /**
     * 写盘途中 lock → unlock：解锁必须等写入落盘后再读文件。
     *
     * 旧实现里 open() 读盘不拿 writeLock，会读到写盘前的旧文件，
     * 出现「内存旧、磁盘新」，下一次保存就把那次写入覆盖丢了。
     * 用钩子把写盘卡住，等 unlock 跑完 Argon2、确定在 writeLock 上排队后再放行。
     */
    @Test
    fun unlockDuringPersist_readsFreshFileNotStale() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.create(pw)
        vm.upsert(Entry(platform = "A", account = "1")).getOrThrow()

        val inPersist = CountDownLatch(1)
        val release = CountDownLatch(1)
        vm.beforePersistForTest = {
            inPersist.countDown()
            release.await()
        }
        val writer = launch(Dispatchers.Default) {
            vm.upsert(Entry(platform = "B", account = "2"))
        }
        withContext(Dispatchers.IO) { inPersist.await() }
        vm.lock()

        val unlocked = CompletableDeferred<Result<Unit>>()
        val unlocker = launch(Dispatchers.Default) { unlocked.complete(vm.unlock(pw)) }
        // Argon2id 64MiB 约 0.5 秒，留足余量：此刻 unlock 一定已在 writeLock 上等待
        delay(1_500)
        release.countDown()

        writer.join()
        unlocker.join()
        vm.beforePersistForTest = null
        assertTrue("解锁应当成功", unlocked.await().isSuccess)
        assertEquals("必须读到落盘后的新数据，而不是写盘前的旧文件", 2, vm.entries.value.size)
        assertTrue(vm.entries.value.any { it.platform == "B" })
    }

    /** 旧版附件目录：功能已移除，解锁成功后清掉，不留永远看不到的加密文件。 */
    @Test
    fun unlock_cleansLegacyAttachmentsDir() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.create(pw)
        val legacy = File(root, "attachments").apply { mkdirs() }
        File(legacy, "old.bin").writeText("x")
        vm.lock()
        vm.unlock(pw).getOrThrow()
        assertFalse("旧版附件目录应在解锁后清掉", legacy.exists())
    }

    /** 数据文件丢了要明说，不能当成空库悄悄放行。 */
    @Test
    fun unlock_dataFileMissing_isReportedNotSilentlyEmpty() = runBlocking {
        val root = newRoot()
        VaultManager(root).apply {
            create(pw)
            upsert(Entry(platform = "A", account = "1"))
            lock()
        }
        VaultFile.dataFile(root).delete()

        val vm = VaultManager(root)
        vm.init()
        val r = vm.unlock(pw)
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("数据文件"))
        assertEquals(VaultState.LOCKED, vm.state.value)
    }


    // ---------------- 改主密码 ----------------

    @Test
    fun changePassword_oldFailsNewWorks_dataKept() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.create(pw)
        vm.upsert(Entry(platform = "邮箱", account = "me@x.com", password = "mail-pass", secret = "JBSWY3DPEHPK3PXP"))

        val newPw = "换过的新密码-2027"
        val r = vm.changePassword(pw, newPw)
        assertTrue("改密码失败：${r.exceptionOrNull()}", r.isSuccess)

        vm.lock()

        // 旧密码必须失效
        val oldVm = VaultManager(root)
        oldVm.init()
        assertTrue("旧密码竟然还能开", oldVm.unlock(pw).isFailure)

        // 新密码必须能开，且数据一字不差
        val newVm = VaultManager(root)
        newVm.init()
        val ok = newVm.unlock(newPw)
        assertTrue("新密码打不开：${ok.exceptionOrNull()}", ok.isSuccess)
        assertEquals(1, newVm.entries.value.size)
        assertEquals("mail-pass", newVm.entries.value[0].password)
        assertEquals("JBSWY3DPEHPK3PXP", newVm.entries.value[0].secret)
    }

    @Test
    fun changePassword_wrongOldRejected() = runBlocking {
        val root = newRoot()
        val vm = VaultManager(root)
        vm.create(pw)
        val r = vm.changePassword("不是当前密码", "新密码-2027-abc")
        assertTrue(r.isFailure)

        // 失败的改动不能影响原密码
        vm.lock()
        val again = VaultManager(root)
        again.init()
        assertTrue("改密码失败后旧密码必须仍然可用", again.unlock(pw).isSuccess)
    }

    @Test
    fun changePassword_tooShortRejected() = runBlocking {
        val vm = VaultManager(newRoot())
        vm.create(pw)
        assertTrue(vm.changePassword(pw, "短").isFailure)
    }

    /** 改密码后，一次新的解锁不能有残留的旧密钥可用。 */
    @Test
    fun changePassword_dekStaysSame() = runBlocking {
        val vm = VaultManager(newRoot())
        vm.create(pw)
        val before = vm.copyDek()!!
        vm.changePassword(pw, "另一个够长的新密码")
        val after = vm.copyDek()!!
        assertTrue("改主密码不该更换 DEK（否则等于重加密整库）", before.contentEquals(after))
    }
}
