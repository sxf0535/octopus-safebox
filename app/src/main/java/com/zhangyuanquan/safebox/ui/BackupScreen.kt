package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.core.Backup
import com.zhangyuanquan.safebox.core.Entry
import com.zhangyuanquan.safebox.core.Settings
import com.zhangyuanquan.safebox.core.VaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon

/**
 * 备份页的草稿状态，由 RootScreen 持有 —— 切去别的标签再回来，
 * 生成好的备份、选好的文件、填好的密码都还在，不用重跑一遍 Argon2。
 *
 * 刻意不用 rememberSaveable：out 可能有几 MB，savedInstanceState 走 binder
 * 会直接 TransactionTooLargeException。
 *
 * 锁定时只抹两个口令字段（[clearSecrets]）：密文备份文本本身就是加密内容，
 * 留在内存里没有额外泄露面；清掉反而让"超时锁定回来备份白生成"，
 * 定时档下选个久一点的文件就得重跑一遍。
 */
class BackupDraft {
    val pw = mutableStateOf("")
    val out = mutableStateOf("")
    val exportMsg = mutableStateOf<String?>(null)
    val exportErr = mutableStateOf<String?>(null)
    val inPw = mutableStateOf("")
    val inText = mutableStateOf("")
    val fileContent = mutableStateOf<String?>(null)
    val fileLabel = mutableStateOf("")
    val importErr = mutableStateOf<String?>(null)
    val importMsg = mutableStateOf<String?>(null)

    /** 生成备份那一刻的数据指纹：entries 变了而草稿还是旧的，才作废 */
    val outFp = mutableStateOf(0)

    fun clearSecrets() {
        pw.value = ""
        inPw.value = ""
    }
}

/**
 * 备份与恢复。
 *
 * 设计上只认两件事：
 *  1. 导出的东西**离开这台手机**才算备份。所以第一等公民是「分享/存成文件」，
 *     复制到剪贴板是给「先发到微信收藏」这种临时用法留的后路。
 *  2. 导入是**合并**，并且写盘前先给你看数字。
 */
