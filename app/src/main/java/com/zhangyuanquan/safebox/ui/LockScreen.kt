package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.zhangyuanquan.safebox.core.BiometricKey
import com.zhangyuanquan.safebox.core.Crypto
import com.zhangyuanquan.safebox.core.VaultManager
import kotlinx.coroutines.launch

/**
 * 锁屏。解锁成功后由 RootScreen 自动切走，这里不自己做导航。
 *
 * Argon2id 要跑一会儿，所以按钮必须显示「正在解锁…」——
 * 不然用户会以为点下去没反应，然后再点几次。
 */
@Composable
fun LockScreen(
    vm: VaultManager,
    bio: BiometricKey,
    activity: FragmentActivity
) {
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var bioBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var canBio by remember { mutableStateOf(bio.hasWrapped() && bio.isAvailable()) }

    fun submit() {
        if (busy || bioBusy || pw.isEmpty()) return
        err = null
        busy = true
        scope.launch {
            val r = vm.unlock(pw)
            busy = false
            if (r.isFailure) {
                err = r.exceptionOrNull()?.message ?: L.t("lockscreen.0")
                pw = ""
            }
        }
    }

    fun useFingerprint() {
        if (busy || bioBusy) return
        err = null
        bioBusy = true
        bio.unlock(activity) { result ->
            bioBusy = false
            // 指纹信息变了或密钥失效时 BiometricKey 会把指纹关掉，按钮要跟着消失
            canBio = bio.hasWrapped() && bio.isAvailable()
            result.onFailure { e ->
                // 空消息 = 用户取消，不吵他
                val msg = e.message ?: L.t("lockscreen.1")
                if (msg.isNotBlank()) err = msg
            }.onSuccess { dek ->
                scope.launch {
                    val r = vm.unlockWithDek(dek)
                    Crypto.wipe(dek)
                    if (r.isFailure) {
                        err = r.exceptionOrNull()?.message ?: L.t("lockscreen.2")
                    }
                }
            }
        }
    }

    // 进锁屏就自动弹一次指纹，省一次点击
    LaunchedEffect(Unit) {
        if (canBio) useFingerprint()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Octopus(size = 124.dp)
        Spacer(Modifier.height(20.dp))
        Text(L.t("lockscreen.3"), fontSize = 22.sp, fontWeight = FontWeight.Medium, color = C.WarmBlack)
        Spacer(Modifier.height(6.dp))
        Text(L.t("lockscreen.4"), fontSize = 13.sp, color = C.Muted)

        Spacer(Modifier.height(28.dp))

        PasswordField(
            value = pw,
            onValueChange = {
                pw = it
                if (err != null) err = null
            },
            label = L.t("lockscreen.5"),
            imeAction = ImeAction.Done,
            onDone = { submit() }
        )

        Spacer(Modifier.height(12.dp))
        ErrorLine(err)

        Spacer(Modifier.height(18.dp))
        GoldButton(
            text = L.t("lockscreen.6"),
            onClick = { submit() },
            enabled = pw.isNotEmpty(),
            loading = busy,
            loadingText = L.t("lockscreen.7")
        )

        if (canBio) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { useFingerprint() }, enabled = !busy && !bioBusy) {
                Text(
                    if (bioBusy) L.t("lockscreen.8") else L.t("lockscreen.9"),
                    fontSize = 14.sp,
                    color = if (bioBusy) C.Muted else C.Gold
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            L.t("lockscreen.10"),
            fontSize = 11.5.sp,
            color = C.Muted,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
}
