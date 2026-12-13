package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.core.Entry
import com.zhangyuanquan.safebox.core.Totp

private val fieldColors
    @Composable get() = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = C.Gold,
        unfocusedBorderColor = C.Line,
        focusedContainerColor = C.Card,
        unfocusedContainerColor = C.Card,
        focusedLabelColor = C.Gold,
        unfocusedLabelColor = C.Muted,
        cursorColor = C.Gold
    )

/** 普通输入框：白底、浅边、圆角 14。 */
@Composable
fun SafeboxField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    singleLine: Boolean = true,
    minLines: Int = 1,
    /** 左侧小图标。用 lambda 而不是 ImageVector，这样 vector 资源和 material 图标都能传。 */
    leading: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 13.sp) },
        placeholder = hint?.let { { Text(it, fontSize = 13.sp, color = C.Muted) } },
        leadingIcon = leading,
        singleLine = singleLine,
        minLines = minLines,
        shape = FieldShape,
        textStyle = TextStyle(fontSize = 15.sp, color = C.WarmBlack),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = fieldColors
    )
}

/** 输入框左侧图标的统一尺寸与颜色，避免每个调用点各写一遍。 */
@Composable
fun FieldIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = C.Muted,
        modifier = Modifier.size(18.dp)
    )
}

@Composable
fun FieldIcon(painter: androidx.compose.ui.graphics.painter.Painter) {
    Icon(
        painter = painter,
        contentDescription = null,
        tint = C.Muted,
        modifier = Modifier.size(18.dp)
    )
}

/**
 * 密码输入框：默认遮挡，可点眼睛临时显示。
 * 只有这一个密码框实现 —— 不要再写一个「看起来一样但不遮挡」的版本。
 */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    leading: (@Composable () -> Unit)? = null
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 13.sp) },
        placeholder = hint?.let { { Text(it, fontSize = 13.sp, color = C.Muted) } },
        leadingIcon = leading,
        singleLine = true,
        shape = FieldShape,
        textStyle = TextStyle(fontSize = 15.sp, color = C.WarmBlack),
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        trailingIcon = {
            TextButton(
                onClick = { visible = !visible },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            ) {
                Text(
                    text = if (visible) L.t("components.0") else L.t("components.1"),
                    fontSize = 12.sp,
                    color = C.Muted
                )
            }
        },
        colors = fieldColors
    )
}

/** 暖金主按钮。加载时换成转圈并禁止重复点击。 */
@Composable
fun GoldButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingText: String = L.t("components.2")
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        enabled = enabled && !loading,
        shape = FieldShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = C.Gold,
            // 主色底上的字跟随色系：金色底必须配深色字，白字只有 2.25:1
            contentColor = C.OnGold,
            disabledContainerColor = C.Line,
            disabledContentColor = C.Muted
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = C.OnGold,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(loadingText, fontSize = 15.sp)
        } else {
            Text(text, fontSize = 15.sp)
        }
    }
}

/** 一整块白卡片 */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(C.Card, CardShape)
            .padding(16.dp)
    ) { content() }
}

/** 错误提示条。为空时不占位。 */
@Composable
fun ErrorLine(message: String?) {
    if (message.isNullOrBlank()) return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(C.DangerSoft, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(message, fontSize = 13.sp, color = C.Danger)
    }
}

/** 提醒条（用于「忘了就打不开」这类话） */
@Composable
fun WarnLine(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(C.WarnSoft, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(message, fontSize = 12.5.sp, color = C.WarnInk, lineHeight = 18.sp)
    }
}

/** 空态：章鱼 + 主文案 + 补充说明 */
@Composable
fun EmptyState(title: String, hint: String? = null, octo: Int = 120) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().padding(24.dp)
    ) {
        Octopus(size = octo.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, fontSize = 15.sp, color = C.WarmBlack)
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, fontSize = 12.5.sp, color = C.Muted)
        }
    }
}

/** 卡片内的浅色分隔线 */
@Composable
fun HairLine(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(C.LineSoft)
    )
}

