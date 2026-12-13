package com.zhangyuanquan.safebox.core

import androidx.compose.runtime.mutableStateOf

/**
 * 界面文案词典。和配色 C 同一个模式：全局单例、切换即热更新。
 *
 * lang 用 mutableStateOf：界面在组合期读 L.t/L.f，天然订阅了这个状态，
 * 切语言时正在显示的页面会立即重画——不需要重启、不需要重建 Activity。
 *
 * 兜底顺序：当前语言 → 中文 → 直接回显 key。
 * 宁可漏翻一个词显示成 key，也不让界面出现空白。
 */
object L {
    val lang = mutableStateOf("zh")

    fun use(key: String) {
        lang.value = if (key == "en") "en" else "zh"
    }

    /** 词条文本。args 为空时不做替换，%N$s 原样显示（防误伤含 % 的词条）。 */
    fun t(key: String): String =
        (if (lang.value == "en") Dict.EN[key] else Dict.ZH[key])
            ?: Dict.ZH[key]
            ?: key

    /** 带参数词条：模板里的 %1$s、%2$s 依次换成实参。 */
    fun f(key: String, vararg args: Any?): String {
        var s = t(key)
        for (i in args.indices) {
            s = s.replace("%" + (i + 1) + "\u0024s", args[i].toString())
        }
        return s
    }
}
