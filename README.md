# 章鱼安全箱 (Octopus Safebox)

English version: **[README.en.md](README.en.md)**

**免费、离线、无套路的两步验证码（2FA / TOTP）生成器**，顺带还是一个密码保险箱。Android · Kotlin / Jetpack Compose · 中English双语界面。

Free & offline **two-factor authentication (2FA / TOTP) codes** — no account, no ads, no subscription — plus a built-in password vault. Ships with a bilingual UI (中文 / English).

[![license](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

> **TL;DR (English)** — An Android 2FA / TOTP authenticator that is genuinely free: no account, no phone number, no ads, no subscription. The `INTERNET` permission is *removed* from the manifest — the app cannot reach the network by design, QR scanning runs on a bundled on-device ML Kit model. It also works as a small offline password vault (Argon2id + AES-GCM, biometric unlock, single-file encrypted backup with merge-on-import). The UI is bilingual (Chinese / English), switchable in Settings. Build instructions below — or hand this repo to your AI coding assistant and ask it to produce an installable APK.

## 为什么拿它当验证器 / Why this as your authenticator

大多数"免费"验证器都标着价格：要么备份要注册账号绑手机号，要么 TOTP 功能是会员付费项，要么云服务在国内根本连不上。这个应用的价格是 0，代价也是 0——**它压根不联网**。

| | 章鱼安全箱 | Google Authenticator | Authy | Microsoft Authenticator | Bitwarden / 1Password |
|---|---|---|---|---|---|
| 生成 TOTP | ✅ 免费 | ✅ 免费 | ✅ | ✅ | ⚠️ 付费墙/试用制 |
| 免手机号/账号 | ✅ | ✅ | ❌ 绑手机号 | ⚠️ 备份需微软账号 | ❌ 需注册 |
| 换机迁移 | ✅ 加密文本备份，自己保管 | ⚠️ 可选 Google One/iCloud 云备份或账号导出 | 云同步 | 云同步（依赖微软） | 云同步 |
| 数据离开设备 | **不可能：无 INTERNET 权限** | 否（除非主动开启云备份） | 云备份时 | 云备份时 | 同步时 |
| 广告/内购 | 无 | 无 | 无 | 无 | 订阅制 |

> 竞品行为截至 2026-12，以各家最新版本政策为准。

- **完全免费**：无广告、无内购、无会员、无"高级功能"——Apache-2.0 开源，代码即承诺
- **系统层面断网**：Manifest 显式移除 INTERNET 权限，扫码识别模型打进 APK（bundled ML Kit）。任何联网企图直接抛 SecurityException——宁可崩，不外发
- **迁移方便**：扫码或粘贴 `otpauth://` 添加；可导入旧验证器（身份验证器 OTPCHEST1 等格式）的备份；导出是一份加密文本，存在哪儿都解不开——除非有你的备份密码
- **密码保险箱顺带做了**：一个账号一条记录，登录密码和 TOTP 存在同一条里（它们本来就是一个账户的两半），取码不用翻两个应用

## 功能 / Features

- **TOTP 验证器**：支持 SHA1 / SHA256 / SHA512，6-10 位，5-300 秒周期（覆盖 Google / GitHub / 微软 / 国内各大平台的标准二维码）；验证码页一屏看全、点一下就复制、倒计时环
- **Argon2id（64 MiB）+ AES-256-GCM**：KEK 包裹随机 DEK 的两层结构，改主密码不需要重加密数据
- **指纹解锁**：DEK 由 Android Keystore 硬件密钥包裹，密钥不出安全芯片
- **加密备份**：单文件文本备份（OCV1 格式），兼容导入三种旧格式（OTPCHEST1 / pwm-backup v2/v3）；合并式导入，写盘前预览"新增/更新/不变"
- **原子写、断电安全**：数据写入走 tmp+fsync+rename，中途失败不会留下半坏的文件；创建时先落空库再落 meta，杜绝"有 meta 没数据"的死局
- **中文 / English 双语界面**：设置里热切换、立即生效，跟随或覆盖均可；四套色系，自动锁档 + 随手锁定 + 全程防截屏

## 截图

<table>
<tr>
<td width="33%"><img src="docs/screenshots/home.jpg" alt="平台网格首页"><br><b>首页</b>：平台卡片网格，一眼看清有哪些账号</td>
<td width="33%"><img src="docs/screenshots/codes.jpg" alt="分组内的账号与 TOTP"><br><b>取码</b>：密码与两步验证在同一条，倒计时刷码</td>
<td width="33%"><img src="docs/screenshots/lock.jpg" alt="锁屏"><br><b>解锁</b>：主密码或指纹，密钥不出安全芯片</td>
</tr>
<tr>
<td><img src="docs/screenshots/edit.jpg" alt="编辑账号"><br><b>编辑</b>：扫码或粘贴 otpauth:// 添加</td>
<td><img src="docs/screenshots/backup.jpg" alt="备份与恢复"><br><b>备份</b>：单文件加密文本，合并式导入</td>
<td><img src="docs/screenshots/settings.jpg" alt="设置"><br><b>设置</b>：自动锁时档、四套色系、改主密码</td>
</tr>
</table>

> 截图来自带 `-PallowScreenshot` 的 debug 构建；其余所有构建全程 FLAG_SECURE，截图/录屏为黑屏——这是密码类应用刻意付的代价。

## 安全设计（威胁模型）

防的是：设备丢失/被盗后被提取明文、备份文件被他人离线爆破、肩窥。

**不**防的是：已 root 设备上的运行时内存提取、侧信道、强制泄密。这是一个个人自用工具的演化项目，不是通过审计的安全产品；请自行评估风险。

密钥结构：

```
主密码 --Argon2id(salt)--> KEK --包裹--> 随机 DEK --> AES-GCM 加密整库
verifyToken / dekCheck：不改数据即可校验密码与密钥正确性
```

## 快速开始 / Get it

**本仓库是源码发行版**，不提供编译产物。装成 App 这件事，交给你的 AI 助手做就行——把下面这段要求直接发给它：

> 帮我从这个仓库构建一个可安装的 Android APK：需要 JDK 17 与 Android SDK（compileSdk 35，minSdk 26）。先跑 `./gradlew testDebugUnitTest` 确认全绿，再用 `./gradlew assembleDebug` 产出安装包（`app/build/outputs/apk/debug/`，debug 密钥签名，可直接安装，防截屏默认开启）。如果要批量截图或录屏演示：用 `./gradlew assembleDebug -PallowScreenshot` 构建。

两点提醒（可以让 AI 代劳，但它得知道）：

- **防截屏在所有构建里默认开启**（密码类应用的底线）；只有在 debug 构建显式传 `-PallowScreenshot` 时才关闭，供截图/录屏演示用
- 未配置 keystore 时 `assembleRelease` 产物**不签名，装不上**，这是 Android 的限制；自己的 keystore 请妥善离线备份，丢了就无法覆盖升级

**不放心别人编译的，自己构建：**

```bash
./gradlew testDebugUnitTest      # 107 项单元测试，纯 JVM，无需设备
./gradlew assembleDebug          # debug 密钥签名，可直接安装
./gradlew assembleRelease        # 需先在 keystore/keystore.properties 配置你自己的签名密钥
```

`keystore/` 已被 .gitignore 排除，不会进仓库。

## 仓库结构

```
app/src/main/java/.../core/   加密、文件格式、保险箱逻辑、备份、TOTP（可脱机测试的纯逻辑）
app/src/main/java/.../ui/     全部界面（Compose）
app/src/test/                 107 项单元测试（JVM 直接跑）
tools/                        测试样本生成、i18n 抽取、图标渲染脚本
```

## 说明

- 测试数据全部为合成值，不包含任何真实账号
- 本项目最初为个人自用，发布前经过多轮完整代码审查与修复（写盘竞态、备份合并丢数据、状态丢失、未签名安装包误导等），并逐一回归验证
- Fork / 二次分发请保留版权与许可证声明；欢迎 Issue 和 PR

## 关键词 / Keywords

**中文**：免费验证码生成器 · 两步验证 · 二次验证 · 动态口令 · 身份验证器 · 谷歌验证器替代 · Authenticator 中文版 · 离线验证器 · 无需联网 · 无需注册 · 无广告无内购 · 密码保险箱 · 密码管理器 · 数据本地存储 · 端到端加密备份 · 指纹解锁 · 安卓安全工具

**English**: free 2FA app · TOTP authenticator · two-factor authentication · one-time password (OTP) generator · Google Authenticator alternative · offline authenticator · no account required · no ads no subscription · password manager · password vault · encrypted backup · biometric unlock · Android security · open source authenticator · RFC 6238 · RFC 4226 · Argon2id password hashing

## License

Apache-2.0 · Copyright 2026 sxf0535