@Composable
fun BackupScreen(
    vm: VaultManager,
    entries: List<Entry>,
    settings: Settings,
    draft: BackupDraft,
    onLock: () -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var lastBackupAt by remember { mutableStateOf(settings.lastBackupAt) }

    // 导出。草稿状态挂在 draft 上，切标签不丢
    var pw by draft.pw
    var out by draft.out
    var exporting by remember { mutableStateOf(false) }
    var exportMsg by draft.exportMsg
    var exportErr by draft.exportErr

    // 数据变了，之前生成的密文就是过期的：不能再存/复制，更不能算「已备份」。
    // 用生成时的指纹对比，而不是"effect 一跑就清"——重新解锁首次组合时
    // 数据没变，草稿必须活下来
    LaunchedEffect(entries) {
        if (out.isNotEmpty() && entries.hashCode() != draft.outFp.value) {
            out = ""
            exportMsg = L.t("backupscreen.0")
            exportErr = null
        }
    }

    /**
     * 生成一份备份：账号密码和验证码，条目本身加密成一段文本。
     */
    fun startExport() {
        if (pw.length < Backup.MIN_PASSWORD) {
            exportErr = L.f("backupscreen.1", Backup.MIN_PASSWORD)
            return
        }
        exportErr = null
        exportMsg = null
        exporting = true
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                runCatching { Backup.export(entries, pw) }
            }
            exporting = false
            r.onSuccess { text ->
                out = text
                draft.outFp.value = entries.hashCode()
                exportMsg = L.f("backupscreen.2", text.length)
            }.onFailure {
                exportErr = it.message ?: L.t("backupscreen.3")
            }
        }
    }

    /** 真正存出去之后才记「已备份」。只生成不算，复制也不算。 */
    fun markBackedUp() {
        val now = System.currentTimeMillis()
        settings.lastBackupAt = now
        lastBackupAt = now
    }

    // 导入。同样挂在 draft 上
    var inPw by draft.inPw
    var inText by draft.inText
    /**
     * 从文件读到的全文，**故意不放进 inText**。
     *
     * 备份文件动辄 500KB~3MB，塞进 Compose 的输入框等于让它排版几十万个字符，
     * 界面会直接卡死。全文只留在内存里，界面上只显示一行摘要。
     */
    var fileContent by draft.fileContent
    var fileLabel by draft.fileLabel
    var importing by remember { mutableStateOf(false) }
    var importErr by draft.importErr
    var importMsg by draft.importMsg
    var applying by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<Backup.Content, Backup.Plan>?>(null) }

    // 存成文件
    val saveFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        ExternalFlow.end()
        if (uri == null || out.isBlank()) return@rememberLauncherForActivityResult
        val text = out
        scope.launch {
            // 写文件放 IO 线程：条目多的时候备份会有几兆，主线程写会卡住界面
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openOutputStream(uri)?.use { s ->
                        s.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error(L.t("backupscreen.4"))
                }.isSuccess
            }
            if (ok) markBackedUp()
            exportMsg = if (ok) L.t("backupscreen.5") else L.t("backupscreen.6")
            exportErr = if (ok) null else L.t("backupscreen.7")
        }
    }

    val openFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        ExternalFlow.end()
        if (uri == null) return@rememberLauncherForActivityResult
        importErr = null
        // 读文件放 IO 线程，并且限长：选错文件（比如一个视频）时宁可报错，也不要把内存撑爆
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        val reader = input.bufferedReader()
                        val sb = StringBuilder()
                        val buf = CharArray(8192)
                        while (true) {
                            val n = reader.read(buf)
                            if (n < 0) break
                            sb.append(buf, 0, n)
                            if (sb.length > MAX_IMPORT_CHARS) error(L.t("backupscreen.8"))
                        }
                        sb.toString()
                    }
                }
            }
            val text = r.getOrNull()
            if (text.isNullOrBlank()) {
                importErr = r.exceptionOrNull()?.message ?: L.t("backupscreen.9")
                fileContent = null
                fileLabel = ""
            } else {
                fileContent = text
                fileLabel = "${text.length / 1024} KB"
                // 全文绝不进输入框
                inText = ""
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 10.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                L.t("backupscreen.10"),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = C.WarmBlack
            )
            Spacer(Modifier.weight(1f))
            // 标签页没有「返回」，但随手锁定必须留在这里
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onLock),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = L.t("backupscreen.11"),
                    tint = C.Gold,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(10.dp))

            // ---------- 现状 ----------
            Panel {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(L.t("backupscreen.12"), fontSize = 13.sp, color = C.Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                agoText(lastBackupAt),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (lastBackupAt == 0L) C.Danger else C.WarmBlack
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(L.t("backupscreen.13"), fontSize = 13.sp, color = C.Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(L.f("backupscreen.14", entries.size), fontSize = 15.sp, color = C.WarmBlack)
                        }
                    }
                    if (lastBackupAt == 0L) {
                        Spacer(Modifier.height(12.dp))
                        WarnLine(L.t("backupscreen.15"))
                    }
                }
            }

            // ---------- 导出 ----------
            Spacer(Modifier.height(22.dp))
            SectionTitle(L.t("backupscreen.16"))
            Text(
                L.t("backupscreen.17"),
                fontSize = 12.sp,
                color = C.Muted,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))

            PasswordField(
                value = pw,
                onValueChange = { pw = it },
                label = L.f("backupscreen.18", Backup.MIN_PASSWORD),
                hint = L.t("backupscreen.19")
            )
            Spacer(Modifier.height(10.dp))
            GoldButton(
                text = L.t("backupscreen.20"),
                loading = exporting,
                enabled = !exporting,
                loadingText = L.t("backupscreen.21"),
                onClick = { startExport() }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                L.t("backupscreen.22"),
                fontSize = 11.5.sp,
                color = C.Muted,
                lineHeight = 17.sp
            )
            ErrorLine(exportErr)
            if (exportMsg != null) {
                Spacer(Modifier.height(10.dp))
                OkLine(exportMsg!!)
            }

            if (out.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .background(C.Card, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        // 只排版开头一小段：条目多了整段会有上兆字符，全交给排版引擎会直接卡死
                        out.take(200) + if (out.length > 200) " …" else "",
                        fontSize = 10.sp,
                        color = C.Muted,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 6,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton(L.t("backupscreen.23"), Modifier.weight(1f)) {
                        // 拉起系统文件选择器期间不算「离开 App」，不让自动锁把刚生成的备份文本清掉
                        ExternalFlow.begin()
                        saveFile.launch(L.f("backupscreen.24", dateStamp()))
                    }
                    // 剪贴板走 binder，单次事务约 1MB：几 MB 的备份复制过去会直接崩。
                    // 超过阈值只给「存成文件」这条路
                    val tooBigToCopy = out.length > MAX_COPY_CHARS
                    SoftButton(
                        if (tooBigToCopy) L.t("backupscreen.25") else L.t("backupscreen.26"),
                        Modifier.weight(1f),
                        enabled = !tooBigToCopy
                    ) {
                        clipboard.setText(AnnotatedString(out))
                        exportMsg = L.t("backupscreen.27")
                    }
                }
            }

            // ---------- 导入 ----------
            Spacer(Modifier.height(30.dp))
            HairLine()
            Spacer(Modifier.height(22.dp))
            SectionTitle(L.t("backupscreen.28"))
            Text(
                L.t("backupscreen.29"),
                fontSize = 12.sp,
                color = C.Muted,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))

            val loaded = fileContent
            if (loaded != null) {
                // 已从文件读到内容：只显示摘要，全文留在内存里，绝不渲染
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(C.Card, RoundedCornerShape(14.dp))
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(L.t("backupscreen.30"), fontSize = 13.sp, color = C.WarmBlack)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            L.f("backupscreen.31", fileLabel),
                            fontSize = 11.5.sp,
                            color = C.Muted
                        )
                    }
                    TextButton(onClick = {
                        fileContent = null
                        fileLabel = ""
                    }) { Text(L.t("backupscreen.32"), fontSize = 12.5.sp, color = C.Gold) }
                }
            } else {
                SafeboxField(
                    value = inText,
                    onValueChange = { v ->
                        // 手动粘贴也要设上限：输入框排版几万字符就会明显卡顿，
                        // 大备份必须走「从文件选择」，那条路不经过输入框
                        if (v.length > 30_000) {
                            importErr = L.t("backupscreen.33")
                        } else {
                            inText = v
                            if (importErr?.contains(L.t("backupscreen.34")) == true) importErr = null
                        }
                    },
                    label = L.t("backupscreen.35"),
                    hint = L.t("backupscreen.36"),
                    singleLine = false,
                    minLines = 3
                )
            }
            Spacer(Modifier.height(10.dp))
            SoftButton(L.t("backupscreen.37"), Modifier.fillMaxWidth()) {
                // 只传 */*：部分文件管理器对多 MIME 处理有问题，.pwm 会不出现在列表里
                ExternalFlow.begin()
                openFile.launch(arrayOf("*/*"))
            }
            Spacer(Modifier.height(10.dp))
            PasswordField(
                value = inPw,
                onValueChange = { inPw = it },
                label = L.t("backupscreen.38")
            )
            Spacer(Modifier.height(10.dp))
            GoldButton(
                text = L.t("backupscreen.39"),
                loading = importing,
                loadingText = L.t("backupscreen.40"),
                onClick = {
                    // 文件优先：选过文件就以文件为准，没选过才用粘贴框里的文本
                    val raw = fileContent ?: inText
                    if (raw.isBlank()) {
                        importErr = L.t("backupscreen.41")
                        return@GoldButton
                    }
                    if (inPw.isBlank()) {
                        importErr = L.t("backupscreen.42")
                        return@GoldButton
                    }
                    importErr = null
                    importMsg = null
                    importing = true
                    scope.launch {
                        val r = withContext(Dispatchers.Default) {
                            runCatching {
                                val content = Backup.parse(raw, inPw)
                                // 合并是纯计算：先给用户看数字，确认了才写盘
                                val plan = Backup.plan(
                                    vm.entries.value,
                                    content.entries
                                )
                                content to plan
                            }
                        }
                        importing = false
                        r.onSuccess { pending = it }
                            .onFailure { importErr = it.message ?: L.t("backupscreen.43") }
                    }
                }
            )
            ErrorLine(importErr)
            if (importMsg != null) {
                Spacer(Modifier.height(10.dp))
                OkLine(importMsg!!)
            }

            Spacer(Modifier.height(30.dp))
            Text(
                L.t("backupscreen.44"),
                fontSize = 11.5.sp,
                color = C.Muted,
                lineHeight = 17.sp
            )
            Spacer(Modifier.height(40.dp))
        }
    }

    // ---------- 导入预览 ----------
    val p = pending
    if (p != null) {
        val (content, plan) = p
        AlertDialog(
            // 导入写盘中不许关：点了「取消」导入却仍在继续，比不給取消更误导
            onDismissRequest = { if (!applying) pending = null },
            containerColor = C.Card,
            title = { Text(L.t("backupscreen.45"), fontSize = 16.sp, color = C.WarmBlack) },
            text = {
                Column {
                    Text(content.kind, fontSize = 13.sp, color = C.Gold)
                    Spacer(Modifier.height(10.dp))
                    StatLine(L.t("backupscreen.46"), plan.add.size, C.Gold)
                    StatLine(L.t("backupscreen.47"), plan.update.size, C.WarmBlack)
                    StatLine(L.t("backupscreen.48"), plan.unchanged, C.Muted)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        L.f("backupscreen.49", plan.result.size),
                        fontSize = 12.5.sp,
                        color = C.Muted
                    )
                    if (content.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        content.warnings.forEach {
                            Text("· $it", fontSize = 12.sp, color = C.WarnInk, lineHeight = 17.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !applying,
                    onClick = {
                        applying = true
                        scope.launch {
                            val r = vm.applyImport(plan.result)
                            applying = false
                            pending = null
                            if (r.isSuccess) {
                                inText = ""
                                inPw = ""
                                fileContent = null
                                fileLabel = ""
                                importErr = null
                                importMsg = L.f("backupscreen.50", vm.entries.value.size)
                            } else {
                                importErr = r.exceptionOrNull()?.message ?: L.t("backupscreen.51")
                            }
                        }
                    }
                ) { Text(if (applying) L.t("backupscreen.52") else L.t("backupscreen.53"), color = C.Gold) }
            },
            dismissButton = {
                TextButton(enabled = !applying, onClick = { pending = null }) {
                    Text(L.t("backupscreen.54"), color = C.Muted)
                }
            }
        )
    }
}

@Composable
private fun StatLine(label: String, count: Int, color: Color) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, fontSize = 13.sp, color = C.Muted)
        Spacer(Modifier.weight(1f))
        Text(L.f("backupscreen.55", count), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

@Composable
private fun OkLine(text: String) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(C.OkSoft, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(text, fontSize = 12.5.sp, color = C.Ok, lineHeight = 18.sp)
    }
}

