import test from 'node:test'
import assert from 'node:assert/strict'

import {
  CURSOR_DONE,
  TYPE_PHONE_CHUNK,
  TYPE_WATCH_BYE,
  TYPE_WATCH_CHUNK,
  buildPhoneCursorFrame,
  createChunkAssembler,
  packetizeMessage,
  parseFrame
} from '../src/lib/frames.mjs'
import {
  DISCONNECT_READVERTISE_MS,
  HEALTH_INTERVAL_MS,
  READVERTISE_AFTER_MS,
  REOPEN_AFTER_MS,
  createBleMailboxServer
} from '../src/lib/ble-server-core.mjs'

function createFakeBleEnvironment(options = {}) {
  let nowMs = 1000
  let nextTimerId = 1
  const timers = new Map()
  const events = []
  let failAddCount = options.failAddCount || 0

  let readCb = null
  let writeCb = null
  let connCb = null
  let lastResponse = null
  let advertiseCount = 0

  const gattInstance = {
    addService(svc) {
      if (failAddCount > 0) {
        failAddCount -= 1
        return false
      }
      events.push(['addService', svc.serviceUuid])
      return true
    },
    removeService(uuid) { events.push(['removeService', uuid]) },
    startAdvertising(_setting, advData) {
      advertiseCount += 1
      events.push(['startAdvertising', advData.serviceUuids[0]])
    },
    stopAdvertising() { events.push(['stopAdvertising']) },
    subscribeCharacteristicRead(obj) { readCb = obj.callback },
    unsubscribeCharacteristicRead() { readCb = null },
    subscribeCharacteristicWrite(obj) { writeCb = obj.callback },
    unsubscribeCharacteristicWrite() { writeCb = null },
    subscribeConnectStateChange(obj) { connCb = obj.callback },
    unsubscribeConnectStateChange() { connCb = null },
    sendResponse(resp) {
      lastResponse = resp
      events.push(['sendResponse', resp.transId, resp.status, new Uint8Array(resp.value).length])
    },
    close() { events.push(['close']) }
  }

  const ble = {
    BLE: {
      createGattServer() {
        events.push(['createGattServer'])
        return gattInstance
      }
    }
  }

  function schedule(fn, delay) {
    const id = nextTimerId++
    timers.set(id, { due: nowMs + delay, fn })
    return id
  }

  function cancelSchedule(id) {
    timers.delete(id)
  }

  function advance(ms) {
    const target = nowMs + ms
    while (true) {
      let earliestId = null
      let earliestDue = Infinity
      for (const [id, entry] of timers.entries()) {
        if (entry.due <= target && entry.due < earliestDue) {
          earliestDue = entry.due
          earliestId = id
        }
      }
      if (earliestId === null) break
      const task = timers.get(earliestId)
      timers.delete(earliestId)
      nowMs = task.due
      task.fn()
    }
    nowMs = target
  }

  return {
    ble,
    schedule,
    cancelSchedule,
    now: () => nowMs,
    advance,
    events,
    getAdvertiseCount: () => advertiseCount,
    triggerConnectUsingTransId(deviceId, stateCode) {
      // Simulates BlueOS quirk where connection state arrives in `transId` instead of `state`
      connCb({ deviceId, transId: stateCode })
    },
    triggerConnectUsingState(deviceId, stateCode) {
      connCb({ deviceId, state: stateCode })
    },
    phoneRead(transId = 1) {
      lastResponse = null
      readCb({ deviceId: 'AA:BB:CC:DD:EE:FF', transId, offset: 0 })
      return new Uint8Array(lastResponse.value)
    },
    phoneWrite(packet, transId = 2, needRsp = true) {
      lastResponse = null
      const copy = new Uint8Array(packet)
      writeCb({ deviceId: 'AA:BB:CC:DD:EE:FF', transId, offset: 0, needRsp, value: copy.buffer })
      return lastResponse
    }
  }
}