/** 分区小标题。设置页与备份页共用，所以放在公共组件里。 */
@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 12.5.sp,
        color = C.Muted,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}


/**
 * 一条账号卡片。密码明文常驻 —— 这是明确的选择，用自动锁来兜底。
 *
 * 放在公共组件里，是因为首页平铺搜索和分组详情页都要用它。
 * 两处各写一份，迟早会出现「首页改了、分组页没改」的不一致。
 */
@Composable
fun EntryCard(
    entry: Entry,
    nowMs: Long,
    onOpen: () -> Unit,
    onCopyPassword: () -> Unit,
    onCopyCode: (String) -> Unit,
    /** 传 null 就不显示铅笔（比如搜索结果里不想给两个入口） */
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    // 同一个周期内不必重算，省钱也省电
    val counter = nowMs / 1000L / (if (entry.period > 0) entry.period else 30)
    val code = remember(entry.secret, entry.algo, entry.digits, entry.period, counter) {
        if (entry.hasTotp) {
            runCatching {
                Totp.totp(
                    secretB32 = entry.secret,
                    timeSec = nowMs / 1000L,
                    digits = entry.digits,
                    period = entry.period,
                    algo = entry.algo
                )
            }.getOrNull()
        } else {
            null
        }
    }
    val remain = remember(entry.period, nowMs / 1000L) {
        Totp.remainingSeconds(entry.period, nowMs)
    }
    val urgent = remain <= 5

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(C.Card, CardShape)
            .clickable { onOpen() }
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.account,
                    fontSize = 14.sp,
                    color = C.WarmBlack,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                // 右上角常驻编辑/删除：不用先进详情页再找，跟你之前那版一致
                if (onEdit != null) {
                    IconAction(Icons.Filled.Edit, L.t("components.3"), C.Muted, onEdit)
                }
                if (onDelete != null) {
                    IconAction(Icons.Filled.Delete, L.t("components.4"), C.Danger, onDelete)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (entry.password.isEmpty()) L.t("components.5") else entry.password,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (entry.password.isEmpty()) C.Muted else C.Gold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onCopyPassword,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
                ) {
                    Text(L.t("components.6"), fontSize = 12.5.sp, color = C.Gold)
                }
            }

            // 备注：列表里直接能看到，不用点进编辑页才知道"这个号是干嘛的"。
            // 灰色小字 + 最多两行，压住高度；颜色跟金色等宽的密码拉开差别。
            if (entry.note.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    entry.note,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = C.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }

            if (entry.hasTotp) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (code == null) L.t("components.7") else formatCode(code),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (code == null) C.Danger else C.WarmBlack
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "$remain",
                        fontSize = 11.5.sp,
                        color = if (urgent) C.Warning else C.Muted
                    )
                    Spacer(Modifier.width(6.dp))
                    // 剩余时间条：越短越红，避免复制到一个马上作废的码
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(3.dp)
                            .background(C.LineSoft, RoundedCornerShape(2.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    if (entry.period > 0) remain.toFloat() / entry.period else 1f
                                )
                                .height(3.dp)
                                .background(
                                    if (urgent) C.Warning else C.Octo,
                                    RoundedCornerShape(2.dp)
                                )
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { if (code != null) onCopyCode(code) },
                        enabled = code != null,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
                    ) {
                        Text(
                            L.t("components.8"),
                            fontSize = 12.5.sp,
                            color = if (code == null) C.Line else C.OctoDark
                        )
                    }
                }
            }
        }
    }
}

/** 6 位码显示成 "483 920"，更好读；8 位也按 3+ 拆分。 */
fun formatCode(code: String): String {
    if (code.length < 6) return code
    val mid = code.length / 2
    return code.substring(0, mid) + " " + code.substring(mid)
}

/**
 * 卡片角上的小图标按钮。
 *
 * 用 36dp 触控区而不是 Material 默认的 48dp —— 右上角要并排放两个，
 * 48dp 会挤掉账号名的宽度。36dp 仍在可点范围内，手指不会点空。
 */
@Composable
private fun IconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
    }
}
