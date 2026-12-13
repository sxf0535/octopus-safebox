package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.R
import com.zhangyuanquan.safebox.core.Entry
import com.zhangyuanquan.safebox.core.Totp
import com.zhangyuanquan.safebox.core.VaultManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon

/**
 * 添加 / 编辑一条账号。密码和两步验证在同一条记录里 ——
 * 它们本来就是同一个账户的两半，分开存就得维护两个"GitHub"。
 */
@Composable
fun EditScreen(
    initial: Entry?,
    vm: VaultManager,
    prefillPlatform: String = "",
    /** 从「验证码」页点「扫一扫」时直接进相机，省掉再点一次 */
    autoScan: Boolean = false,
    onBack: () -> Unit,
    onSave: (Entry) -> Unit,
    onDelete: ((Entry) -> Unit)?,
    saving: Boolean = false,
    /** 有没有改动。底部标签现在也显示在编辑页，离开前得知道要不要拦一下。 */
    onDirtyChange: (Boolean) -> Unit = {},
    /**
     * 相机取景要占满整屏，底栏得先让开 —— 否则取景框会被切掉一条，
     * 底下还压着一条导航栏，看着像界面没加载完。
     */
    onScanningChange: (Boolean) -> Unit = {}
) {
    val isEdit = initial != null

    var platform by remember { mutableStateOf(initial?.platform ?: prefillPlatform) }
    var account by remember { mutableStateOf(initial?.account ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }

    var secret by remember { mutableStateOf(initial?.secret ?: "") }
    var algo by remember { mutableStateOf(initial?.algo ?: Totp.DEFAULT_ALGO) }
    var digits by remember { mutableStateOf(initial?.digits ?: Totp.DEFAULT_DIGITS) }
    var period by remember { mutableStateOf(initial?.period ?: Totp.DEFAULT_PERIOD) }

    // 进页面时的原样，用来判断"改过没有"。只在首次组合时取一次，
    // 否则保存后 initial 变了会把改动判成没改。
    val base = remember {
        listOf(
            initial?.platform ?: prefillPlatform,
            initial?.account ?: "",
            initial?.password ?: "",
            initial?.note ?: "",
            initial?.secret ?: "",
            initial?.algo ?: Totp.DEFAULT_ALGO,
            (initial?.digits ?: Totp.DEFAULT_DIGITS).toString(),
            (initial?.period ?: Totp.DEFAULT_PERIOD).toString()
        )
    }

    var err by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(autoScan) }

    val dirty = base[0] != platform || base[1] != account || base[2] != password ||
        base[3] != note || base[4] != secret || base[5] != algo ||
        base[6] != digits.toString() || base[7] != period.toString()

    LaunchedEffect(dirty) { onDirtyChange(dirty) }
    // 离开组合时清掉，否则退出动画期间那一页还活着，状态会一直挂着"有改动"
    DisposableEffect(Unit) { onDispose { onDirtyChange(false) } }

    LaunchedEffect(scanning) { onScanningChange(scanning) }
    DisposableEffect(Unit) { onDispose { onScanningChange(false) } }

    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000)
        }
    }

    val secretTrimmed = secret.trim().replace(" ", "").replace("-", "")
    val secretError: String? = remember(secretTrimmed) {
        if (secretTrimmed.isEmpty()) {
            null
        } else {
            runCatching { Totp.base32Decode(secretTrimmed) }
                .exceptionOrNull()
                ?.let { it.message ?: L.t("editscreen.0") }
        }
    }

    val previewCode: String? = remember(secretTrimmed, algo, digits, period, nowMs / 1000L) {
        if (secretTrimmed.isEmpty() || secretError != null) {
            null
        } else {
            runCatching {
                Totp.totp(secretTrimmed, nowMs / 1000L, digits, period, algo)
            }.getOrNull()
        }
    }

    fun save() {
        if (platform.isBlank() && account.isBlank()) {
            err = L.t("editscreen.1")
            return
        }
        if (secretTrimmed.isNotEmpty() && secretError != null) {
            err = L.f("editscreen.2", secretError)
            return
        }
        err = null
        val now = System.currentTimeMillis()
        val entry = (initial ?: Entry()).copy(
            platform = platform.trim(),
            account = account.trim(),
            password = password,
            note = note.trim(),
            secret = secretTrimmed.uppercase(),
            algo = algo,
            digits = digits,
            period = period,
            updatedAt = now
        )
        onSave(entry)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 12.dp, top = 10.dp),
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
                    contentDescription = L.t("editscreen.3"),
                    tint = C.Gold,
                    modifier = Modifier.size(22.dp)
                )
            }
                Spacer(Modifier.weight(1f))
                Text(if (isEdit) L.t("editscreen.4") else L.t("editscreen.5"), fontSize = 15.sp, color = C.WarmBlack)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(44.dp))
            }

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(12.dp))

                SafeboxField(
                    value = platform,
                    onValueChange = { platform = it },
                    label = L.t("editscreen.6"),
                    hint = L.t("editscreen.7"),
                    leading = { FieldIcon(painterResource(R.drawable.ic_grid)) }
                )
                Spacer(Modifier.height(12.dp))
                SafeboxField(
                    value = account,
                    onValueChange = { account = it },
                    label = L.t("editscreen.8"),
                    hint = L.t("editscreen.9"),
                    leading = { FieldIcon(Icons.Filled.Person) }
                )
                Spacer(Modifier.height(12.dp))
                PasswordField(
                    value = password,
                    onValueChange = { password = it },
                    label = L.t("editscreen.10"),
                    leading = { FieldIcon(Icons.Filled.Lock) }
                )
                Spacer(Modifier.height(12.dp))
                SafeboxField(
                    value = note,
                    onValueChange = { note = it },
                    label = L.t("editscreen.11"),
                    singleLine = false,
                    minLines = 2,
                    leading = { FieldIcon(Icons.Filled.Menu) }
                )

                // ---------- 两步验证 ----------
                Spacer(Modifier.height(26.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            L.t("editscreen.12"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = C.WarmBlack
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            L.t("editscreen.13"),
                            fontSize = 12.sp,
                            color = C.Muted
                        )
                    }
                    TextButton(onClick = { scanning = true }) {
                        Text(L.t("editscreen.14"), fontSize = 13.5.sp, color = C.Gold)
                    }
                }
                Spacer(Modifier.height(8.dp))

                SafeboxField(
                    value = secret,
                    onValueChange = { secret = it.uppercase() },
                    label = L.t("editscreen.15"),
                    hint = L.t("editscreen.16"),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii
                )

                if (secretTrimmed.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    if (secretError != null) {
                        Text(L.f("editscreen.17", secretError), fontSize = 12.5.sp, color = C.Danger)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(L.t("editscreen.18"), fontSize = 12.sp, color = C.Muted)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                previewCode?.let { formatCode(it) } ?: "…",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp,
                                color = C.WarmBlack
                            )
                            Spacer(Modifier.width(10.dp))
                            val remain = Totp.remainingSeconds(period, nowMs)
                            Text(
                                L.f("editscreen.19", remain),
                                fontSize = 11.5.sp,
                                color = if (remain <= 5) C.Warning else C.Muted
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    ChipRow(
                        label = L.t("editscreen.20"),
                        options = Totp.ALGOS.map { it to it },
                        selected = algo,
                        onSelect = { algo = it }
                    )
                    Spacer(Modifier.height(8.dp))
                    // 导入/扫码允许 6-10 位、5-300 秒，超出常用选项时补一个「当前值」chip，
                    // 否则界面上看不出当前是几位，一点别的就永久丢掉原值
                    ChipRow(
                        label = L.t("editscreen.21"),
                        options = (if (digits !in Totp.DIGITS_OPTIONS) listOf(digits.toString() to L.f("editscreen.22", digits)) else emptyList()) +
                            Totp.DIGITS_OPTIONS.map { it.toString() to L.f("editscreen.23", it) },
                        selected = digits.toString(),
                        onSelect = { digits = it.toIntOrNull() ?: Totp.DEFAULT_DIGITS }
                    )
                    Spacer(Modifier.height(8.dp))
                    ChipRow(
                        label = L.t("editscreen.24"),
                        options = (if (period !in Totp.PERIOD_OPTIONS) listOf(period.toString() to L.f("editscreen.25", period)) else emptyList()) +
                            Totp.PERIOD_OPTIONS.map { it.toString() to L.f("editscreen.26", it) },
                        selected = period.toString(),
                        onSelect = { period = it.toIntOrNull() ?: Totp.DEFAULT_PERIOD }
                    )
                }

                Spacer(Modifier.height(16.dp))
                ErrorLine(err)

                Spacer(Modifier.height(20.dp))
                GoldButton(
                    text = L.t("editscreen.27"),
                    onClick = { save() },
                    loading = saving,
                    loadingText = L.t("editscreen.28")
                )

                if (isEdit && onDelete != null) {
                    Spacer(Modifier.height(12.dp))
                    BoxedDangerButton(text = L.t("editscreen.29")) { askDelete = true }
                }

                // 创建时间：只在编辑已有条目时显示。
                // 加它是因为"这条是什么时候建的"经常有用（尤其是搬过来的旧数据）。
                if (isEdit && initial != null) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        L.f("editscreen.30", formatTime(initial.createdAt)),
                        fontSize = 11.5.sp,
                        color = C.Muted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(40.dp))
            }
        }

        if (scanning) {
            ScanScreen(
                onCancel = { scanning = false },
                onParsed = { p ->
                    scanning = false
                    secret = p.secret
                    algo = p.algo
                    digits = p.digits
                    period = p.period
                    if (platform.isBlank() && p.issuer.isNotBlank()) platform = p.issuer
                    if (account.isBlank() && p.account.isNotBlank()) account = p.account
                    err = null
                }
            )
        }
    }

    if (askDelete && initial != null) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            containerColor = C.Card,
            title = { Text(L.t("editscreen.31"), fontSize = 16.sp, color = C.WarmBlack) },
            text = {
                Text(
                    L.f("editscreen.32", initial.account.ifBlank { initial.platform }),
                    fontSize = 14.sp,
                    color = C.WarmBlack
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askDelete = false
                    onDelete?.invoke(initial)
                }) { Text(L.t("editscreen.33"), color = C.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { askDelete = false }) {
                    Text(L.t("editscreen.34"), color = C.Muted)
                }
            }
        )
    }
}

@Composable
private fun ChipRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = C.Muted, modifier = Modifier.width(56.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(text, fontSize = 12.sp) },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = C.Soft,
                        selectedLabelColor = C.GoldDeep,
                        labelColor = C.Muted
                    )
                )
            }
        }
    }
}

/** 次要的危险动作按钮 */
@Composable
private fun BoxedDangerButton(text: String, onClick: () -> Unit) {
    androidx.compose.material3.Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(46.dp),
        shape = FieldShape,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = C.DangerSoft,
            contentColor = C.Danger
        )
    ) { Text(text, fontSize = 14.sp) }
}

private fun formatTime(ms: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(ms))
