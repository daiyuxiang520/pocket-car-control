import { crc16Ccitt, decodeUtf8, encodeUtf8 } from './utf8.mjs'

export const SERVICE_UUID = 'c7a45200-6b3e-4d91-a812-5f0e9c3d4b10'
export const MAILBOX_UUID = 'c7a45201-6b3e-4d91-a812-5f0e9c3d4b10'

export const PROTOCOL_VERSION = 1
export const MAX_ATT_BYTES = 20
export const HEADER_BYTES = 4
export const MAX_CHUNK_DATA = 16
export const CRC_BYTES = 2
export const MAX_MESSAGE_BYTES = 2048
export const MAX_CHUNKS = 129

export const TYPE_WATCH_IDLE = 0xb0
export const TYPE_WATCH_CHUNK = 0xb1
export const TYPE_PHONE_CURSOR = 0xb2
export const TYPE_PHONE_CHUNK = 0xb3
export const TYPE_PHONE_RESET = 0xb4
export const TYPE_WATCH_BYE = 0xbf

export const CURSOR_DONE = 0xff

export const RX_IDLE = 0x00
export const RX_PARTIAL = 0x01
export const RX_DELIVERED = 0x02
export const RX_CRC_ERROR = 0xee

const MAGIC_TAG = [0x50, 0x43, 0x43, 0x31] // "PCC1"

export function buildIdleFrame(rxState, lastRxMsgId) {
  return new Uint8Array([
    TYPE_WATCH_IDLE,
    PROTOCOL_VERSION,
    (rxState || 0) & 0xff,
    (lastRxMsgId || 0) & 0xff,
    MAGIC_TAG[0],
    MAGIC_TAG[1],
    MAGIC_TAG[2],
    MAGIC_TAG[3]
  ])
}

export function buildByeFrame() {
  return new Uint8Array([
    TYPE_WATCH_BYE,
    PROTOCOL_VERSION,
    0x00,
    0x00,
    MAGIC_TAG[0],
    MAGIC_TAG[1],
    MAGIC_TAG[2],
    MAGIC_TAG[3]
  ])
}

export function buildPhoneCursorFrame(msgId, cursorOrDone) {
  return new Uint8Array([
    TYPE_PHONE_CURSOR,
    msgId & 0xff,
    cursorOrDone & 0xff,
    0x00
  ])
}

export function buildPhoneResetFrame() {
  return new Uint8Array([TYPE_PHONE_RESET, PROTOCOL_VERSION, 0x00, 0x00])
}

export function packetizeMessage(typeByte, msgId, text) {
  if (typeByte !== TYPE_WATCH_CHUNK && typeByte !== TYPE_PHONE_CHUNK) {
    throw new Error('Unsupported chunk frame type')
  }
  const id = msgId & 0xff
  if (id < 1 || id > 255) throw new Error('Message ID must be 1..255')
  const payload = encodeUtf8(text)
  if (payload.length === 0 || payload.length > MAX_MESSAGE_BYTES) {
    throw new Error('Payload size out of bounds: ' + payload.length)
  }
  const crc = crc16Ccitt(payload, 0, payload.length)
  const framed = new Uint8Array(payload.length + CRC_BYTES)
  framed.set(payload, 0)
  framed[payload.length] = (crc >> 8) & 0xff
  framed[payload.length + 1] = crc & 0xff

  const totalChunks = Math.ceil(framed.length / MAX_CHUNK_DATA)
  const chunks = []
  for (let index = 0; index < totalChunks; index++) {
    const start = index * MAX_CHUNK_DATA
    const end = Math.min(framed.length, start + MAX_CHUNK_DATA)
    const sliceLen = end - start
    const packet = new Uint8Array(HEADER_BYTES + sliceLen)
    packet[0] = typeByte
    packet[1] = id
    packet[2] = index & 0xff
    packet[3] = totalChunks & 0xff
    for (let k = 0; k < sliceLen; k++) {
      packet[HEADER_BYTES + k] = framed[start + k]
    }
    chunks.push(packet)
  }
  return chunks
}

