package com.zhangyuanquan.safebox.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 一套色系的全部颜色。
 *
 * 字段名沿用 App 里已经在用的叫法（Cream / Card / Gold …），
 * 实现上对齐 jianyueui 的设计 token：paper / surface / ink / accent / rule / 语义色。
 *
 * 为什么不是一个 object 里的常量：换肤要能实时生效。
 * 常量改不了，只能重启；这里把 palette 放进 snapshot state，
 * 所有 `C.xxx` 的读取都会被 Compose 追踪，改一下全 App 重画。
 */
data class Palette(
    /** 内部 key，存进 SharedPreferences */
    val key: String,
    /** 设置页显示的名字 */
    val label: String,
    /** 深色系：状态栏图标要反色 */
    val isDark: Boolean,

    /** 画布：整个页面的底色 */
    val paper: Color,
    /** 卡片/面板：抬起来的那一层 */
    val surface: Color,
    /** 次面：磁贴、凹陷格子、占位块 */
    val surface2: Color,

    /** 正文 */
    val ink: Color,
    /** 次要正文（标题旁的解释） */
    val ink2: Color,
    /** 说明文字、占位符 */
    val ink3: Color,

    /** 强调：主色、可点文字、实心按钮 */
    val accent: Color,
    /** 按下态 / 深一档 */
    val accentDeep: Color,
    /** 实心强调底上的前景。金色底配白字只有 2.25:1，必须是深色 */
    val onAccent: Color,
    /** 浅强调底：选中胶囊、主按钮的替换底色 */
    val accentSoft: Color,
    /** 强调描边 */
    val accentLine: Color,

    /** 分割线与描边 */
    val rule: Color,
    /** 更浅的分割线（卡片内部） */
    val ruleSoft: Color,

    /** 验证/提醒 */
    val warn: Color,
    val warnSoft: Color,
    /** 提醒条上的字 */
    val warnInk: Color,

    /** 正常/成功 */
    val ok: Color,
    val okSoft: Color,

    /** 危险 */
    val bad: Color,
    val badSoft: Color,

    /** 章鱼 */
    val octo: Color,
    val octoDark: Color,
    val octoLight: Color,
    val octoEye: Color,
    /** 底部凸起那颗章鱼按钮的底 */
    val octoBtn: Color,

)

/**
 * 四个色系，取自 jianyueui 的 tokens.css：
 * 浅色（冷白）/ 深色（千问式四层）/ 米色（暖）/ 翠绿（饱和绿画布）。
 *
 * 和原样式表唯一的偏离：**米色保留暖金强调色**。
 * 技能里米色用的是蓝 #345DE3，理由是暖金色相与 warn 撞车、白字对比只有 2.25:1。
 * 后一条我照单接受 —— 但解法不是换成蓝，而是把「金底上的字」改成深棕
 * （#3A3226 on #D9A43A ≈ 5.5:1），这跟技能自己在翠绿主题里的做法一致
 * （鲜绿底 + 深绿字）。前一条是取舍：这个 App 用了十几个版本的暖金，
 * 换掉它等于换了个 App。撞色的代价是「剩余 3 秒」那行琥珀色和金色接近，
 * 但它旁边永远跟着一条红色进度条，够区分。
 */
object Palettes {

    val CREAM = Palette(
        key = "cream", label = "palette.cream", isDark = false,
        paper = Color(0xFFFDF6E3),
        surface = Color(0xFFFFFBF2),
        surface2 = Color(0xFFF8EEDC),
        ink = Color(0xFF3A3226),
        ink2 = Color(0xFF6B6051),
        ink3 = Color(0xFF6E6353),
        accent = Color(0xFFD9A43A),
        accentDeep = Color(0xFFBF8D2A),
        onAccent = Color(0xFF3A3226),
        accentSoft = Color(0xFFFBF0D4),
        accentLine = Color(0xFFEAD9AE),
        rule = Color(0xFFE8DEC6),
        ruleSoft = Color(0xFFF1EAD8),
        warn = Color(0xFF96620A),
        warnSoft = Color(0xFFFBF1DA),
        warnInk = Color(0xFF8A6A1E),
        ok = Color(0xFF167A57),
        okSoft = Color(0xFFE9F2EC),
        bad = Color(0xFFC0392B),
        badSoft = Color(0xFFFBEAE7),
        octo = Color(0xFF2FD05F),
        octoDark = Color(0xFF14853C),
        octoLight = Color(0xFF7DF2A0),
        octoEye = Color(0xFFFFD75E),
        octoBtn = Color(0xFFF7DFA8)
    )

