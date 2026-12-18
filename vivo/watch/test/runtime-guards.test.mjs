import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const watchRoot = path.resolve(__dirname, '..')
const srcRoot = path.join(watchRoot, 'src')

function collectFiles(dir) {
  const results = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) results.push(...collectFiles(full))
    else if (/\.(js|mjs|ux)$/.test(entry.name)) results.push(full)
  }
  return results
}

function stripComments(source) {
  return source
    .replace(/<!--[\s\S]*?-->/g, '')
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/(^|[^:])\/\/.*$/gm, '$1')
}

test('BlueOS watch source files avoid forbidden runtime globals', () => {
  const forbidden = [
    /\bglobalThis\b/,
    /\bBigInt\b/,
    /\bTextEncoder\b/,
    /\bTextDecoder\b/,
    /\bBuffer\b/,
    /\bwindow\b/,
    /\bprocess\b/,
    /\bescape\s*\(/,
    /\bunescape\s*\(/,
    /\bsetBigUint64\b/,
    /\bgetBigUint64\b/
  ]
  const files = collectFiles(srcRoot)
  assert.ok(files.length >= 6, 'expected watch source files')
  for (const file of files) {
    const rel = path.relative(watchRoot, file)
    const stripped = stripComments(fs.readFileSync(file, 'utf8'))
    for (const pattern of forbidden) {
      assert.equal(pattern.test(stripped), false, `${rel} contains forbidden BlueOS global matching ${pattern}`)
    }
  }
})

test('only src/lib/runtime.js imports @blueos.* native modules', () => {
  const files = collectFiles(srcRoot)
  for (const file of files) {
    const rel = path.relative(srcRoot, file).replace(/\\/g, '/')
    const text = stripComments(fs.readFileSync(file, 'utf8'))
    const importsNative = /['"]@blueos\./.test(text)
    if (rel === 'lib/runtime.js') {
      assert.equal(importsNative, true, 'lib/runtime.js must bind @blueos.* modules')
    } else {
      assert.equal(importsNative, false, `${rel} must remain pure and free of @blueos.* imports`)
    }
  }
})

test('manifest.json and 114x114 icon.png conform to BlueOS specification', () => {
  const manifest = JSON.parse(fs.readFileSync(path.join(srcRoot, 'manifest.json'), 'utf8'))
  assert.equal(manifest.package, 'com.otrong.carcontrol.vivo')
  assert.notEqual(manifest.package, 'com.otrong.carcontrol.phone', 'BlueOS package must differ from native phone package')
  assert.ok(Array.from(manifest.name).length <= 6, 'BlueOS app name must be <= 6 Chinese chars')
  assert.equal(manifest.config.designWidth, 466)
  assert.ok(manifest.permissions.some(p => p.name === 'blueos.permission.BLUETOOTH'))
  assert.ok(manifest.features.some(f => f.name === 'blueos.bluetooth.ble'))

  const iconPath = path.join(srcRoot, 'common/icon.png')
  const png = fs.readFileSync(iconPath)
  assert.equal(png.subarray(0, 8).toString('hex'), '89504e470d0a1a0a')
  const width = png.readUInt32BE(16)
  const height = png.readUInt32BE(20)
  assert.equal(width, 114)
  assert.equal(height, 114)
})
