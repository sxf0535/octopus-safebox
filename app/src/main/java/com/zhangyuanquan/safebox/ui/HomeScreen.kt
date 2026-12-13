package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.core.Entry
import com.zhangyuanquan.safebox.core.Settings

/**
 * 首页：**平台卡片网格**，点进去才看该平台下的账号。
 *
 * 这是旧版最顺手的一点，也是我第一版丢掉的：主界面一眼看到「有哪些平台、各几条」，
 * 点两下就到密码。平铺所有账号在条目变多之后会越翻越累。
 *
 * 搜索时切成平铺结果 —— 找东西的时候不想再点一层。
 */
@Composable
fun HomeScreen(
    entries: List<Entry>,
    settings: Settings,
    undoEntry: Entry?,
    onUndoDelete: () -> Unit,
    onLock: () -> Unit,
    onOpen: (Entry) -> Unit,
    onOpenGroup: (String) -> Unit,
    /** 备份提示条点一下：切到「备份」标签页 */
    onGoBackup: () -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }

    var query by remember { mutableStateOf("") }

    // 撤销删除：Snackbar 留 10 秒（Long），与 RootScreen 的撤销窗口一致
    LaunchedEffect(undoEntry?.id) {
        val e = undoEntry ?: return@LaunchedEffect
        val r = snackbar.showSnackbar(
            message = L.f("homescreen.0", e.platform.ifBlank { e.account }),
            actionLabel = L.t("homescreen.1"),
            withDismissAction = false,
            duration = androidx.compose.material3.SnackbarDuration.Long
        )
        if (r == SnackbarResult.ActionPerformed) onUndoDelete()
    }

    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            emptyList()
        } else {
            entries.filter {
                it.platform.lowercase().contains(q) ||
                    it.account.lowercase().contains(q) ||
                    it.note.lowercase().contains(q)
            }
        }
    }

    val grouped = remember(entries) {
        entries.groupBy { it.platform.ifBlank { L.t("homescreen.2") } }
            .toList()
            .sortedBy { it.first.lowercase() }
    }

    // 整个页面共用一个时钟。每张卡片各自起定时器的话，20 条就是 20 个循环。
    val nowMs = rememberNow()

    Scaffold(
        containerColor = C.Cream,
        // 系统栏与键盘留白由 RootScreen 统一处理，
        // Scaffold 默认还会自己再加一次 safeDrawing，会变成双倍空档。
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    L.t("homescreen.3"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.WarmBlack
                )
                Spacer(Modifier.weight(1f))
                // 备份 / 设置 / 验证码都下沉到底栏了，顶栏只留「锁定」——
                // 它是唯一没有对应标签页、又必须随手能按的动作。
                TopIcon(L.t("homescreen.4"), onLock) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = C.Gold,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 备份过期提醒。这是全 App 唯一会主动催你的事。
            val staleDays = remember(settings.lastBackupAt) {
                if (settings.lastBackupAt <= 0L) -1
                else ((System.currentTimeMillis() - settings.lastBackupAt) / 86_400_000L).toInt()
            }
            if (staleDays < 0 || staleDays >= 7) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .background(C.WarnSoft, RoundedCornerShape(10.dp))
                        .clickable(onClick = onGoBackup)
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        if (staleDays < 0) L.t("homescreen.5")
                        else L.f("homescreen.6", staleDays),
                        fontSize = 12.sp,
                        color = C.WarnInk,
                        lineHeight = 17.sp
                    )
                }
            }

            // 搜索
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .background(C.Card, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 2.dp)
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 14.sp,
                        color = C.WarmBlack
                    ),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                L.t("homescreen.7"),
                                fontSize = 14.sp,
                                color = C.Muted
                            )
                        }
                        inner()
                    }
                )
            }

            if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = L.t("homescreen.8"),
                        hint = L.t("homescreen.9"),
                        octo = 140
                    )
                }
            } else if (query.isNotBlank()) {
                // 搜索结果：平铺
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(title = L.t("homescreen.10"), hint = L.t("homescreen.11"), octo = 100)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { e ->
                            GroupedCard(e, nowMs, clipboard, ctx, onOpen)
                        }
                    }
                }
            } else {
                // 平台网格
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(grouped, key = { it.first }) { (platform, list) ->
                        PlatformCard(
                            platform = platform,
                            count = list.size,
                            hasTotp = list.any { it.hasTotp },
                            onClick = { onOpenGroup(platform) }
                        )
                    }
                }
            }
        }
    }
}

/** 首页的一张平台卡：品牌色方块 + 名字 + 条数。 */
@Composable
private fun PlatformCard(
    platform: String,
    count: Int,
    hasTotp: Boolean,
    onClick: () -> Unit
) {
    val brand = Brands.of(platform)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .background(C.Card, CardShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(brand.color, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        brand.glyph,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    platform,
                    fontSize = 14.5.sp,
                    color = C.WarmBlack,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.f("homescreen.12", count), fontSize = 12.sp, color = C.Muted)
                if (hasTotp) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .background(C.OkSoft, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(L.t("homescreen.13"), fontSize = 10.sp, color = C.Ok)
                    }
                }
            }
        }
    }
}

/** 平铺结果里的一条。复制逻辑与分组页共用同一套提示。 */
@Composable
private fun GroupedCard(
    e: Entry,
    nowMs: Long,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    ctx: android.content.Context,
    onOpen: (Entry) -> Unit
) {
    EntryCard(
        entry = e,
        nowMs = nowMs,
        onOpen = { onOpen(e) },
        onCopyPassword = {
            if (e.password.isEmpty()) {
                Toast.makeText(ctx, L.t("homescreen.14"), Toast.LENGTH_SHORT).show()
            } else {
                clipboard.setText(AnnotatedString(e.password))
                Toast.makeText(ctx, L.t("homescreen.15"), Toast.LENGTH_SHORT).show()
            }
        },
        onCopyCode = { code ->
            clipboard.setText(AnnotatedString(code))
            Toast.makeText(ctx, L.t("homescreen.16"), Toast.LENGTH_SHORT).show()
        }
    )
}

/** 每秒前进的时钟。列表里所有验证码和倒计时都由它驱动。 */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    return now
}

/** 顶栏图标按钮。40dp 触控区 + 20dp 图标，四个并排才放得下又不误触。 */
@Composable
private fun TopIcon(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
