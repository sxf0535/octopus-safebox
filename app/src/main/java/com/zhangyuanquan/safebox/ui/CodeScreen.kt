package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.core.Entry
import com.zhangyuanquan.safebox.core.Totp

/**
 * 「所有验证码」一页看清。
 *
 * TOTP 挂在账号条目上是对的（密码和 2FA 本来是一个账户的两半），
 * 但「只想取一个验证码」时不该先翻平台、再点账号、再滚到两步验证区块。
 * 这个页面把所有会跳码的条目拎出来，点一行就复制。
 *
 * 空态必须有按钮。第一版这里只有一张插画和一行说明，用户点进来看到一片空白，
 * 无从下手 —— 空态不给动作等于死路。
 */
@Composable
fun CodeScreen(
    entries: List<Entry>,
    onOpen: (Entry) -> Unit,
    onScanAdd: () -> Unit,
    onManualAdd: () -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val nowMs = rememberNow()
    val list = remember(entries) {
        entries.filter { it.hasTotp }.sortedBy { it.platform.lowercase() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 10.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                L.t("codescreen.0"),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = C.WarmBlack
            )
            Spacer(Modifier.width(8.dp))
            if (list.isNotEmpty()) {
                Text(L.f("codescreen.1", list.size), fontSize = 12.sp, color = C.Muted)
            }
            Spacer(Modifier.weight(1f))
            // 有内容时也要留添加入口：只在空态放按钮，装了三条之后就再也加不了
            TextButton(onClick = onScanAdd) {
                Text(L.t("codescreen.2"), fontSize = 13.sp, color = C.Gold)
            }
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 60.dp)
                ) {
                    EmptyState(
                        title = L.t("codescreen.3"),
                        hint = L.t("codescreen.4"),
                        octo = 130
                    )
                    Spacer(Modifier.height(10.dp))
                    GoldButton(
                        text = L.t("codescreen.5"),
                        onClick = onScanAdd,
                        modifier = Modifier.width(200.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onManualAdd) {
                        Text(L.t("codescreen.6"), fontSize = 13.sp, color = C.Muted)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(list, key = { it.id }) { e ->
                    CodeRow(
                        entry = e,
                        nowMs = nowMs,
                        onCopy = { code ->
                            clipboard.setText(AnnotatedString(code))
                            Toast.makeText(ctx, L.t("codescreen.7"), Toast.LENGTH_SHORT).show()
                        },
                        onOpen = { onOpen(e) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeRow(
    entry: Entry,
    nowMs: Long,
    onCopy: (String) -> Unit,
    onOpen: () -> Unit
) {
    val period = if (entry.period > 0) entry.period else 30
    val counter = nowMs / 1000L / period
    val code = remember(entry.secret, entry.algo, entry.digits, period, counter) {
        runCatching {
            Totp.totp(
                secretB32 = entry.secret,
                timeSec = nowMs / 1000L,
                digits = entry.digits,
                period = period,
                algo = entry.algo
            )
        }.getOrNull()
    }
    val remain = remember(period, nowMs / 1000L) { Totp.remainingSeconds(period, nowMs) }
    val urgent = remain <= 5
    val brand = Brands.of(entry.platform)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(C.Card, CardShape)
            .clickable(enabled = code != null) {
                if (code != null) onCopy(code)
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(brand.color, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(brand.glyph, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Medium)
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.platform.ifBlank { entry.account },
                fontSize = 14.sp,
                color = C.WarmBlack,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.account.isNotBlank()) {
                Text(
                    entry.account,
                    fontSize = 11.5.sp,
                    color = C.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                code?.let { formatCode(it) } ?: "—",
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp,
                color = if (code == null) C.Danger else C.WarmBlack
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (urgent) L.f("codescreen.8", remain) else L.f("codescreen.9", remain),
                    fontSize = 10.5.sp,
                    color = if (urgent) C.Warning else C.Muted
                )
                Spacer(Modifier.width(6.dp))
                Ring(progress = remain.toFloat() / period, urgent = urgent)
            }
        }

        Spacer(Modifier.width(4.dp))
        // 点整行是复制（高频），编辑走这个小按钮。
        // 密钥坏了整行不可点时，这个按钮仍然能进编辑页去修
        Box(
            modifier = Modifier
                .size(32.dp)
                .clickable(onClick = onOpen),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = L.t("codescreen.10"),
                tint = C.Muted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 倒计时小环。比进度条更省地方，也更容易一眼判断"还来不来得及"。 */
@Composable
private fun Ring(progress: Float, urgent: Boolean) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val stroke = 2.dp.toPx()
        val d = size.minDimension - stroke
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        drawArc(
            color = C.LineSoft,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = Size(d, d),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = if (urgent) C.Warning else C.Octo,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = topLeft,
            size = Size(d, d),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}
