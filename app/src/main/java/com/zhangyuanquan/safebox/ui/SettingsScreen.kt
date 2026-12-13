package com.zhangyuanquan.safebox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.zhangyuanquan.safebox.BuildConfig
import com.zhangyuanquan.safebox.core.BiometricKey
import com.zhangyuanquan.safebox.core.Settings
import com.zhangyuanquan.safebox.core.Crypto
import com.zhangyuanquan.safebox.core.VaultManager
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon

/** 设置页。只放在已解锁状态可达的位置。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: VaultManager,
    bio: BiometricKey,
    activity: FragmentActivity,
    settings: Settings,
    theme: String,
    onThemeChange: (String) -> Unit,
    onLock: () -> Unit
) {
    var bioEnabled by remember { mutableStateOf(bio.hasWrapped()) }
    var autoLock by remember { mutableStateOf(settings.autoLockMs) }
    var pageAnim by remember { mutableStateOf(settings.pageAnim) }
    var err by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var showChangePw by remember { mutableStateOf(false) }
    val bioAvailable = remember { bio.isAvailable() }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 10.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "设置",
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
                    contentDescription = "锁定",
                    tint = C.Gold,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(10.dp))

            SectionTitle("解锁方式")
            Panel {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("指纹解锁", fontSize = 14.sp, color = C.WarmBlack)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                when {
                                    !bioAvailable -> "这台设备没有可用的指纹或面容"
                                    bioEnabled -> "已开启，锁屏时会自动验证"
                                    else -> "开启后不必每次输入主密码"
                                },
                                fontSize = 12.sp,
                                color = C.Muted
                            )
                        }
                        Switch(
                            checked = bioEnabled,
                            enabled = bioAvailable,
                            onCheckedChange = { want ->
                                err = null
                                msg = null
                                if (!want) {
                                    bio.disable()
                                    bioEnabled = false
                                    msg = "已关闭指纹解锁"
                                } else {
                                    val dek = vm.copyDek()
                                    if (dek == null) {
                                        err = "请先解锁再设置"
                                    } else {
                                        bio.enable(activity, dek) { r ->
                                            Crypto.wipe(dek)
                                            r.onSuccess {
                                                bioEnabled = true
                                                msg = "指纹已启用"
                                            }.onFailure { e ->
                                                val m = e.message ?: "启用失败"
                                                if (m.isNotBlank() && m != "已取消") err = m
                                            }
                                        }
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = C.Gold
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("安全")
            Panel {
                Column {
                    Text("离开后自动锁定", fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "切到别的 App 超过这个时间，回来就要重新解锁",
                        fontSize = 12.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Settings.AUTO_LOCK_OPTIONS.forEach { (ms, label) ->
                            FilterChip(
                                selected = autoLock == ms,
                                onClick = {
                                    autoLock = ms
                                    settings.autoLockMs = ms
                                },
                                label = { Text(label, fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = C.Soft,
                                    selectedLabelColor = C.GoldDeep,
                                    labelColor = C.Muted
                                )
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    HairLine()

                    // ---------- 配色 ----------
                    Spacer(Modifier.height(14.dp))
                    Text("配色", fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "四套色系，切换立刻生效，不用重启",
                        fontSize = 12.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Palettes.ALL.forEach { p ->
                            ThemeSwatch(
                                p = p,
                                selected = theme == p.key,
                                modifier = Modifier.weight(1f)
                            ) { onThemeChange(p.key) }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    HairLine()

                    // ---------- 页面动效 ----------
                    Spacer(Modifier.height(14.dp))
                    Text("页面动效", fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "进入账号、返回上一层时的转场。侧滑手势始终跟手，不受这里影响",
                        fontSize = 12.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    // 六档一行放不下，用 FlowRow 自动折行
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Settings.PAGE_ANIM_OPTIONS.forEach { (key, label) ->
                            FilterChip(
                                selected = pageAnim == key,
                                onClick = {
                                    pageAnim = key
                                    settings.pageAnim = key
                                },
                                label = { Text(label, fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = C.Soft,
                                    selectedLabelColor = C.GoldDeep,
                                    labelColor = C.Muted
                                )
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    HairLine()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showChangePw = true }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("修改主密码", fontSize = 14.sp, color = C.WarmBlack)
                            Spacer(Modifier.height(3.dp))
                            Text("不影响已有的备份文件", fontSize = 12.sp, color = C.Muted)
                        }
                        Text("修改", fontSize = 13.sp, color = C.Gold)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            ErrorLine(err)
            msg?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.5.sp, color = C.OctoDark)
            }

            Spacer(Modifier.height(18.dp))
            SectionTitle("关于")
            Panel {
                Column {
                    Text("章鱼安全箱 v${BuildConfig.VERSION_NAME}", fontSize = 13.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "com.zhangyuanquan.safebox",
                        fontSize = 11.5.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Argon2id 64 MiB · AES-256-GCM · 无网络权限",
                        fontSize = 11.5.sp,
                        color = C.Muted
                    )
                }
            }

            Spacer(Modifier.height(40.dp))
        }
    }

    if (showChangePw) {
        ChangePasswordDialog(
            vm = vm,
            onDismiss = { showChangePw = false },
            onDone = {
                showChangePw = false
                msg = "主密码已修改"
                err = null
            }
        )
    }
}

/** 修改主密码：三个输入框，字段校验放在这里，加密细节交给 VaultManager。 */
@Composable
private fun ChangePasswordDialog(
    vm: VaultManager,
    onDismiss: () -> Unit,
    onDone: () -> Unit
) {
    var oldPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = C.Card,
        // 弹窗是独立窗口，继承不到主窗口的防截屏标志；改密码时单独打开
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("修改主密码", fontSize = 16.sp, color = C.WarmBlack) },
        text = {
            Column {
                PasswordField(
                    value = oldPw,
                    onValueChange = { oldPw = it },
                    label = "当前主密码"
                )
                Spacer(Modifier.height(10.dp))
                PasswordField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = "新主密码"
                )
                Spacer(Modifier.height(10.dp))
                PasswordField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = "再输一遍新密码",
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done
                )
                Spacer(Modifier.height(10.dp))
                ErrorLine(err)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (newPw.length < VaultManager.MIN_PASSWORD_LEN) {
                        err = "新密码至少 ${VaultManager.MIN_PASSWORD_LEN} 位"
                        return@TextButton
                    }
                    if (newPw != confirm) {
                        err = "两次输入不一致"
                        return@TextButton
                    }
                    busy = true
                    err = null
                    scope.launch {
                        val r = vm.changePassword(oldPw, newPw)
                        busy = false
                        if (r.isSuccess) onDone()
                        else err = r.exceptionOrNull()?.message ?: "修改失败"
                    }
                }
            ) { Text(if (busy) "处理中…" else "确定", color = C.Gold) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text("取消", color = C.Muted)
            }
        }
    )
}

/**
 * 一个配色选项：自己的画布色做底、自己的主色做点，选中描金边。
 *
 * 这里刻意用 p.paper / p.accent 而不是 C.xxx —— 预览要显示的是**那一套**的颜色，
 * 不是当前这套的颜色，否则四个圆盘会长得一样。
 */
@Composable
private fun ThemeSwatch(
    p: Palette,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(p.paper, CircleShape)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) C.Gold else C.Line,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(p.accent, CircleShape)
                    .border(1.dp, p.onAccent.copy(alpha = 0.3f), CircleShape)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            p.label,
            fontSize = 11.5.sp,
            color = if (selected) C.GoldDeep else C.Muted,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
    }
}