    val LIGHT = Palette(
        key = "light", label = "palette.light", isDark = false,
        paper = Color(0xFFF6F8FA),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFEEF1F5),
        ink = Color(0xFF14171C),
        ink2 = Color(0xFF5A6470),
        ink3 = Color(0xFF656D79),
        accent = Color(0xFF345DE3),
        accentDeep = Color(0xFF274BC3),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFEDF1FE),
        accentLine = Color(0xFFCDD8FF),
        rule = Color(0xFFDCE2EA),
        ruleSoft = Color(0xFFEDF0F4),
        warn = Color(0xFF96620A),
        warnSoft = Color(0xFFFFF6E8),
        warnInk = Color(0xFF7A5108),
        ok = Color(0xFF167A57),
        okSoft = Color(0xFFEAF4EF),
        bad = Color(0xFFC0392B),
        badSoft = Color(0xFFFBEDEB),
        octo = Color(0xFF2FD05F),
        octoDark = Color(0xFF14853C),
        octoLight = Color(0xFF7DF2A0),
        octoEye = Color(0xFFFFD75E),
        octoBtn = Color(0xFFEDF1FE)
    )

    val DARK = Palette(
        key = "dark", label = "palette.dark", isDark = true,
        paper = Color(0xFF181819),
        surface = Color(0xFF2E2E2E),
        surface2 = Color(0xFF1A1A1B),
        ink = Color(0xFFF2F2F3),
        ink2 = Color(0xFFB0B2B4),
        ink3 = Color(0xFF96979A),
        accent = Color(0xFF6B8CFF),
        accentDeep = Color(0xFF8AA4FF),
        onAccent = Color(0xFF101318),
        accentSoft = Color(0xFF232A45),
        accentLine = Color(0xFF3B477A),
        // 比技能给的 #333334 提一档：卡片本身是 #2E2E2E，
        // 原值贴在卡片上几乎看不出输入框的边
        rule = Color(0xFF3C3C3E),
        ruleSoft = Color(0xFF262627),
        warn = Color(0xFFE0A64B),
        warnSoft = Color(0xFF332817),
        warnInk = Color(0xFFE0A64B),
        ok = Color(0xFF4FBF8B),
        okSoft = Color(0xFF173026),
        bad = Color(0xFFF0705F),
        badSoft = Color(0xFF3A211D),
        octo = Color(0xFF2FD05F),
        octoDark = Color(0xFF14853C),
        octoLight = Color(0xFF7DF2A0),
        octoEye = Color(0xFFFFD75E),
        octoBtn = Color(0xFF232A45)
    )

    val SAGE = Palette(
        key = "sage", label = "palette.sage", isDark = false,
        paper = Color(0xFFA8E8C2),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFD4F0DF),
        ink = Color(0xFF1B3225),
        ink2 = Color(0xFF3D5A48),
        ink3 = Color(0xFF45604E),
        accent = Color(0xFF2A52C9),
        accentDeep = Color(0xFF1F3FA8),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFE7EDFC),
        accentLine = Color(0xFFC2CFF3),
        rule = Color(0xFFA4D6B9),
        ruleSoft = Color(0xFFCDEBDA),
        warn = Color(0xFF96620A),
        warnSoft = Color(0xFFFBF0DC),
        warnInk = Color(0xFF7A5108),
        ok = Color(0xFF167A57),
        okSoft = Color(0xFFE4F0E7),
        bad = Color(0xFFC0392B),
        badSoft = Color(0xFFF8E8E5),
        // 装饰块取用户给的绿色文件夹取样色；画布已经是绿的了，章鱼得再亮一档
        octo = Color(0xFF29D46E),
        octoDark = Color(0xFF15BB58),
        octoLight = Color(0xFF6FE39A),
        octoEye = Color(0xFFFFD75E),
        octoBtn = Color(0xFFC9F0D8)
    )

    val ALL = listOf(CREAM, LIGHT, DARK, SAGE)

    fun of(key: String?): Palette = when (key) {
        LIGHT.key -> LIGHT
        DARK.key -> DARK
        SAGE.key -> SAGE
        else -> CREAM
    }
}

