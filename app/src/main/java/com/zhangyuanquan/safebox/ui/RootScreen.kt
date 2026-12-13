package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.zhangyuanquan.safebox.core.BiometricKey
import com.zhangyuanquan.safebox.core.Entry
import com.zhangyuanquan.safebox.core.Settings
import com.zhangyuanquan.safebox.core.VaultManager
import com.zhangyuanquan.safebox.core.VaultState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 子页面。**携带渲染所需的全部数据**，而不是靠外部变量。
 *
 * AnimatedContent 在过渡期间会同时渲染新旧两个界面。如果内容依赖外部可变状态，
 * 旧界面在动画途中就会渲染成"新状态"的样子，看起来像闪一下。
 */
private sealed interface SubPage {
    /** entry == null 表示新增 */
    data class Edit(
        val entry: Entry?,
        val prefillPlatform: String = "",
        val autoScan: Boolean = false,
        /** 从分组页进来的话，返回该回分组而不是首页 */
        val fromGroup: String? = null
    ) : SubPage

    data class Group(val platform: String) : SubPage
}

/**
 * 页面层级。只用来判断转场方向 —— 进入时新页从右边来，返回时从左边来。
 *
 * 没有它，分组页按返回箭头回到首页也会"从右边滑入"，方向正好反了。
 */
private val SubPage?.depth: Int
    get() = when (this) {
        null -> 0
        is SubPage.Group -> 1
        is SubPage.Edit -> if (fromGroup != null) 2 else 1
    }

/**
 * 根组件。页面切换由「保险箱状态 + 一级标签 + 子页面」三者共同决定。
 *
 * 三层结构，从下往上：
 *   1. 标签页 + 底栏（基础层）
 *   2. 子页面（覆盖层，从右侧滑入，自带同一条底栏）
 *   3. 系统栏留白（最外层的 statusBarsPadding）
 *
 * 两条硬保证：
 * - 状态一旦不是 UNLOCKED 立刻退回锁屏，不可能「锁了但还停在编辑页」；
 * - 子页面整屏不透明并盖住基础层，编辑到一半误触底部标签会先问一句再走。
 */
