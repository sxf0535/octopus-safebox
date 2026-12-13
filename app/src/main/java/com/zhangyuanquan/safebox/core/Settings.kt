package com.zhangyuanquan.safebox.core

import android.content.Context

/**
 * 少量非敏感设置。全部走 SharedPreferences，不放任何密钥或密码。
 * 指纹是否启用不在这里存 —— 它的真实状态由"有没有包裹过的 DEK"决定，
 * 再存一个布尔值只会多出一处可能对不上的地方。
 */
class Settings(ctx: Context) {

    companion object {
        const val IMMEDIATE = 0L
        const val THIRTY_SECONDS = 30_000L
        const val ONE_MINUTE = 60_000L
        const val FIVE_MINUTES = 300_000L

        /** 文案放的是词典 key（Settings/Theme 的值是类加载时求值的 eager val，
         *  在这里调 L.t 会把语言烤死）；渲染方负责 L.t(label)。 */
        val AUTO_LOCK_OPTIONS = listOf(
            IMMEDIATE to "opt.immediate",
            THIRTY_SECONDS to "opt.30s",
            ONE_MINUTE to "opt.1m",
            FIVE_MINUTES to "opt.5m"
        )

        /**
         * 页面切换动效。跟手侧滑不属于这里 —— 它是手势反馈，不是可选装饰。
         *
         * 默认用 push：只有它是「两页都不透明、始终盖满屏幕」的转场。
         * 靠透明度做的转场（fade / zoom）在中途会露出底下那一层，
         * 子页面叠在标签页上时看起来就是"闪了一下主页"。
         */
        const val ANIM_PUSH = "push"
        const val ANIM_SLIDE = "slide"
        const val ANIM_FADE = "fade"
        const val ANIM_ZOOM = "zoom"
        const val ANIM_UP = "up"
        const val ANIM_NONE = "none"

        val PAGE_ANIM_OPTIONS = listOf(
            ANIM_PUSH to "anim.push",
            ANIM_SLIDE to "anim.slide",
            ANIM_FADE to "anim.fade",
            ANIM_ZOOM to "anim.zoom",
            ANIM_UP to "anim.up",
            ANIM_NONE to "anim.none"
        )
    }

    private val sp = ctx.getSharedPreferences("safebox_settings", Context.MODE_PRIVATE)

    /** 离开前台多久后自动锁定。默认 1 分钟。 */
    var autoLockMs: Long
        get() = sp.getLong("autoLockMs", ONE_MINUTE)
        set(v) = sp.edit().putLong("autoLockMs", v).apply()

    /**
     * 上次成功把备份存成文件的时间（0 = 从没备份过）。
     * 这是全 App 最该被记住的一个数字：忘了主密码只是打不开，没有备份是**永远没了**。
     */
    var lastBackupAt: Long
        get() = sp.getLong("lastBackupAt", 0L)
        set(v) = sp.edit().putLong("lastBackupAt", v).apply()

    /** 界面语言："zh" / "en"。 */
    var lang: String
        get() = sp.getString("lang", "zh") ?: "zh"
        set(v) = sp.edit().putString("lang", v).apply()

    /** 页面切换动效，见 PAGE_ANIM_OPTIONS。 */
    var pageAnim: String
        get() = sp.getString("pageAnim", ANIM_PUSH) ?: ANIM_PUSH
        set(v) = sp.edit().putString("pageAnim", v).apply()

    /**
     * 配色。key 与 ui/Palettes 里的一致：cream / light / dark / sage。
     * 存 key 而不是索引，以后加色系或调顺序都不会把用户的选择搞错。
     */
    var theme: String
        get() = sp.getString("theme", "cream") ?: "cream"
        set(v) = sp.edit().putString("theme", v).apply()
}
