package com.zhangyuanquan.safebox.core

import com.zhangyuanquan.safebox.core.L

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用 Android Keystore 里的硬件密钥包裹 DEK，绑定指纹。
 *
 * 数据流：
 *   启用：Keystore 生成 AES-256 密钥（要求每次使用都验证生物识别）
 *        → 用它加密 DEK → 密文存 SharedPreferences
 *   解锁：Keystore 取出同一把密钥 → 验证指纹 → 解密得到 DEK
 *
 * 关键点：这把密钥**永远不出安全芯片**，磁盘上只有"被它包裹过的 DEK"。
 * 就算拿到整个数据目录、甚至 root，没有你的指纹也解不开。
 *
 * 注意几个坑（都踩过）：
 *  1. KeyProperties 里没有 AUTH_BIOMETRIC_WEAK 这个常量，强弱只在 BiometricManager 那层分，
 *     所以密钥侧只能要求 STRONG —— 好在支持指纹的机型基本都满足。
 *  2. 每启用一次就用一个新的 alias，成功后才覆盖旧记录。否则中途取消会让旧的包裹失效，
 *     表现为"指纹突然用不了"，而且用户完全不知道为什么。
 *  3. 用户新增指纹时系统会让旧密钥失效（setInvalidatedByBiometricEnrollment），
 *     这时必须识别出来并提示改用主密码，不能报个看不懂的异常。
 */
class BiometricKey(private val ctx: Context) {

    companion object {
        private const val PREF = "safebox_bio"
        private const val PREF_ALIAS = "alias"
        private const val PREF_BLOB = "blob"
        private const val ALIAS_PREFIX = "safebox_dek_"
        private const val IV_LEN = 12
        private const val TAG_BITS = 128
    }

    private val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** 设备是否有可用的强生物识别（指纹/面容）。 */
    fun isAvailable(): Boolean = try {
        BiometricManager.from(ctx)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    } catch (t: Throwable) {
        false
    }

    /** 是否已经启用过（存在包裹过的 DEK）。 */
    fun hasWrapped(): Boolean =
        sp.contains(PREF_ALIAS) && sp.contains(PREF_BLOB)

    /** 关闭指纹：删掉包裹数据和 Keystore 里的密钥。 */
    fun disable() {
        val alias = sp.getString(PREF_ALIAS, null)
        sp.edit().remove(PREF_ALIAS).remove(PREF_BLOB).apply()
        if (alias != null) deleteKey(alias)
    }

    /**
     * 启用指纹。必须在已解锁状态下调用（需要 DEK）。
     * 会弹一次系统验证，验证通过才写入。
     */
    fun enable(
        activity: FragmentActivity,
        dek: ByteArray,
        onDone: (Result<Unit>) -> Unit
    ) {
        val alias = ALIAS_PREFIX + System.currentTimeMillis()
        try {
            val key = createKey(alias)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)

            prompt(
                activity = activity,
                cipher = cipher,
                title = L.t("biometrickey.0"),
                subtitle = L.t("biometrickey.1"),
                onSuccess = { c ->
                    try {
                        val body = c.doFinal(dek)
                        val payload = c.iv + body
                        sp.edit()
                            .putString(PREF_ALIAS, alias)
                            .putString(
                                PREF_BLOB,
                                Base64.encodeToString(payload, Base64.NO_WRAP)
                            )
                            .apply()
                        deleteKeysExcept(alias)
                        onDone(Result.success(Unit))
                    } catch (t: Throwable) {
                        deleteKey(alias)
                        onDone(Result.failure(Exception(L.t("biometrickey.2"))))
                    }
                },
                onError = {
                    deleteKey(alias)
                    onDone(Result.failure(Exception(it.ifBlank { L.t("biometrickey.3") })))
                }
            )
        } catch (t: Throwable) {
            deleteKey(alias)
            onDone(Result.failure(Exception(L.t("biometrickey.4"))))
        }
    }

    /**
     * 用指纹取出 DEK。
     * 用户取消不算失败上报（会以 ERROR_USER_CANCELED 的形式回来，调用方自行忽略）。
     */
    fun unlock(
        activity: FragmentActivity,
        onDone: (Result<ByteArray>) -> Unit
    ) {
        val alias = sp.getString(PREF_ALIAS, null)
        val blob = sp.getString(PREF_BLOB, null)
        if (alias == null || blob == null) {
            onDone(Result.failure(Exception(L.t("biometrickey.5"))))
            return
        }

        val key = try {
            loadKey(alias)
        } catch (t: Throwable) {
            // 新增/删除指纹后系统会销毁这把密钥
            disable()
            onDone(Result.failure(Exception(L.t("biometrickey.6"))))
            return
        }
        if (key == null) {
            disable()
            onDone(Result.failure(Exception(L.t("biometrickey.7"))))
            return
        }

        try {
            val payload = Base64.decode(blob, Base64.NO_WRAP)
            if (payload.size <= IV_LEN) {
                disable()
                onDone(Result.failure(Exception(L.t("biometrickey.8"))))
                return
            }
            val iv = payload.copyOfRange(0, IV_LEN)
            val body = payload.copyOfRange(IV_LEN, payload.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(TAG_BITS, iv)
            )

            prompt(
                activity = activity,
                cipher = cipher,
                title = L.t("biometrickey.9"),
                subtitle = L.t("biometrickey.10"),
                onSuccess = { c ->
                    try {
                        onDone(Result.success(c.doFinal(body)))
                    } catch (t: Throwable) {
                        // 不 disable：这里失败多半是 Keystore 抖了一下，或者包裹数据坏了，
                        // 下次还能再试；真要每次都失败，用户改用主密码即可
                        onDone(Result.failure(Exception(L.t("biometrickey.11"))))
                    }
                },
                onError = { onDone(Result.failure(Exception(it))) }
            )        } catch (t: Throwable) {
            disable()
            onDone(Result.failure(Exception(L.t("biometrickey.12"))))
        }
    }

    // ---------------- 内部 ----------------

    private fun prompt(
        activity: FragmentActivity,
        cipher: Cipher,
        title: String,
        subtitle: String,
        onSuccess: (Cipher) -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                if (c == null) onError(L.t("biometrickey.13")) else onSuccess(c)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // 用户主动取消不算错误，回空串让上层静默处理，不弹红字
                val ignored = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onError(if (ignored) "" else errString.toString())
            }
        }

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(L.t("biometrickey.14"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        BiometricPrompt(activity, executor, callback)
            .authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun createKey(alias: String): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // 超时 0 = 每次使用都必须验证一次
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG
            )
        } else {
            // API 26-29：-1 表示每次使用都要验证
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        builder.setInvalidatedByBiometricEnrollment(true)

        val gen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        gen.init(builder.build())
        return gen.generateKey()
    }

    private fun loadKey(alias: String): SecretKey? {
        val ks = keyStore()
        if (!ks.containsAlias(alias)) return null
        return ks.getKey(alias, null) as? SecretKey
    }

    private fun deleteKey(alias: String) {
        try {
            val ks = keyStore()
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        } catch (_: Throwable) {
            // 删不掉也不影响使用，忽略
        }
    }

    /** 启用成功后，把历史上残留的包裹密钥清掉，避免 Keystore 里越堆越多。 */
    private fun deleteKeysExcept(keep: String) {
        try {
            val ks = keyStore()
            for (a in ks.aliases().toList()) {
                if (a.startsWith(ALIAS_PREFIX) && a != keep) deleteKey(a)
            }
        } catch (_: Throwable) {
        }
    }
}
