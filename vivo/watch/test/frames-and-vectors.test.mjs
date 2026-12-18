import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

import { crc16Ccitt, decodeUtf8, encodeUtf8 } from '../src/lib/utf8.mjs'
import {
  CURSOR_DONE,
  MAX_ATT_BYTES,
  MAX_MESSAGE_BYTES,
  RX_DELIVERED,
  TYPE_PHONE_CHUNK,
  TYPE_WATCH_BYE,
  TYPE_WATCH_CHUNK,
  TYPE_WATCH_IDLE,
  buildByeFrame,
  buildIdleFrame,
  buildPhoneCursorFrame,
  createChunkAssembler,
  createWatchMailbox,
  packetizeMessage,
  parseFrame
} from '../src/lib/frames.mjs'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const vectorPath = path.join(__dirname, 'fixtures/ble-vectors.json')

test('UTF-8 and CRC-16/CCITT-FALSE match standard test vectors including surrogate pairs', () => {
  const check = encodeUtf8('123456789')
  assert.equal(crc16Ccitt(check), 0x29b1)

  const samples = [
    '{"v":1,"id":"hello_1","type":"hello"}',
    '{"v":1,"id":"st_2","type":"reply","status":"ready","vehicleName":"深蓝S07🚗","message":"已读取手机车况"}',
    '边界长度测试_' + '甲乙丙丁'.repeat(120)
  ]
  for (const sample of samples) {
    const encoded = encodeUtf8(sample)
    assert.deepEqual(Array.from(encoded), Array.from(Buffer.from(sample, 'utf8')))
    assert.equal(decodeUtf8(encoded), sample)
  }

  // Reject invalid UTF-8 sequences cleanly
  assert.equal(decodeUtf8(new Uint8Array([0xc0, 0xaf])), null)
  assert.equal(decodeUtf8(new Uint8Array([0xed, 0xa0, 0x80])), null)
})

test('20-byte chunk packetizer and assembler handle boundaries and reject corruption', () => {
  const maxPayload = 'x'.repeat(MAX_MESSAGE_BYTES)
  const chunks = packetizeMessage(TYPE_PHONE_CHUNK, 42, maxPayload)
  assert.equal(chunks.length, 129)
  for (const packet of chunks) {
    assert.ok(packet.length <= MAX_ATT_BYTES)
  }

  const assembler = createChunkAssembler(TYPE_PHONE_CHUNK)
  for (let i = 0; i < chunks.length - 1; i++) {
    const step = assembler.accept(chunks[i])
    assert.equal(step.status, 'partial')
    assert.equal(step.nextIndex, i + 1)
  }
  const done = assembler.accept(chunks[chunks.length - 1])
  assert.equal(done.status, 'complete')
  assert.equal(done.msgId, 42)
  assert.equal(done.text, maxPayload)

  // Tamper one byte -> must report crc_error
  const badChunks = packetizeMessage(TYPE_PHONE_CHUNK, 7, '{"v":1,"id":"hello_7","type":"hello"}')
  badChunks[0][5] ^= 0xff
  for (let i = 0; i < badChunks.length - 1; i++) assembler.accept(badChunks[i])
  const corrupted = assembler.accept(badChunks[badChunks.length - 1])
  assert.equal(corrupted.status, 'crc_error')
})

test('watch mailbox supports idempotent cursor reads, dequeue, and BYE closing marker', () => {
  const mailbox = createWatchMailbox(4)
  assert.equal(parseFrame(mailbox.readNextPacket()).type, TYPE_WATCH_IDLE)

  const msg = '{"v":1,"id":"prep_101","type":"prepare","action":"trunk","brand":"DEEPAL_EXTERNAL","controlDirection":"open"}'
  const id = mailbox.enqueue(msg)
  assert.equal(id, 1)

  // Duplicate read without cursor advance returns chunk 0 again (idempotent on BLE retry)
  const firstRead = parseFrame(mailbox.readNextPacket())
  const duplicateRead = parseFrame(mailbox.readNextPacket())
  assert.equal(firstRead.type, TYPE_WATCH_CHUNK)
  assert.equal(firstRead.index, 0)
  assert.equal(duplicateRead.index, 0)

  const assembler = createChunkAssembler(TYPE_WATCH_CHUNK)
  let step = assembler.accept(mailbox.readNextPacket())
  while (step.status === 'partial') {
    mailbox.handleWrite(buildPhoneCursorFrame(id, step.nextIndex))
    step = assembler.accept(mailbox.readNextPacket())
  }
  assert.equal(step.status, 'complete')
  assert.equal(step.text, msg)

  mailbox.handleWrite(buildPhoneCursorFrame(id, CURSOR_DONE))
  assert.equal(mailbox.pendingCount(), 0)
  assert.equal(parseFrame(mailbox.readNextPacket()).type, TYPE_WATCH_IDLE)

  mailbox.markClosing(true)
  assert.equal(parseFrame(mailbox.readNextPacket()).type, TYPE_WATCH_BYE)
  assert.deepEqual(Array.from(mailbox.readNextPacket()), Array.from(buildByeFrame()))
})

test('cross-language BLE wire vectors match fixture byte-for-byte', () => {
  assert.equal(fs.existsSync(vectorPath), true, 'ble-vectors.json fixture must exist')
  const fixture = JSON.parse(fs.readFileSync(vectorPath, 'utf8'))

  assert.equal(
    Buffer.from(buildIdleFrame(RX_DELIVERED, 19)).toString('hex'),
    fixture.idleDelivered19Hex
  )
  assert.equal(Buffer.from(buildByeFrame()).toString('hex'), fixture.byeHex)
  assert.equal(
    Buffer.from(buildPhoneCursorFrame(5, CURSOR_DONE)).toString('hex'),
    fixture.cursorDone5Hex
  )

  for (const item of fixture.messages) {
    const bytes = encodeUtf8(item.text)
    assert.equal(crc16Ccitt(bytes), item.crc16)
    const watchChunks = packetizeMessage(TYPE_WATCH_CHUNK, item.msgId, item.text).map(c => Buffer.from(c).toString('hex'))
    const phoneChunks = packetizeMessage(TYPE_PHONE_CHUNK, item.msgId, item.text).map(c => Buffer.from(c).toString('hex'))
    assert.deepEqual(watchChunks, item.watchChunksHex)
    assert.deepEqual(phoneChunks, item.phoneChunksHex)
  }
})
