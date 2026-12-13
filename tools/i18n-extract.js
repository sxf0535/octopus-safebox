// i18n 抽取 v2：字符级扫描器，正确处理引号配对、${} 嵌套、跳注释。
// 替换中文串为 L.t / L.f，生成 zh 词典底稿与 en 空位。
const fs = require('fs')
const path = require('path')

const SRC = path.join(__dirname, '..', 'app', 'src', 'main', 'java', 'com', 'zhangyuanquan', 'safebox')
const SKIP = new Set(['Brand.kt', 'Settings.kt', 'Theme.kt', 'MainActivity.kt', 'Octopus.kt'])
const CJK = /[\u4e00-\u9fff\u3000-\u303f\uff00-\uffef]/

const files = []
;(function walk(d) {
  for (const e of fs.readdirSync(d, { withFileTypes: true })) {
    const p = path.join(d, e.name)
    if (e.isDirectory()) walk(p)
    else if (e.name.endsWith('.kt')) files.push(p)
  }
})(SRC)

// 找一行的字符串字面量区间（支持 \" 转义与 ${} 内部引号）
function literals(line) {
  const spans = []
  let i = 0
  while (i < line.length) {
    if (line[i] !== '"') { i++; continue }
    let j = i + 1
    let depth = 0
    let end = -1
    while (j < line.length) {
      const c = line[j]
      if (c === '\\') { j += 2; continue }
      if (c === '$' && line[j + 1] === '{') { depth++; j += 2; continue }
      if (depth > 0) {
        if (c === '}') depth--
        j++
        continue
      }
      if (c === '"') { end = j; break }
      j++
    }
    if (end === -1) return { spans, unterminated: true }
    spans.push([i, end])
    i = end + 1
  }
  return { spans, unterminated: false }
}

// 从字面量内容提取 ${...} / $ident 模板插值 → %N$s
function toTemplate(lit) {
  const args = []
  let out = ''
  let i = 0
  while (i < lit.length) {
    if (lit[i] === '\\' && (lit[i + 1] === '"' || lit[i + 1] === '$')) { out += lit[i + 1]; i += 2; continue }
    if (lit[i] === '$' && lit[i + 1] === '{') {
      let depth = 1
      let j = i + 2
      while (j < lit.length && depth > 0) {
        if (lit[j] === '{') depth++
        else if (lit[j] === '}') depth--
        j++
      }
      args.push(lit.slice(i + 2, j - 1))
      out += `%${args.length}$s`
      i = j
      continue
    }
    if (lit[i] === '$' && /[A-Za-z_]/.test(lit[i + 1] || '')) {
      let j = i + 1
      while (j < lit.length && /[A-Za-z0-9_]/.test(lit[j])) j++
      args.push(lit.slice(i + 1, j))
      out += `%${args.length}$s`
      i = j
      continue
    }
    out += lit[i]
    i++
  }
  return { tmpl: out, args }
}

const zhMap = {}
const manual = []
let doneFiles = 0

for (const f of files) {
  const base = path.basename(f)
  if (SKIP.has(base)) continue
  const src = fs.readFileSync(f, 'utf8')
  const lines = src.split('\n')
  let inBlock = false
  let fileIdx = 0
  let changed = false
  const prefix = base.replace('.kt', '').toLowerCase()

  const outLines = lines.map((line) => {
    const t = line.trim()
    if (inBlock) { if (line.includes('*/')) inBlock = false; return line }
    if (t.startsWith('//') || t.startsWith('*') || t.startsWith('/*')) {
      if (t.startsWith('/*') && !line.includes('*/')) inBlock = true
      return line
    }
    const { spans, unterminated } = literals(line)
    if (unterminated) { manual.push(`${base}:${line.trim().slice(0, 70)}`); return line }
    if (!spans.length) return line
    let newline = ''
    let pos = 0
    let touched = false
    for (const [a, b] of spans) {
      newline += line.slice(pos, a)
      const lit = line.slice(a + 1, b)
      if (CJK.test(lit)) {
        const { tmpl, args } = toTemplate(lit)
        const key = `${prefix}.${fileIdx++}`
        zhMap[key] = tmpl
        newline += args.length
          ? `L.f("${key}", ${args.join(', ')})`
          : `L.t("${key}")`
        touched = true
      } else {
        newline += line.slice(a, b + 1)
      }
      pos = b + 1
    }
    newline += line.slice(pos)
    if (touched) changed = true
    return newline
  })

  if (changed) {
    let body = outLines.join('\n')
    if (!body.includes('import com.zhangyuanquan.safebox.core.L')) {
      body = body.replace(/^(package [^\n]+\n)/m, '$1\nimport com.zhangyuanquan.safebox.core.L\n')
    }
    fs.writeFileSync(f, body, 'utf8')
    doneFiles++
    console.log(`${base}: ${fileIdx} 条`)
  }
}

const outDir = path.join(SRC, 'core', 'lang')
fs.mkdirSync(outDir, { recursive: true })
fs.writeFileSync(
  path.join(outDir, '_zh_draft.txt'),
  Object.entries(zhMap).map(([k, v]) => `    "${k}" to ${JSON.stringify(v)}`).join(',\n'),
  'utf8'
)
fs.writeFileSync(
  path.join(outDir, '_en_draft.txt'),
  Object.keys(zhMap).map((k) => `    "${k}" to ""`).join(',\n'),
  'utf8'
)
console.log(`---- 文件 ${doneFiles} 个，key ${Object.keys(zhMap).length} 个`)
if (manual.length) {
  console.log('需人工处理（跨行字面量等）：')
  manual.forEach((m) => console.log('  ' + m))
}