@Composable
fun RootScreen(
    vm: VaultManager,
    bio: BiometricKey,
    settings: Settings,
    activity: FragmentActivity
) {
    val state by vm.state.collectAsState()
    val entries by vm.entries.collectAsState()

    // 配色。写 SharedPreferences 是持久的，换 C 是让所有读它的界面重画。
    // 用 SideEffect 而不是直接写在组合里：组合期间写状态会额外触发一轮，
    // 首帧的颜色由 MainActivity 建窗时先定好，所以这里晚一帧看不出来。
    var themeKey by remember { mutableStateOf(settings.theme) }
    SideEffect { C.use(themeKey) }

    // 深色系下状态栏要反色，否则白底白字看不见（MainActivity 建窗时是按浅色设的）
    LaunchedEffect(C.palette.isDark) {
        val dark = C.palette.isDark
        androidx.core.view.WindowCompat.getInsetsController(
            activity.window,
            activity.window.decorView
        ).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    var tab by remember { mutableStateOf(MainTab.VAULT) }
    var sub by remember { mutableStateOf<SubPage?>(null) }
    var saving by remember { mutableStateOf(false) }

    /** 编辑页有没有改过。底部标签在子页面上也显示，所以离开前得确认一下。 */
    var editDirty by remember { mutableStateOf(false) }

    /** 编辑页正在扫码。取景要占满整屏，这时候底栏得让开。 */
    var scanning by remember { mutableStateOf(false) }

    /** 正在等用户确认「放弃修改」的那个跳转。 */
    var pendingNav by remember { mutableStateOf<(() -> Unit)?>(null) }

    /**
     * 刚被删掉、还在撤销窗口里的条目队列。
     * 单槽时连删两条会顶掉第一条的撤销；队列让每条各有自己的 10 秒。
     * Snackbar 显示最新一条，撤销也先恢复最新一条。
     */
    var pendingDeletes by remember { mutableStateOf<List<Pair<Entry, Long>>>(emptyList()) }

    /** 每次删除发一个递增号：过期时按号清理，不按 id（撤销后 10 秒内重删同一条会误杀新窗口） */
    var undoSeq by remember { mutableStateOf(0L) }

    /** 备份页草稿。挂在这里而不是 BackupScreen 里：切标签不丢生成好的备份。 */
    val backupDraft = remember { BackupDraft() }

    val scope = rememberCoroutineScope()

    // 侧滑跟手的位移量。
    // 用 Animatable 而不是普通 state：它内部有 mutatorMutex，
    // 拖动中连续 snapTo 会互相取消、只留最后一个，不会积压成延迟。
    val swipe = remember { Animatable(0f) }
    val screenW = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }

    /**
     * 所有「离开当前页」的动作都从这里过。
     * 编辑页手上有改动时先挂起，等用户点确认再执行，避免点错标签把刚填的丢了。
     */
    fun navigate(action: () -> Unit) {
        if (editDirty && sub is SubPage.Edit) pendingNav = action else action()
    }

    /** 退一层。返回键、返回箭头、侧滑手势全走这里，保证三条路行为一致。 */
    fun goBack() {
        when (val s = sub) {
            // 编辑页有改动时先问一句：系统返回键、侧滑、箭头三条路都在这里
            is SubPage.Edit -> navigate { sub = s.fromGroup?.let { SubPage.Group(it) } }
            is SubPage.Group -> sub = null
            null -> if (tab != MainTab.VAULT) tab = MainTab.VAULT
        }
    }

    fun selectTab(t: MainTab) = navigate {
        tab = t
        sub = null
    }

    /** 底部章鱼：在哪个页面按都能新增，分组页里会自动带上平台名。 */
    fun addNew() = navigate {
        val g = when (val s = sub) {
            is SubPage.Group -> s.platform
            is SubPage.Edit -> s.fromGroup
            null -> null
        }
        sub = SubPage.Edit(null, prefillPlatform = g.orEmpty(), fromGroup = g)
    }

    // 打开子页面时把位移归零。
    // 上一次手势被系统打断（来电、切后台）时 onRelease 不会回调，
    // 残留的位移会让新打开的那一页永远歪在右边 —— 只在这一刻清，不能清在最外层，
    // 否则侧滑返回时那一页会从屏幕外"跳"回原位。
    LaunchedEffect(sub != null) {
        if (sub != null) swipe.snapTo(0f)
    }

    LaunchedEffect(state) {
        if (state != VaultState.UNLOCKED) {
            // 重新解锁后回到密码页，不保留上次停在哪 —— 否则解锁后可能直接落在设置页
            tab = MainTab.VAULT
            sub = null
            saving = false
            pendingDeletes = emptyList()
            editDirty = false
            pendingNav = null
            // 锁定只抹口令；生成好的密文备份、选好的文件留在草稿里——
            // 那些本来就是加密内容，重新解锁后还能接着用
            backupDraft.clearSecrets()
        }
    }

    // 只要不是停在编辑页，就不该再有"未保存"这回事。
    // 退出动画期间编辑页还在组合里，所以这里必须由叶子页自己报告状态。
    LaunchedEffect(sub) {
        if (sub !is SubPage.Edit) {
            editDirty = false
            scanning = false
        }
    }

    fun undoDelete() {
        val last = pendingDeletes.lastOrNull() ?: return
        pendingDeletes = pendingDeletes.dropLast(1)
        scope.launch {
            val r = vm.upsert(last.first)
            if (r.isFailure) {
                // 撤销失败必须说出来：Snackbar 已经消失，再不说这条就真没了
                android.widget.Toast.makeText(
                    activity,
                    L.t("rootscreen.0") + (r.exceptionOrNull()?.message ?: L.t("rootscreen.1")),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /**
     * 删除走「先删、留 10 秒撤销」。
     * @param leaveEditor 从编辑页删要退回上一层；从分组页删卡片则要留在分组页，
     *                    否则删一条就被踢回首页，得重新点进来。
     * @param backTo 离开编辑页后落在哪：从分组进来的回分组，而不是首页。
     */
    fun removeEntry(e: Entry, leaveEditor: Boolean = true, backTo: SubPage? = null) {
        scope.launch {
            val r = vm.delete(e.id)
            if (r.isFailure) {
                android.widget.Toast.makeText(
                    activity,
                    r.exceptionOrNull()?.message ?: L.t("rootscreen.2"),
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            if (leaveEditor) sub = backTo
            val token = undoSeq + 1
            undoSeq = token
            pendingDeletes = pendingDeletes + (e to token)
            delay(10_000)
            pendingDeletes = pendingDeletes.filterNot { it.second == token }
        }
    }

    // 系统返回键 / 手势返回：逐层退回，最后从非首页标签退回密码页。
    // 没有这一段，在编辑页按返回会直接退出 App —— 用户会以为数据白填了。
    BackHandler(
        enabled = state == VaultState.UNLOCKED && (sub != null || tab != MainTab.VAULT)
    ) {
        goBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(C.Cream)
            // targetSdk 35 起 edge-to-edge 是强制的，页面会一直画到状态栏底下。
            // 在这里一次性让出状态栏，各页面就不必各自处理，也不会漏掉某一页。
            .statusBarsPadding()
            // 同理：edge-to-edge 下 adjustResize 不再裁窗口，键盘会直接盖住输入框。
            // 统一在最外层让出键盘高度，配合各页的 verticalScroll 就能滚到可见。
            .imePadding()
    ) {
        when (state) {
            VaultState.LOADING -> LoadingScreen()

            VaultState.NEED_SETUP -> SetupScreen(vm)

            VaultState.LOCKED -> LockScreen(vm, bio, activity)

            VaultState.UNLOCKED -> {
                // ---------- 基础层：标签页 + 底栏 ----------
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                // 标签之间是平级关系，横滑会让人以为有层级，只做淡入淡出
                                fadeIn(tween(170)) togetherWith fadeOut(tween(110))
                            },
                            label = "tab"
                        ) { t ->
                            when (t) {
                                MainTab.VAULT -> HomeScreen(
                                    entries = entries,
                                    settings = settings,
                                    // 子页面盖在上面时基础层不弹撤销条，否则两层各弹一个
                                    undoEntry = if (sub == null) pendingDeletes.lastOrNull()?.first else null,
                                    onUndoDelete = { undoDelete() },
                                    onLock = { vm.lock() },
                                    onOpen = { sub = SubPage.Edit(it) },
                                    onOpenGroup = { sub = SubPage.Group(it) },
                                    onGoBackup = { tab = MainTab.BACKUP }
                                )

                                MainTab.CODES -> CodeScreen(
                                    entries = entries,
                                    onOpen = { sub = SubPage.Edit(it) },
                                    onScanAdd = { sub = SubPage.Edit(null, autoScan = true) },
                                    onManualAdd = { sub = SubPage.Edit(null) }
                                )

                                MainTab.BACKUP -> BackupScreen(
                                    vm = vm,
                                    entries = entries,
                                    settings = settings,
                                    draft = backupDraft,
                                    onLock = { vm.lock() }
                                )

                                MainTab.SETTINGS -> SettingsScreen(
                                    vm = vm,
                                    bio = bio,
                                    activity = activity,
                                    settings = settings,
                                    theme = themeKey,
                                    onThemeChange = {
                                        themeKey = it
                                        settings.theme = it
                                        // 立刻换色板。不能只靠上面的 SideEffect：themeKey 是在子页面里被读到的，
                                        // 点色块时 RootScreen 自身不会重画，SideEffect 不会重新执行，
                                        // 颜色要等到下次重画甚至重启才会变。
                                        C.use(it)
                                    },
                                    onLock = { vm.lock() }
                                )
                            }
                        }
                    }

                    BottomBar(
                        current = tab,
                        onSelect = { selectTab(it) },
                        onAdd = { addNew() }
                    )
                }

                // ---------- 覆盖层：子页面 ----------
                AnimatedContent(
                    targetState = sub,
                    transitionSpec = { subTransition(settings.pageAnim) },
                    modifier = Modifier
                        .fillMaxSize()
                        // 有子页面时覆盖层自己垫一层底色。
                        // 关键：靠透明度做的转场（淡入、缩放）中途会半透明，
                        // 没有这层底色，下面那一页就会从中缝露出来 —— 也就是"闪一下主页"。
                        // sub 变回 null 时这层同步撤掉，返回时才能看见底下的列表。
                        .background(if (sub != null) C.Cream else Color.Transparent)
                        // 侧滑跟手：拖动时整页跟着手指右移并变淡，松手才决定返回还是回弹。
                        .then(
                            if (sub != null) {
                                Modifier.edgeSwipeFollow(
                                    onDrag = { x ->
                                        // 只跟到六成宽：拖满整屏会让页面飞出去，看着失控
                                        scope.launch {
                                            swipe.snapTo(x.coerceAtMost(screenW * 0.6f))
                                        }
                                    },
                                    onRelease = { x ->
                                        scope.launch {
                                            if (x > screenW * 0.28f) {
                                                // 先把页切掉，让转场接管，再让位移归零。
                                                // 顺序反过来的话，新页会带着旧位移从屏幕外跳进来，
                                                // 中途露出的正是底下的列表页（又一个"闪一下"）。
                                                goBack()
                                                swipe.animateTo(0f, tween(110))
                                            } else {
                                                swipe.animateTo(0f, tween(220))
                                            }
                                        }
                                    }
                                )
                            } else {
                                Modifier
                            }
                        )
                        .graphicsLayer {
                            translationX = swipe.value
                            // 拖得越远越淡，暗示"这一页正在离开"
                            alpha = (1f - (swipe.value / screenW) * 0.7f).coerceIn(0f, 1f)
                        },
                    label = "subpage"
                ) { current ->
                    if (current == null) {
                        // 透明占位：不铺背景、不接收点击
                        Box(Modifier.fillMaxSize())
                    } else {
                        Column(Modifier.fillMaxSize().background(C.Cream)) {
                            Box(Modifier.weight(1f)) {
                                when (current) {
                                    is SubPage.Group -> GroupScreen(
                                        platform = current.platform,
                                        entries = entries.filter {
                                            it.platform.ifBlank { L.t("rootscreen.3") } == current.platform
                                        },
                                        undoEntry = pendingDeletes.lastOrNull()?.first,
                                        onUndoDelete = { undoDelete() },
                                        onBack = { sub = null },
                                        onOpen = {
                                            sub = SubPage.Edit(it, fromGroup = current.platform)
                                        },
                                        onAddHere = {
                                            sub = SubPage.Edit(
                                                null,
                                                prefillPlatform = current.platform,
                                                fromGroup = current.platform
                                            )
                                        },
                                        onDelete = { removeEntry(it, leaveEditor = false) }
                                    )

                                    is SubPage.Edit -> EditScreen(
                                        initial = current.entry,
                                        prefillPlatform = current.prefillPlatform,
                                        autoScan = current.autoScan,
                                        vm = vm,
                                        saving = saving,
                                        onDirtyChange = { editDirty = it },
                                        onScanningChange = { scanning = it },
                                        onBack = { goBack() },
                                        onSave = { e ->
                                            saving = true
                                            scope.launch {
                                                val r = vm.upsert(e)
                                                saving = false
                                                if (r.isSuccess) {
                                                    editDirty = false
                                                    // 扫码新增完成后直接落在验证码页：
                                                    // 刚扫的码八成就是要来取码的，停在密码列表还得再点一次
                                                    if (sub == current && current.autoScan && e.hasTotp) {
                                                        tab = MainTab.CODES
                                                    }
                                                    // 保存期间用户可能已经返回或换了页，别把他弹回旧分组
                                                    if (sub == current) {
                                                        sub = current.fromGroup?.let { SubPage.Group(it) }
                                                    }
                                                } else {
                                                    android.widget.Toast.makeText(
                                                        activity,
                                                        r.exceptionOrNull()?.message ?: L.t("rootscreen.4"),
                                                        android.widget.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        },

                                        onDelete = if (current.entry != null) {
                                            { e ->
                                                removeEntry(
                                                    e,
                                                    backTo = current.fromGroup?.let { SubPage.Group(it) }
                                                )
                                            }
                                        } else {
                                            null
                                        }
                                    )
                                }
                            }

                            // 子页面沿用同一条一级标签栏。
                            // 代价是编辑页要多一道"放弃修改"的确认，但没有底栏时
                            // 每次想换个标签都得先退出、再点，反而更像两层皮的应用。
                            // 扫码时让开：相机取景必须是整屏的。
                            if (!scanning) {
                                BottomBar(
                                    current = tab,
                                    onSelect = { selectTab(it) },
                                    onAdd = { addNew() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 有改动时换标签/新增都要先问一句
    pendingNav?.let { act ->
        AlertDialog(
            onDismissRequest = { pendingNav = null },
            containerColor = C.Card,
            title = { Text(L.t("rootscreen.5"), fontSize = 16.sp, color = C.WarmBlack) },
            text = {
                Text(
                    L.t("rootscreen.6"),
                    fontSize = 14.sp,
                    color = C.WarmBlack
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingNav = null
                    editDirty = false
                    act()
                }) { Text(L.t("rootscreen.7"), color = C.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingNav = null }) {
                    Text(L.t("rootscreen.8"), color = C.Muted)
                }
            }
        )
    }
}

/**
 * 子页面转场。五档之外再加一档「不播放」。
 *
 * 方向按层级算：进深了就从右边来，返回就从左边来。
 * push / slide 都是不透明页面互相顶替，任何一帧都不会露出底下的标签页；
 * fade / zoom 靠透明度，必须有外层那圈底色兜着才不闪。
 */
private fun AnimatedContentTransitionScope<SubPage?>.subTransition(
    mode: String
): androidx.compose.animation.ContentTransform {
    val forward = targetState.depth >= initialState.depth
    val dir = if (forward) 1 else -1

    val spec = when (mode) {
        Settings.ANIM_NONE -> EnterTransition.None togetherWith ExitTransition.None

        Settings.ANIM_SLIDE -> (
            slideInHorizontally(tween(280)) { (it / 3) * dir } +
                fadeIn(tween(200))
            ).togetherWith(
            slideOutHorizontally(tween(280)) { -(it / 4) * dir } +
                fadeOut(tween(200))
        )

        Settings.ANIM_FADE -> (
            fadeIn(tween(220)) +
                scaleIn(tween(260), initialScale = 0.94f)
            ).togetherWith(
            fadeOut(tween(150)) +
                scaleOut(tween(260), targetScale = 1.03f)
        )

        Settings.ANIM_ZOOM -> (
            scaleIn(tween(300), initialScale = 0.82f) +
                fadeIn(tween(180))
            ).togetherWith(
            scaleOut(tween(300), targetScale = 1.12f) +
                fadeOut(tween(160))
        )

        Settings.ANIM_UP -> (
            slideInVertically(tween(300)) { it / 3 } +
                fadeIn(tween(200))
            ).togetherWith(
            slideOutVertically(tween(260)) { -it / 8 } +
                fadeOut(tween(180))
        )

        // 默认：整屏推入。两页都是满屏不透明，像翻卡片
        else -> slideInHorizontally(tween(300)) { it * dir }
            .togetherWith(slideOutHorizontally(tween(300)) { -it * dir })    }

    return spec.using(SizeTransform(clip = false))
}

@Composable
private fun LoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(C.Cream),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = C.Gold, modifier = Modifier.size(28.dp))
    }
}
