// 按旧版身份验证器（网页版）www/crypto.js + app.js 的导出逻辑，原样生成一份 OTPCHEST1 合成样本。
// 目的是给 Kotlin 侧的导入器提供一份「由另一套运行时生成」的样本 ——
// 在 Kotlin 里自己拼样本，很容易把自己的误解也一起拼进去。
const { webcrypto } = require('crypto')
const crypto = webcrypto
const fs = require('fs')

const te = (s) => new TextEncoder().encode(s)
const b64 = (b) => Buffer.from(b).toString('base64')

const PW = 'sample-pass-123'

// 与 crypto.js 的 KDF_ITERATIONS 一致
const KDF_ITERATIONS = 310000

const accounts = [
  {
    id: 'sample-1',
    name: 'GitHub',
    account: 'demo@example.com',
    secret: 'GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ',
    digits: 6,
    period: 30,
    algo: 'SHA1',
  },
  {
    id: 'sample-2',
    name: '招商银行',
    account: '6225880000000000',
    secret: 'JBSWY3DPEHPK3PXP',
    digits: 8,
    period: 60,
    algo: 'SHA256',
  },
]

async function main() {
  const salt = crypto.getRandomValues(new Uint8Array(16))

  const base = await crypto.subtle.importKey('raw', te(PW), 'PBKDF2', false, ['deriveKey'])
  const kek = await crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations: KDF_ITERATIONS, hash: 'SHA-256' },
    base,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  )

  const payload = JSON.stringify({
    v: 1,
    at: '2026-12-13T00:00:00.000Z',
    accounts,
  })

  // 与 aesEncrypt 一致：iv(12) || ciphertext+tag
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const body = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, kek, te(payload)))
  const packed = new Uint8Array(iv.length + body.length)
  packed.set(iv, 0)
  packed.set(body, iv.length)

  const env = { v: 1, iter: KDF_ITERATIONS, salt: b64(salt), data: b64(packed) }
  const text = 'OTPCHEST1.' + b64(te(JSON.stringify(env)))

  const out = 'app/src/test/resources/otpchest-sample.txt'
  fs.mkdirSync('app/src/test/resources', { recursive: true })
  fs.writeFileSync(out, text, 'utf8')
  console.log('written:', out, text.length, 'chars')
  console.log('prefix ok:', text.startsWith('OTPCHEST1.'))
}

main().catch((e) => {
  console.error('FAILED', e)
  process.exit(1)
})