@Composable
private fun SoftButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    androidx.compose.material3.Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(46.dp),
        shape = FieldShape,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = C.Soft,
            contentColor = C.GoldDeep
        )
    ) { Text(text, fontSize = 14.sp) }
}

/** 「上次备份」那行的时间说法。这里刻意说人话，不说日期。 */
internal fun agoText(ms: Long): String {
    if (ms <= 0L) return L.t("backupscreen.56")
    val d = System.currentTimeMillis() - ms
    return when {
        d < 0 -> L.t("backupscreen.57")
        d < 60_000 -> L.t("backupscreen.58")
        d < 3_600_000 -> L.f("backupscreen.59", d / 60_000)
        d < 86_400_000 -> L.f("backupscreen.60", d / 3_600_000)
        d < 30L * 86_400_000 -> L.f("backupscreen.61", d / 86_400_000)
        else -> L.f("backupscreen.62", d / (30L * 86_400_000))
    }
}

private fun dateStamp(): String {
    val c = java.util.Calendar.getInstance()
    return "%04d%02d%02d-%02d%02d".format(
        c.get(java.util.Calendar.YEAR),
        c.get(java.util.Calendar.MONTH) + 1,
        c.get(java.util.Calendar.DAY_OF_MONTH),
        c.get(java.util.Calendar.HOUR_OF_DAY),
        c.get(java.util.Calendar.MINUTE)
    )
}

/** 从文件导入的字符数上限。备份是纯文本，超过这个数的一定不是它。 */
private const val MAX_IMPORT_CHARS = 20 * 1024 * 1024

/** 允许复制到剪贴板的字符数上限。binder 事务约 1MB，留足余量。 */
private const val MAX_COPY_CHARS = 500_000
