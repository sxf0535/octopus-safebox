package com.zhangyuanquan.safebox

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import com.zhangyuanquan.safebox.core.BiometricKey
import com.zhangyuanquan.safebox.core.Settings
import com.zhangyuanquan.safebox.core.VaultManager
import com.zhangyuanquan.safebox.ui.C
import com.zhangyuanquan.safebox.ui.ExternalFlow
import com.zhangyuanquan.safebox.ui.RootScreen
import com.zhangyuanquan.safebox.ui.SafeboxTheme
import java.io.File

/**
 * 用 FragmentActivity 而不是 ComponentActivity：BiometricPrompt 1.1.0 需要它。
 */
class MainActivity : FragmentActivity() {

    private lateinit var vm: VaultManager
    private lateinit var bio: BiometricKey
    private lateinit var settings: Settings

    /** 离开前台的时间点，用来判断是否该自动锁定 */
    private var pausedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 强制浅色系统栏（深色图标）。
        // 不指定的话，enableEdgeToEdge() 会跟随系统深色模式走；
        // 实际图标颜色由 RootScreen 按当前色系切换。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        // 全程防截屏：截图、录屏、最近任务缩略图全是黑的。
        // 代价是自己也没法截图排障，这是密码类应用必须付的账。
        // 只有 debug 包允许关掉（BuildConfig.SECURE_SCREEN），用于 README 截图和复现问题。
        if (BuildConfig.SECURE_SCREEN) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }

        bio = BiometricKey(this)
        settings = Settings(this)
        com.zhangyuanquan.safebox.core.L.use(settings.lang)
        vm = VaultManager(File(filesDir, "vault"))
        vm.init()

        // 建窗之后、首帧之前就把色板定下来：
        // 在 Composition 里改会被推迟一帧，深色用户会先看到一眼米黄。
        C.use(settings.theme)
        window.setBackgroundDrawable(ColorDrawable(C.Cream.toArgb()))

        setContent {
            SafeboxTheme {
                RootScreen(
                    vm = vm,
                    bio = bio,
                    settings = settings,
                    activity = this@MainActivity
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        pausedAt = SystemClock.elapsedRealtime()
    }

    /**
     * 「立即锁定」用 onStop 而不是 onPause。
     * 因为指纹验证框、系统对话框只会让 Activity 暂停不会停止，
     * 用 onPause 会导致刚用指纹解开、框一关又立刻锁上。
     */
    override fun onStop() {
        super.onStop()
        // 停在系统文件选择器 / 系统设置页上时不算「离开 App」，否则刚生成的备份文本会被锁掉
        if (settings.autoLockMs == Settings.IMMEDIATE && !ExternalFlow.active) {
            vm.lock()
        }
    }

    override fun onResume() {
        super.onResume()
        val wasExternal = ExternalFlow.touched
        ExternalFlow.reset()
        if (pausedAt > 0L) {
            val away = SystemClock.elapsedRealtime() - pausedAt
            val shouldLock = if (settings.autoLockMs == Settings.IMMEDIATE) {
                // 非外部界面离开时 onStop 已经锁过；走过外部界面只给一段宽限，
                // 从系统选择器直接按 Home、几小时后回来的照样锁
                wasExternal && away >= ExternalFlow.GRACE_MS
            } else {
                // 定时档不再整段豁免外部界面：离开够久就锁。
                // 备份页状态已提升，锁定不会丢生成好的备份文本
                away >= settings.autoLockMs
            }
            if (shouldLock) vm.lock()
        }
        pausedAt = 0L
    }
}
