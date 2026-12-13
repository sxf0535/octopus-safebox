# Octopus Safebox（章鱼安全箱）

**A genuinely free, offline two-factor authentication (2FA / TOTP) code generator** — with a password vault built in. Android · Kotlin / Jetpack Compose · bilingual UI (English / 中文).

中文文档：[README.md](README.md)

[![license](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

## Why this as your authenticator

Most "free" authenticators come with fine print: backups need a registered account or phone number, TOTP sits behind a paywall, or the cloud service simply doesn't work from some regions. This app costs nothing and asks for nothing — **it has no network capability at all by design**.

| | Octopus Safebox | Google Authenticator | Authy | Microsoft Authenticator | Bitwarden / 1Password |
|---|---|---|---|---|---|
| TOTP codes | ✅ free | ✅ free | ✅ | ✅ | ⚠️ paywalled / trial |
| No account / phone needed | ✅ | ✅ | ❌ needs phone | ⚠️ backup needs MS account | ❌ sign-up required |
| Move to a new device | ✅ encrypted text backup, self-hosted | ⚠️ optional Google One / iCloud backup | cloud sync | cloud sync (Microsoft) | cloud sync |
| Data leaving the device | **impossible: INTERNET permission removed** | no (unless you enable cloud backup) | during cloud backup | during cloud backup | during sync |
| Ads / in-app purchases | none | none | none | none | subscription |

> Competitor behavior as of 2026-12; check their current policies.

- **Actually free**: no ads, no in-app purchases, no "premium tier" — Apache-2.0 open source; the code is the promise
- **Offline by construction**: the `INTERNET` permission is explicitly *removed* from the manifest, and the QR-reading ML Kit model is bundled in the APK. Any accidental network call throws a SecurityException — crash, never leak
- **Easy to migrate in**: scan QR codes or paste `otpauth://` links; can import legacy backups from older authenticators (OTPCHEST1 etc.); export is a single encrypted text file — worthless to anyone without your backup password
- **A password vault for free**: passwords and TOTP live in one entry (they are two halves of the same account), so grabbing a code never means juggling two apps

## Features

- **TOTP generator**: SHA1 / SHA256 / SHA512, 6–10 digits, 5–300 s periods (covers standard QR codes from Google / GitHub / Microsoft and major Chinese platforms); all codes on one screen, tap to copy, ring countdown
- **Argon2id (64 MiB) + AES-256-GCM**: two-layer KEK/DEK design — changing your master password re-wraps the key, never re-encrypts the data
- **Biometric unlock**: the DEK is wrapped by an Android Keystore hardware key; it never leaves the secure chip
- **Encrypted backup**: single-file text format (OCV1), merge-on-import with a preview of what will change before anything is written
- **Crash & power-loss safe writes**: tmp + fsync + rename for every write; a half-failed save can never leave a corrupted vault
- **Bilingual UI (English / 中文)**, hot-swappable in Settings, four color themes, auto-lock, always-on screenshot protection (FLAG_SECURE)

## Screenshots

<table>
<tr>
<td width="33%"><img src="docs/screenshots/en/home.jpg" alt="Platform grid"><br><b>Home</b>: platforms as cards, one glance</td>
<td width="33%"><img src="docs/screenshots/en/codes.jpg" alt="Entry with TOTP"><br><b>Codes</b>: password + TOTP in one entry, live countdown</td>
<td width="33%"><img src="docs/screenshots/en/lock.jpg" alt="Lock screen"><br><b>Unlock</b>: master password or fingerprint</td>
</tr>
<tr>
<td><img src="docs/screenshots/en/edit.jpg" alt="Edit account"><br><b>Edit</b>: scan a QR or paste otpauth://</td>
<td><img src="docs/screenshots/en/backup.jpg" alt="Backup & restore"><br><b>Backup</b>: one encrypted text file, merge on import</td>
<td><img src="docs/screenshots/en/settings.jpg" alt="Settings"><br><b>Settings</b>: auto-lock, language, themes, password change</td>
</tr>
</table>

> Screenshots were captured from a debug build with `-PallowScreenshot`; every other build keeps FLAG_SECURE on (screenshots and recordings come out black) — the price a password app should gladly pay.

## Security design (threat model)

Protects against: plaintext extraction after device loss or theft, offline attacks on your backup file, shoulder-surfing.

Does **not** protect against: runtime memory scraping on a rooted device, side channels, coerced disclosure. This is a personal tool turned open source, not an audited security product — evaluate it accordingly.

Key structure:

```
master password --Argon2id(salt)--> KEK --wraps--> random DEK --AES-GCM--> whole vault
verifyToken / dekCheck: validate the password and the key without touching data
```

## Get it

**This repository is a source distribution** — no prebuilt APKs are hosted here. To build it, hand these requirements to your AI coding assistant:

> Build an installable Android APK from this repo: JDK 17 and the Android SDK are required (compileSdk 35, minSdk 26). First run `./gradlew testDebugUnitTest` and make sure everything is green, then `./gradlew assembleDebug` to produce an installable APK under `app/build/outputs/apk/debug/` (debug-signed, screenshot protection on by default). For batch screenshots or screen recording, build with `./gradlew assembleDebug -PallowScreenshot`.

Notes your assistant should know:

- Screenshot protection (FLAG_SECURE) is **on in every build by default**; only debug builds with `-PallowScreenshot` turn it off
- `assembleRelease` without a configured keystore produces an **unsigned, uninstallable** APK — that's Android, not this project. Generate your own keystore with `keytool`, point `keystore/keystore.properties` at it, then build; back that keystore up offline, because losing it means you can never ship an upgrade over the old install

## Build

```bash
./gradlew testDebugUnitTest      # 107 unit tests, pure JVM, no device needed
./gradlew assembleDebug          # debug-signed, directly installable
./gradlew assembleRelease        # requires keystore/keystore.properties (gitignored)
```

## Repository layout

```
app/src/main/java/.../core/   crypto, file format, vault logic, backup, TOTP, dictionaries (pure, JVM-testable)
app/src/main/java/.../ui/     all screens (Compose)
app/src/test/                 107 unit tests (run on any JVM)
tools/                        sample generators, i18n extraction, icon rendering
docs/                         screenshots, third-party notices
```

## Notes

- All test data is synthetic; nothing in this repo comes from a real vault
- Before going open source the project went through a full multi-round code review with fixes (write races, merge data loss, state loss, misleading build docs), each verified by tests
- Forks and redistribution are welcome under Apache-2.0; please keep the copyright and license notices. Issues and PRs welcome

## Keywords

free 2FA app · TOTP authenticator · two-factor authentication · one-time password generator · Google Authenticator alternative · offline authenticator · no account required · no ads no subscription · password manager · password vault · encrypted backup · biometric unlock · open source authenticator · RFC 6238 · RFC 4226 · Argon2id password hashing · 免费验证码生成器 · 两步验证 · 二次验证 · 动态口令 · 身份验证器 · 谷歌验证器替代 · 离线验证器 · 无需注册 · 密码保险箱

## License

Apache-2.0 · Copyright 2026 sxf0535
