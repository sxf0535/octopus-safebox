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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.core.Entry

/**
 * 某个平台下的全部账号。
 *
 * 这是「两步拿到密码」的第二步：首页点平台 → 这里直接看到密码和验证码，各带一个复制。
 * 不再需要进详情页才能看到内容。
 */
@Composable
fun GroupScreen(
    platform: String,
    entries: List<Entry>,
    undoEntry: Entry?,
    onUndoDelete: () -> Unit,
    onBack: () -> Unit,
    onOpen: (Entry) -> Unit,
    onAddHere: () -> Unit,
    onDelete: (Entry) -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }
    val nowMs = rememberNow()
    val brand = Brands.of(platform)

    /** 点了删除、正在等确认的那条。 */
    var askDelete by remember { mutableStateOf<Entry?>(null) }

    LaunchedEffect(undoEntry?.id) {
        val e = undoEntry ?: return@LaunchedEffect
        val r = snackbar.showSnackbar(
            message = L.f("groupscreen.0", e.account.ifBlank { e.platform }),
            actionLabel = L.t("groupscreen.1"),
            withDismissAction = false,
            duration = androidx.compose.material3.SnackbarDuration.Long
        )
        if (r == SnackbarResult.ActionPerformed) onUndoDelete()
    }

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
                    .padding(start = 8.dp, end = 16.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.ArrowBack,
                        contentDescription = L.t("groupscreen.2"),
                        tint = C.Gold,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(2.dp))
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(brand.color, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        brand.glyph,
                        fontSize = 13.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    platform,
                    fontSize = 15.sp,
                    color = C.WarmBlack,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(L.f("groupscreen.3", entries.size), fontSize = 12.sp, color = C.Muted)
            }

            if (entries.isEmpty()) {
                // 右下角的悬浮「新增」已经撤掉 —— 底部中间那条章鱼就是这个作用，
                // 一页两个新增入口只会让人挑。空态这里点整块都能加。
                Box(
                    modifier = Modifier.fillMaxSize().clickable(onClick = onAddHere),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        title = L.t("groupscreen.4"),
                        hint = L.t("groupscreen.5"),
                        octo = 120
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(entries, key = { it.id }) { e ->
                        EntryCard(
                            entry = e,
                            nowMs = nowMs,
                            onOpen = { onOpen(e) },
                            onEdit = { onOpen(e) },
                            // 卡片上删除先弹确认；确认之后底下还有 5 秒撤销
                            onDelete = { askDelete = e },
                            onCopyPassword = {
                                if (e.password.isEmpty()) {
                                    Toast.makeText(ctx, L.t("groupscreen.6"), Toast.LENGTH_SHORT).show()
                                } else {
                                    clipboard.setText(AnnotatedString(e.password))
                                    Toast.makeText(ctx, L.t("groupscreen.7"), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCopyCode = { code ->
                                clipboard.setText(AnnotatedString(code))
                                Toast.makeText(ctx, L.t("groupscreen.8"), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }

    askDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            containerColor = C.Card,
            title = { Text(L.t("groupscreen.9"), fontSize = 16.sp, color = C.WarmBlack) },
            text = {
                Text(
                    L.f("groupscreen.10", e.account.ifBlank { e.platform }),
                    fontSize = 14.sp,
                    color = C.WarmBlack
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askDelete = null
                    onDelete(e)
                }) { Text(L.t("groupscreen.11"), color = C.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { askDelete = null }) { Text(L.t("groupscreen.12"), color = C.Muted) }
            }
        )
    }
}
