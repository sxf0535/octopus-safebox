package com.zhangyuanquan.safebox.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp

/**
 * **跟手**的边缘返回：拖动过程中持续把位移报给调用方，页面就能跟着手指走。
 *
 * 这是"侧滑返回没有动效"的正解 —— 不是缺一个转场动画，
 * 而是手势期间页面完全不动，松手才突然切换，手感像按了个按钮而不是划了一下。
 *
 * 只接管**左边缘 28dp 内**起始的横向拖动，所以不会抢走列表的上下滚动。
 * 位移超过 8dp 才吃掉事件，避免把边缘的点击吞掉。
 *
 * 回调是普通函数而不是 suspend：`awaitEachGesture` 的 lambda 是受限挂起作用域，
 * 在里面调用外部 suspend 函数会编译失败（Restricted suspending functions...）。
 * 松手后的动画由调用方在自己的协程里跑。
 */
fun Modifier.edgeSwipeFollow(
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit
): Modifier = pointerInput(Unit) {
    val edgeWidth = 28.dp.toPx()
    val claimAt = 8.dp.toPx()

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.position.x > edgeWidth) return@awaitEachGesture

        var total = 0f
        var claimed = false

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break

            total += change.positionChange().x

            if (!claimed && total > claimAt) claimed = true
            if (claimed) {
                change.consume()
                // 只允许往右拖；往左拖会让页面左移，看着像"推回去了"，很怪
                onDrag(total.coerceAtLeast(0f))
            }
            // 明显往回划，放弃这次手势
            if (total < -20f) break
        }

        if (claimed) onRelease(total.coerceAtLeast(0f))
    }
}