export function parseFrame(rawInput) {
  if (!rawInput) return null
  const bytes = rawInput instanceof Uint8Array ? rawInput : new Uint8Array(rawInput)
  if (bytes.length < HEADER_BYTES || bytes.length > MAX_ATT_BYTES) return null
  const type = bytes[0]
  if (type === TYPE_WATCH_IDLE || type === TYPE_WATCH_BYE) {
    if (bytes.length !== 8 || bytes[1] !== PROTOCOL_VERSION) return null
    if (
      bytes[4] !== MAGIC_TAG[0] ||
      bytes[5] !== MAGIC_TAG[1] ||
      bytes[6] !== MAGIC_TAG[2] ||
      bytes[7] !== MAGIC_TAG[3]
    ) {
      return null
    }
    return {
      type,
      version: bytes[1],
      rxState: bytes[2],
      lastRxMsgId: bytes[3]
    }
  }
  if (type === TYPE_PHONE_CURSOR) {
    if (bytes.length !== 4 || bytes[1] === 0) return null
    const cursor = bytes[2]
    if (cursor !== CURSOR_DONE && cursor >= MAX_CHUNKS) return null
    return { type, msgId: bytes[1], cursor }
  }
  if (type === TYPE_PHONE_RESET) {
    if (bytes.length !== 4 || bytes[1] !== PROTOCOL_VERSION) return null
    return { type, version: bytes[1] }
  }
  if (type === TYPE_WATCH_CHUNK || type === TYPE_PHONE_CHUNK) {
    const msgId = bytes[1]
    const index = bytes[2]
    const total = bytes[3]
    const dataLen = bytes.length - HEADER_BYTES
    if (msgId === 0 || total < 1 || total > MAX_CHUNKS || index >= total || dataLen < 1) return null
    if (index < total - 1 && dataLen !== MAX_CHUNK_DATA) return null
    return {
      type,
      msgId,
      index,
      total,
      data: bytes.slice(HEADER_BYTES)
    }
  }
  return null
}

export function createChunkAssembler(expectedType) {
  let activeMsgId = 0
  let activeTotal = 0
  let parts = null
  let receivedCount = 0

  function reset() {
    activeMsgId = 0
    activeTotal = 0
    parts = null
    receivedCount = 0
  }

  function accept(rawPacket) {
    const parsed = parseFrame(rawPacket)
    if (!parsed || parsed.type !== expectedType) return { status: 'invalid', msgId: 0 }
    if (parsed.msgId !== activeMsgId || parsed.total !== activeTotal || parsed.index === 0 && receivedCount === 0) {
      if (parsed.msgId !== activeMsgId || parsed.total !== activeTotal) {
        activeMsgId = parsed.msgId
        activeTotal = parsed.total
        parts = new Array(parsed.total)
        receivedCount = 0
      }
    }
    if (!parts[parsed.index]) {
      parts[parsed.index] = parsed.data
      receivedCount += 1
    } else {
      parts[parsed.index] = parsed.data
    }

    let nextMissing = -1
    for (let i = 0; i < activeTotal; i++) {
      if (!parts[i]) {
        nextMissing = i
        break
      }
    }
    if (nextMissing !== -1) {
      return { status: 'partial', msgId: activeMsgId, nextIndex: nextMissing }
    }

    let totalBytes = 0
    for (let i = 0; i < activeTotal; i++) totalBytes += parts[i].length
    const msgId = activeMsgId
    if (totalBytes <= CRC_BYTES || totalBytes > MAX_MESSAGE_BYTES + CRC_BYTES) {
      reset()
      return { status: 'bounds_error', msgId }
    }
    const merged = new Uint8Array(totalBytes)
    let offset = 0
    for (let i = 0; i < activeTotal; i++) {
      merged.set(parts[i], offset)
      offset += parts[i].length
    }
    reset()
    const payloadLen = totalBytes - CRC_BYTES
    const expectedCrc = ((merged[payloadLen] & 0xff) << 8) | (merged[payloadLen + 1] & 0xff)
    const actualCrc = crc16Ccitt(merged, 0, payloadLen)
    if (expectedCrc !== actualCrc) {
      return { status: 'crc_error', msgId }
    }
    const payloadBytes = merged.slice(0, payloadLen)
    const text = decodeUtf8(payloadBytes)
    if (text === null) return { status: 'utf8_error', msgId }
    return { status: 'complete', msgId, text, bytes: payloadBytes }
  }

  return { accept, reset }
}

