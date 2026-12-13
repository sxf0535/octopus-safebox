package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangyuanquan.safebox.core.VaultManager
import kotlinx.coroutines.launch

/**
 * 首次创建：设主密码。
 *
 * 这一页只说一件事，但必须说透：主密码忘了，数据就永久打不开。
 * 不做「必须勾选我已记住」那种强制确认 —— 只会让人条件反射地点掉。
 */
@Composable
fun SetupScreen(vm: VaultManager) {
    var pw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submit() {
        if (busy) return
        err = null
        if (pw.length < VaultManager.MIN_PASSWORD_LEN) {
            err = L.f("setupscreen.0", VaultManager.MIN_PASSWORD_LEN)
            return
        }
        if (pw != confirm) {
            err = L.t("setupscreen.1")
            return
        }
        busy = true
        scope.launch {
            val r = vm.create(pw)
            busy = false
            if (r.isFailure) err = r.exceptionOrNull()?.message ?: L.t("setupscreen.2")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Octopus(size = 112.dp)
        Spacer(Modifier.height(18.dp))
        Text(L.t("setupscreen.3"), fontSize = 22.sp, fontWeight = FontWeight.Medium, color = C.WarmBlack)
        Spacer(Modifier.height(8.dp))
        Text(
            L.t("setupscreen.4"),
            fontSize = 13.sp,
            color = C.Muted,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(28.dp))

        PasswordField(
            value = pw,
            onValueChange = { pw = it },
            label = L.t("setupscreen.5"),
            hint = L.f("setupscreen.6", VaultManager.MIN_PASSWORD_LEN)
        )
        Spacer(Modifier.height(12.dp))
        PasswordField(
            value = confirm,
            onValueChange = { confirm = it },
            label = L.t("setupscreen.7"),
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            onDone = { submit() }
        )

        Spacer(Modifier.height(16.dp))
        WarnLine(
            L.t("setupscreen.8") +
                L.t("setupscreen.9")
        )

        Spacer(Modifier.height(14.dp))
        ErrorLine(err)

        Spacer(Modifier.height(22.dp))
        GoldButton(
            text = L.t("setupscreen.10"),
            onClick = { submit() },
            loading = busy,
            loadingText = L.t("setupscreen.11")
        )
    }
}
