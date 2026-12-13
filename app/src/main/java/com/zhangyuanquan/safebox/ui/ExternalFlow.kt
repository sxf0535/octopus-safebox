package com.zhangyuanquan.safebox.ui

import java.util.concurrent.atomic.AtomicInteger

/**
 * 我们自己拉起的系统界面（文件选择器、系统设置页）。
 *
 * 这些界面会让 Activity 走 onStop，但用户并没有「离开 App」，只是在选文件。
 * 「立即锁定」在外部界面盖在上面期间跳过（onStop 豁免），回来时只给 [GRACE_MS] 宽限；
 * 定时锁不豁免 —— 备份页状态已提升到 RootScreen，锁定不再丢生成好的备份。
 *
 * 用法：launch 之前 [begin]，结果回调里 [end]；回到前台时 MainActivity 会 [reset]。
 */
object ExternalFlow {
    /**
     * 「立即」档走外部界面时的宽限上限。
     * 正常选个文件用不了这么久；从系统界面直接按 Home、过了很久才回来的，
     * 不能再拿「刚才在选文件」当借口不锁。
     */
    const val GRACE_MS = 60_000L

    private val depth = AtomicInteger(0)

    /** 这次离开前台期间，是否拉起过外部界面。 */
    @Volatile
    var touched: Boolean = false
        private set

    /** 此刻是否有外部界面盖在上面。 */
    val active: Boolean get() = depth.get() > 0

    fun begin() {
        touched = true
        depth.incrementAndGet()
    }

    fun end() {
        depth.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    /** 回到前台时清零，防止回调没回来时一直卡着。 */
    fun reset() {
        depth.set(0)
        touched = false
    }
}
