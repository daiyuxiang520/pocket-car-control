// Pure ES2015 UTF-8 and CRC-16/CCITT-FALSE helpers for BlueOS watch runtime.
// Deliberately avoids TextEncoder, TextDecoder, Buffer, BigInt, globalThis, escape and unescape.

export function encodeUtf8(text) {
  if (typeof text !== 'string') throw new TypeError('UTF-8 input must be a string')
  const out = []
  for (let i = 0; i < text.length; i++) {
    const code = text.charCodeAt(i)
    if (code < 0x80) {
      out.push(code)
    } else if (code < 0x800) {
      out.push(0xc0 | (code >> 6), 0x80 | (code & 0x3f))
    } else if (code >= 0xd800 && code <= 0xdbff && i + 1 < text.length) {
      const next = text.charCodeAt(i + 1)
      if (next >= 0xdc00 && next <= 0xdfff) {
        const point = ((code - 0xd800) << 10) + (next - 0xdc00) + 0x10000
        out.push(
          0xf0 | (point >> 18),
          0x80 | ((point >> 12) & 0x3f),
          0x80 | ((point >> 6) & 0x3f),
          0x80 | (point & 0x3f)
        )
        i += 1
      } else {
        out.push(0xef, 0xbf, 0xbd)
      }
    } else if (code >= 0xdc00 && code <= 0xdfff) {
      out.push(0xef, 0xbf, 0xbd)
    } else {
      out.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 0x3f), 0x80 | (code & 0x3f))
    }
  }
  return new Uint8Array(out)
}

export function decodeUtf8(input) {
  const bytes = input instanceof Uint8Array ? input : new Uint8Array(input)
  const units = []
  let i = 0
  while (i < bytes.length) {
    const b0 = bytes[i]
    if (b0 < 0x80) {
      units.push(b0)
      i += 1
    } else if ((b0 & 0xe0) === 0xc0) {
      if (i + 1 >= bytes.length || (bytes[i + 1] & 0xc0) !== 0x80) return null
      const code = ((b0 & 0x1f) << 6) | (bytes[i + 1] & 0x3f)
      if (code < 0x80) return null
      units.push(code)
      i += 2
    } else if ((b0 & 0xf0) === 0xe0) {
      if (i + 2 >= bytes.length || (bytes[i + 1] & 0xc0) !== 0x80 || (bytes[i + 2] & 0xc0) !== 0x80) return null
      const code = ((b0 & 0x0f) << 12) | ((bytes[i + 1] & 0x3f) << 6) | (bytes[i + 2] & 0x3f)
      if (code < 0x800 || (code >= 0xd800 && code <= 0xdfff)) return null
      units.push(code)
      i += 3
    } else if ((b0 & 0xf8) === 0xf0) {
      if (
        i + 3 >= bytes.length ||
        (bytes[i + 1] & 0xc0) !== 0x80 ||
        (bytes[i + 2] & 0xc0) !== 0x80 ||
        (bytes[i + 3] & 0xc0) !== 0x80
      ) {
        return null
      }
      const point =
        ((b0 & 0x07) << 18) | ((bytes[i + 1] & 0x3f) << 12) | ((bytes[i + 2] & 0x3f) << 6) | (bytes[i + 3] & 0x3f)
      if (point < 0x10000 || point > 0x10ffff) return null
      const offset = point - 0x10000
      units.push(0xd800 + (offset >> 10), 0xdc00 + (offset & 0x3ff))
      i += 4
    } else {
      return null
    }
  }
  let text = ''
  const step = 2048
  for (let start = 0; start < units.length; start += step) {
    text += String.fromCharCode.apply(null, units.slice(start, start + step))
  }
  return text
}

export function crc16Ccitt(input, offset, length) {
  const bytes = input instanceof Uint8Array ? input : new Uint8Array(input)
  const start = typeof offset === 'number' ? offset : 0
  const end = typeof length === 'number' ? start + length : bytes.length
  let crc = 0xffff
  for (let i = start; i < end; i++) {
    crc ^= (bytes[i] & 0xff) << 8
    for (let bit = 0; bit < 8; bit++) {
      if ((crc & 0x8000) !== 0) crc = ((crc << 1) ^ 0x1021) & 0xffff
      else crc = (crc << 1) & 0xffff
    }
  }
  return crc & 0xffff
}
