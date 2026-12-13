package com.zhangyuanquan.safebox.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zhangyuanquan.safebox.R

/**
 * 小章鱼。用的是旧版 mascot.svg 那只 —— 像素风，薄荷绿身体、金黄大眼、深绿描边。
 *
 * 这里贴 PNG 而不是继续用 Canvas 画：PNG 是从原始 SVG 的 945 个像素块**逐个矩形**
 * 渲染出来的（见 tools/render_octopus.py），所以和原版的像素位置完全一致。
 * 用 Canvas 重画只能画个"大致像"，做不到同一只章鱼。
 *
 * 它只在空态、FAB、锁屏这类地方出现，绝不放在密码旁边抢注意力。
 */
@Composable
fun Octopus(
    size: Dp = 96.dp,
    modifier: Modifier = Modifier,
    // 旧版有"睡觉"表情；现在这套 PNG 只有睁眼帧，保留参数不破坏调用方
    @Suppress("UNUSED_PARAMETER") sleepy: Boolean = false
) {
    Image(
        painter = painterResource(R.drawable.octopus),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}
