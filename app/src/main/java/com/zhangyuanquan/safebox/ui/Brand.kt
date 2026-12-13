package com.zhangyuanquan.safebox.ui

import androidx.compose.ui.graphics.Color

/**
 * 平台 → 品牌色 + 一个字符的图标。
 *
 * 刻意不引入图片资源：一是省体积，二是图标包一旦缺某个平台就变成一堆问号。
 * 用「品牌色方块 + 首字」反而不会认错，而且任何新平台都能立刻有样子。
 *
 * 中文键用「包含」而不是相等 —— 旧版是精确匹配 `银行`，
 * 结果「招商银行」「工商银行」全落到默认文件夹图标上了；
 * 英文键按词边界匹配，免得「Gemini」里的 mi 被当成小米。
 */
data class Brand(val color: Color, val glyph: String)

object Brands {

    private val DEFAULT = Brand(Color(0xFFD9A43A), "")

    private val TABLE: List<Pair<List<String>, Brand>> = listOf(
        listOf("微信", "wechat", "weixin") to Brand(Color(0xFF07C160), "微"),
        listOf("qq") to Brand(Color(0xFF12B7F5), "Q"),
        listOf("淘宝", "taobao", "天猫", "tmall") to Brand(Color(0xFFFF5000), "淘"),
        listOf("支付宝", "alipay") to Brand(Color(0xFF1677FF), "支"),
        listOf("京东", "jd") to Brand(Color(0xFFE1251B), "京"),
        listOf("拼多多", "pdd") to Brand(Color(0xFFE02E24), "拼"),
        listOf("美团", "meituan") to Brand(Color(0xFFFFC300), "美"),
        listOf("抖音", "douyin", "tiktok") to Brand(Color(0xFF161823), "抖"),
        listOf("微博", "weibo") to Brand(Color(0xFFE6162D), "微"),
        listOf("github") to Brand(Color(0xFF24292F), "G"),
        listOf("gitlab", "gitee") to Brand(Color(0xFFFC6D26), "G"),
        listOf("谷歌", "google", "gmail") to Brand(Color(0xFF4285F4), "G"),
        listOf("微软", "microsoft", "outlook", "hotmail") to Brand(Color(0xFF0078D4), "M"),
        listOf("苹果", "apple", "icloud") to Brand(Color(0xFF333333), "A"),
        listOf("邮箱", "mail", "163", "126", "qq邮箱") to Brand(Color(0xFFD44638), "邮"),
        listOf("银行", "bank", "招行", "工行", "建行", "农行", "中行", "交行", "邮储") to
            Brand(Color(0xFFC8102E), "银"),
        listOf("小米", "mi", "xiaomi") to Brand(Color(0xFFFF6900), "米"),
        listOf("华为", "huawei") to Brand(Color(0xFFCF0A2C), "华"),
        listOf("阿里", "aliyun", "ali") to Brand(Color(0xFFFF6A00), "阿"),
        listOf("腾讯", "tencent") to Brand(Color(0xFF0052D9), "腾"),
        listOf("百度", "baidu") to Brand(Color(0xFF2932E1), "百"),
        listOf("网易", "netease") to Brand(Color(0xFFDE0E1E), "网"),
        listOf("滴滴", "didi") to Brand(Color(0xFFFF7C1A), "滴"),
        listOf("steam") to Brand(Color(0xFF171A21), "S"),
        listOf("b站", "bilibili", "哔哩") to Brand(Color(0xFFFB7299), "B")
    )

    /** 平台名 → 品牌样式。匹配不到就给暖金 + 首字，依然好看。 */
    fun of(platform: String): Brand {
        val p = platform.lowercase().trim()
        if (p.isEmpty()) return DEFAULT.copy(glyph = "?")

        for ((keys, brand) in TABLE) {
            for (k in keys) {
                if (hits(p, k)) return brand
            }
        }
        // 兜底：用第一个字当图标
        return Brand(DEFAULT.color, platform.trim().take(1))
    }

    /**
     * 中文键用「包含」：招商银行要命中「银行」。
     * 英文键按词边界：「京东金融」里的 jd 前后都不是英文字母数字，算命中；
     * 「Gemini」里的 mi 夹在字母中间，不算 —— 否则会显示成小米。
     */
    private fun hits(p: String, k: String): Boolean {
        if (!k.all { it.code < 128 }) return p.contains(k)
        var i = p.indexOf(k)
        while (i >= 0) {
            val beforeOk = i == 0 || !isAsciiWordChar(p[i - 1])
            val end = i + k.length
            val afterOk = end == p.length || !isAsciiWordChar(p[end])
            if (beforeOk && afterOk) return true
            i = p.indexOf(k, i + 1)
        }
        return false
    }

    private fun isAsciiWordChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
}