test('GATT server replies to ATT write synchronously before dispatching reassembled message', () => {
  const env = createFakeBleEnvironment()
  const receivedOrder = []
  const server = createBleMailboxServer({
    ble: env.ble,
    schedule: env.schedule,
    cancelSchedule: env.cancelSchedule,
    now: env.now,
    hooks: {
      onMessage(text) {
        // Verify sendResponse was ALREADY recorded in env.events before onMessage fires
        const lastEvt = env.events[env.events.length - 1]
        receivedOrder.push({ priorEvent: lastEvt[0], text })
      }
    }
  })

  assert.equal(server.start(), true)
  env.triggerConnectUsingTransId('AA:BB:CC:DD:EE:FF', 2)
  assert.equal(server.isConnected(), true)

  const replyJson = JSON.stringify({
    v: 1,
    id: 'hello_1',
    type: 'hello-reply',
    phoneApp: '0.6.14',
    protocol: 1,
    brand: 'DEEPAL_EXTERNAL',
    brandName: '深蓝汽车',
    features: ['confirm', 'cancel', 'refresh', 'compact_execute_ack']
  })
  const chunks = packetizeMessage(TYPE_PHONE_CHUNK, 9, replyJson)
  for (let i = 0; i < chunks.length; i++) {
    const resp = env.phoneWrite(chunks[i], 100 + i, true)
    assert.equal(resp.status, 0)
  }
  assert.equal(receivedOrder.length, 1)
  assert.equal(receivedOrder[0].priorEvent, 'sendResponse')
  assert.equal(receivedOrder[0].text, replyJson)

  // Queue watch outbound request and verify multi-chunk read + BYE on prepareExit
  server.sendJson({ v: 1, id: 'st_1', type: 'status' })
  const rx = createChunkAssembler(TYPE_WATCH_CHUNK)
  let first = env.phoneRead(201)
  assert.equal(parseFrame(first).type, TYPE_WATCH_CHUNK)
  let step = rx.accept(first)
  while (step.status === 'partial') {
    env.phoneWrite(buildPhoneCursorFrame(step.msgId, step.nextIndex))
    step = rx.accept(env.phoneRead())
  }
  assert.equal(step.status, 'complete')
  assert.equal(JSON.parse(step.text).type, 'status')
  env.phoneWrite(buildPhoneCursorFrame(step.msgId, CURSOR_DONE))

  server.prepareExit()
  const byePacket = env.phoneRead(299)
  assert.equal(parseFrame(byePacket).type, TYPE_WATCH_BYE)
  server.close()
})

test('watchdog recovers failed addService and re-advertises after idle and disconnect', () => {
  const env = createFakeBleEnvironment({ failAddCount: 1 })
  const server = createBleMailboxServer({
    ble: env.ble,
    schedule: env.schedule,
    cancelSchedule: env.cancelSchedule,
    now: env.now
  })

  // Initial addService fails
  assert.equal(server.start(), false)
  assert.equal(server.isServiceReady(), false)

  // Advance past REOPEN_AFTER_MS -> watchdog rebuilds GATT server and succeeds
  env.advance(REOPEN_AFTER_MS + HEALTH_INTERVAL_MS)
  assert.equal(server.isServiceReady(), true)
  const advAfterRecover = env.getAdvertiseCount()
  assert.ok(advAfterRecover >= 1)

  // Advance past READVERTISE_AFTER_MS while disconnected -> watchdog re-requests advertising
  env.advance(READVERTISE_AFTER_MS + HEALTH_INTERVAL_MS)
  assert.ok(env.getAdvertiseCount() > advAfterRecover)

  // Connect then disconnect -> re-advertises after DISCONNECT_READVERTISE_MS
  env.triggerConnectUsingState('AA:BB:CC:DD:EE:FF', 2)
  const advWhileConnected = env.getAdvertiseCount()
  env.advance(READVERTISE_AFTER_MS * 2)
  assert.equal(env.getAdvertiseCount(), advWhileConnected, 'must not re-advertise while connected')

  env.triggerConnectUsingState('AA:BB:CC:DD:EE:FF', 0)
  env.advance(DISCONNECT_READVERTISE_MS + 50)
  assert.equal(env.getAdvertiseCount(), advWhileConnected + 1)
  server.close()
})