/**
 * 全局色板代理。
 *
 * 所有界面写的一直是 `C.Cream`、`C.Gold` 这些名字，换肤时一行都不用改 ——
 * 因为每个属性都是 `get() = palette.xxx`，读的是 snapshot state，
 * palette 一变，读过它的组合就自动重画。
 */
object C {
    var palette by mutableStateOf(Palettes.CREAM)
        private set

    /** 切色系。key 见 Palettes.ALL。 */
    fun use(key: String?) {
        val p = Palettes.of(key)
        if (p != palette) palette = p
    }

    /** 画布：整个应用的底色，也是启动窗口的背景 */
    val Cream: Color get() = palette.paper

    /** 卡片：所有内容块 */
    val Card: Color get() = palette.surface

    /** 次面：磁贴、凹陷格 */
    val Card2: Color get() = palette.surface2

    /** 主色：可点文字、实心按钮 */
    val Gold: Color get() = palette.accent

    /** 按下态的主色 */
    val GoldDeep: Color get() = palette.accentDeep

    /** 主色实心块上的字 */
    val OnGold: Color get() = palette.onAccent

    /** 浅主色底：选中胶囊 */
    val Soft: Color get() = palette.accentSoft

    /** 主色描边 */
    val SoftLine: Color get() = palette.accentLine

    /** 正文 */
    val WarmBlack: Color get() = palette.ink

    /** 次要正文 */
    val Ink2: Color get() = palette.ink2

    /** 次要灰：说明文字、占位符 */
    val Muted: Color get() = palette.ink3

    /** 分割线与描边 */
    val Line: Color get() = palette.rule

    /** 更浅的分割线（卡片内部） */
    val LineSoft: Color get() = palette.ruleSoft

    /** 危险色：删除、错误提示 */
    val Danger: Color get() = palette.bad

    /** 危险浅底 */
    val DangerSoft: Color get() = palette.badSoft

    /** 正常/成功 */
    val Ok: Color get() = palette.ok
    val OkSoft: Color get() = palette.okSoft

    /** 提醒条底色与文字 */
    val WarnSoft: Color get() = palette.warnSoft
    val WarnInk: Color get() = palette.warnInk

    /** 章鱼身体 */
    val Octo: Color get() = palette.octo

    /** 章鱼暗部（腿的阴影、描边） */
    val OctoDark: Color get() = palette.octoDark

    /** 章鱼高光 */
    val OctoLight: Color get() = palette.octoLight

    /** 章鱼眼睛（金黄） */
    val OctoEye: Color get() = palette.octoEye

    /** 底部凸起那颗章鱼按钮的底 */
    val OctoBtn: Color get() = palette.octoBtn

    /** 验证码即将过期时的提醒色 */
    val Warning: Color get() = palette.warn
}

/** M3 配色跟着走。绝大多数控件我们已经显式指定颜色，这里只兜默认值。 */
@Composable
private fun schemeOf(p: Palette) = if (p.isDark) {
    darkColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.ink,
        background = p.paper,
        onBackground = p.ink,
        surface = p.surface,
        onSurface = p.ink,
        surfaceVariant = p.surface2,
        onSurfaceVariant = p.ink3,
        outline = p.rule,
        outlineVariant = p.ruleSoft,
        error = p.bad,
        onError = p.paper
    )
} else {
    lightColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.ink,
        background = p.paper,
        onBackground = p.ink,
        surface = p.surface,
        onSurface = p.ink,
        surfaceVariant = p.surface2,
        onSurfaceVariant = p.ink3,
        outline = p.rule,
        outlineVariant = p.ruleSoft,
        error = p.bad,
        onError = Color(0xFFFFFFFF)
    )
}

private val typography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun SafeboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = schemeOf(C.palette),
        typography = typography,
        content = content
    )
}

/** 统一的卡片圆角（设计稿：卡片 16 / 输入框与按钮 14） */
val CardShape = RoundedCornerShape(16.dp)
val FieldShape = RoundedCornerShape(14.dp)