export function createWatchMailbox(maxQueue) {
  const limit = typeof maxQueue === 'number' && maxQueue > 0 ? maxQueue : 16
  const queue = []
  let nextTxId = 1
  let closing = false
  let rxState = RX_IDLE
  let lastRxMsgId = 0
  const inbound = createChunkAssembler(TYPE_PHONE_CHUNK)

  function allocateMsgId() {
    const id = nextTxId
    nextTxId = nextTxId >= 255 ? 1 : nextTxId + 1
    return id
  }

  function enqueue(text) {
    if (closing) return 0
    const id = allocateMsgId()
    const chunks = packetizeMessage(TYPE_WATCH_CHUNK, id, text)
    if (queue.length >= limit) queue.shift()
    queue.push({ msgId: id, chunks, cursor: 0 })
    return id
  }

  function readNextPacket() {
    if (closing) return buildByeFrame()
    if (queue.length === 0) return buildIdleFrame(rxState, lastRxMsgId)
    const head = queue[0]
    const index = head.cursor >= 0 && head.cursor < head.chunks.length ? head.cursor : 0
    return head.chunks[index]
  }

  function handleWrite(rawPacket) {
    const parsed = parseFrame(rawPacket)
    if (!parsed) return { kind: 'invalid' }
    if (parsed.type === TYPE_PHONE_RESET) {
      inbound.reset()
      rxState = RX_IDLE
      if (queue.length > 0) queue[0].cursor = 0
      return { kind: 'reset' }
    }
    if (parsed.type === TYPE_PHONE_CURSOR) {
      if (queue.length > 0 && queue[0].msgId === parsed.msgId) {
        if (parsed.cursor === CURSOR_DONE) {
          queue.shift()
          return { kind: 'dequeued', msgId: parsed.msgId }
        }
        if (parsed.cursor < queue[0].chunks.length) {
          queue[0].cursor = parsed.cursor
          return { kind: 'cursor', msgId: parsed.msgId, cursor: parsed.cursor }
        }
      }
      return { kind: 'stale_cursor', msgId: parsed.msgId }
    }
    if (parsed.type === TYPE_PHONE_CHUNK) {
      const result = inbound.accept(rawPacket)
      if (result.status === 'partial') {
        rxState = RX_PARTIAL
        lastRxMsgId = result.msgId
        return { kind: 'partial', msgId: result.msgId }
      }
      if (result.status === 'complete') {
        rxState = RX_DELIVERED
        lastRxMsgId = result.msgId
        return { kind: 'message', msgId: result.msgId, text: result.text }
      }
      rxState = RX_CRC_ERROR
      lastRxMsgId = result.msgId
      return { kind: 'error', reason: result.status, msgId: result.msgId }
    }
    return { kind: 'ignored' }
  }

  function markClosing(flag) {
    closing = !!flag
    if (closing) {
      queue.length = 0
      inbound.reset()
    }
  }

  function resetSession() {
    closing = false
    rxState = RX_IDLE
    lastRxMsgId = 0
    inbound.reset()
    if (queue.length > 0) queue[0].cursor = 0
  }

  function clearAll() {
    queue.length = 0
    resetSession()
  }

  return {
    enqueue,
    readNextPacket,
    handleWrite,
    markClosing,
    resetSession,
    clearAll,
    pendingCount: function () { return queue.length }
  }
}
