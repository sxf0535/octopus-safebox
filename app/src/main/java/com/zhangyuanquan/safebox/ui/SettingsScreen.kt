package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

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
                L.t("settingsscreen.0"),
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
                    contentDescription = L.t("settingsscreen.1"),
                    tint = C.Gold,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(10.dp))

            SectionTitle(L.t("settingsscreen.2"))
            Panel {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(L.t("settingsscreen.3"), fontSize = 14.sp, color = C.WarmBlack)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                when {
                                    !bioAvailable -> L.t("settingsscreen.4")
                                    bioEnabled -> L.t("settingsscreen.5")
                                    else -> L.t("settingsscreen.6")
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
                                    msg = L.t("settingsscreen.7")
                                } else {
                                    val dek = vm.copyDek()
                                    if (dek == null) {
                                        err = L.t("settingsscreen.8")
                                    } else {
                                        bio.enable(activity, dek) { r ->
                                            Crypto.wipe(dek)
                                            r.onSuccess {
                                                bioEnabled = true
                                                msg = L.t("settingsscreen.9")
                                            }.onFailure { e ->
                                                val m = e.message ?: L.t("settingsscreen.10")
                                                if (m.isNotBlank() && m != L.t("settingsscreen.11")) err = m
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
            SectionTitle(L.t("settingsscreen.12"))
            Panel {
                Column {
                    Text(L.t("settingsscreen.13"), fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        L.t("settingsscreen.14"),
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
                                label = { Text(L.t(label), fontSize = 12.sp) },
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
                    Text(L.t("settingsscreen.15"), fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        L.t("settingsscreen.16"),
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

                    // ---------- 语言 ----------
                    Spacer(Modifier.height(14.dp))
                    Text(L.t("settingsscreen.36"), fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        L.t("settingsscreen.37"),
                        fontSize = 12.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("zh" to "lang.zh", "en" to "lang.en").forEach { (code, labelKey) ->
                            FilterChip(
                                selected = L.lang.value == code,
                                onClick = {
                                    settings.lang = code
                                    L.use(code)
                                },
                                label = { Text(L.t(labelKey), fontSize = 12.sp) },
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

                    // ---------- 页面动效 ----------
                    Spacer(Modifier.height(14.dp))
                    Text(L.t("settingsscreen.17"), fontSize = 14.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        L.t("settingsscreen.18"),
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
                                label = { Text(L.t(label), fontSize = 12.sp) },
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
                            Text(L.t("settingsscreen.19"), fontSize = 14.sp, color = C.WarmBlack)
                            Spacer(Modifier.height(3.dp))
                            Text(L.t("settingsscreen.20"), fontSize = 12.sp, color = C.Muted)
                        }
                        Text(L.t("settingsscreen.21"), fontSize = 13.sp, color = C.Gold)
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
            SectionTitle(L.t("settingsscreen.22"))
            Panel {
                Column {
                    Text(L.f("settingsscreen.23", BuildConfig.VERSION_NAME), fontSize = 13.sp, color = C.WarmBlack)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "com.zhangyuanquan.safebox",
                        fontSize = 11.5.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L.t("settingsscreen.24"),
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
                msg = L.t("settingsscreen.25")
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
        title = { Text(L.t("settingsscreen.26"), fontSize = 16.sp, color = C.WarmBlack) },
        text = {
            Column {
                PasswordField(
                    value = oldPw,
                    onValueChange = { oldPw = it },
                    label = L.t("settingsscreen.27")
                )
                Spacer(Modifier.height(10.dp))
                PasswordField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = L.t("settingsscreen.28")
                )
                Spacer(Modifier.height(10.dp))
                PasswordField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = L.t("settingsscreen.29"),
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
                        err = L.f("settingsscreen.30", VaultManager.MIN_PASSWORD_LEN)
                        return@TextButton
                    }
                    if (newPw != confirm) {
                        err = L.t("settingsscreen.31")
                        return@TextButton
                    }
                    busy = true
                    err = null
                    scope.launch {
                        val r = vm.changePassword(oldPw, newPw)
                        busy = false
                        if (r.isSuccess) onDone()
                        else err = r.exceptionOrNull()?.message ?: L.t("settingsscreen.32")
                    }
                }
            ) { Text(if (busy) L.t("settingsscreen.33") else L.t("settingsscreen.34"), color = C.Gold) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(L.t("settingsscreen.35"), color = C.Muted)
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
            L.t(p.label),
            fontSize = 11.5.sp,
            color = if (selected) C.GoldDeep else C.Muted,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
    }
}
