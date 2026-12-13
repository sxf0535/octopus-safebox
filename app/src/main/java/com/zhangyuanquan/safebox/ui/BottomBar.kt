package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.R

/**
 * 一级标签。
 *
 * 之前「验证码」是顶栏上一个 21dp 的小盾牌，夹在标题和另外三个图标中间 ——
 * 用户根本不会往那里看，于是以为没有这个功能。放开到一级标签才合理：
 * 验证器和密码管理器本来就该是同级的两个轴。
 */
enum class MainTab { VAULT, CODES, BACKUP, SETTINGS }

/**
 * 底部导航，中间凸起的章鱼按钮是全局「新增」。
 *
 * 凸起按钮外面套了一圈与底栏同色的白环：没有这圈环，圆和底栏的接缝处会显脏。
 * 白环同时把顶部分隔线遮掉一小段，形成"从栏里长出来"的观感。
 */
@Composable
fun BottomBar(
    current: MainTab,
    onSelect: (MainTab) -> Unit,
    onAdd: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth().background(C.Card)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(C.LineSoft)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 1.dp)
                .height(58.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TabItem(
                label = L.t("bottombar.0"),
                selected = current == MainTab.VAULT,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(MainTab.VAULT) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_key),
                        contentDescription = null,
                        tint = tabTint(current == MainTab.VAULT),
                        modifier = Modifier.size(21.dp)
                    )
                }
            )

            TabItem(
                label = L.t("bottombar.1"),
                selected = current == MainTab.CODES,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(MainTab.CODES) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = null,
                        tint = tabTint(current == MainTab.CODES),
                        modifier = Modifier.size(21.dp)
                    )
                }
            )

            // 中间留给凸起按钮，这一格不接收点击
            Spacer(Modifier.weight(1f))

            TabItem(
                label = L.t("bottombar.2"),
                selected = current == MainTab.BACKUP,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(MainTab.BACKUP) },
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        tint = tabTint(current == MainTab.BACKUP),
                        modifier = Modifier.size(20.dp)
                    )
                }
            )

            TabItem(
                label = L.t("bottombar.3"),
                selected = current == MainTab.SETTINGS,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(MainTab.SETTINGS) },
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        tint = tabTint(current == MainTab.SETTINGS),
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }

        // 凸起的新增按钮：向上偏移 15dp，正好长出栏顶
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-15).dp)
                .size(64.dp)
                .background(C.Card, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(C.OctoBtn, CircleShape)
                    .clickable(onClick = onAdd),
                contentAlignment = Alignment.Center
            ) {
                Octopus(size = 38.dp)
            }
        }
    }
}

private fun tabTint(selected: Boolean): Color = if (selected) C.Gold else C.Muted

/** 一个标签格：图标在上、文字在下，选中时整体转金色。 */
@Composable
private fun TabItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            fontSize = 10.5.sp,
            color = tabTint(selected),
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
    }
}
