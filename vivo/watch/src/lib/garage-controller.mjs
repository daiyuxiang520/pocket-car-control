// Pure ES2015 car-control state machine for BlueOS watches.
// Speaks the standard pocket-car-control BandMessage v1 JSON protocol over BLE GATT.

export const PROTOCOL_VERSION = 1
export const MIN_PHONE_APP = '0.1.14'
export const SNAPSHOT_STORAGE_KEY = 'pcc.snapshot.v1'
export const STATUS_POLL_MS = 12000
export const PHONE_CONFIRM_POLL_MS = 2500
export const POST_EXECUTE_SYNC_MS = 1500
export const REQUEST_TIMEOUT_MS = 9500
export const TOAST_DURATION_MS = 2800

export const ACTIONS = [
  ['lock', '车锁'],
  ['climate', '空调'],
  ['window_vent', '窗微开'],
  ['trunk', '后备箱'],
  ['find', '寻车'],
  ['window_open', '窗全开'],
  ['window_toggle', '切换车窗'],
  ['heat', '快升温'],
  ['cool', '快降温'],
  ['purify', '净化'],
  ['defrost', '除霜'],
  ['li_remote', '授权驾驶'],
  ['li_frunk', '前备厢'],
  ['li_left', '左侧滑门'],
  ['li_right', '右侧滑门'],
  ['li_wheel', '方向盘加热'],
  ['sentry', '哨兵'],
  ['unlock', '解锁'],
  ['climate_toggle', '空调'],
  ['lynk_unlock', '功能1'],
  ['lynk_window', '功能2'],
  ['lynk_kjck', '功能3'],
  ['lynk_ccqk', '功能4']
]

const WINDOW_ACTIONS = ['window_vent', 'window_open']
const SWITCH_LABELS = {
  li_remote: '授权驾驶',
  li_frunk: '前备厢',
  li_left: '左侧滑门',
  li_right: '右侧滑门',
  li_wheel: '方向盘加热',
  climate: '空调',
  trunk: '后备箱',
  heat: '升温',
  cool: '降温',
  purify: '净化',
  defrost: '除霜',
  sentry: '哨兵'
}
const BUILTIN_REQUIRED_STATUS = ['GALAXY', 'GEELY']

function isKnownAction(id) {
  for (let i = 0; i < ACTIONS.length; i++) {
    if (ACTIONS[i][0] === id) return true
  }
  return false
}

function baseActionLabel(id) {
  for (let i = 0; i < ACTIONS.length; i++) {
    if (ACTIONS[i][0] === id) return ACTIONS[i][1]
  }
  return id
}

function needsDirection(action, hasDirectionMap) {
  if (action === 'lock') return hasDirectionMap
  return WINDOW_ACTIONS.indexOf(action) !== -1 || !!SWITCH_LABELS[action]
}

export function resolveControlDirections(directions, lockState) {
  const out = {}
  if (directions && typeof directions === 'object') {
    for (let i = 0; i < ACTIONS.length; i++) {
      const action = ACTIONS[i][0]
      const dir = directions[action]
      const valid = action === 'lock'
        ? (dir === 'lock' || dir === 'unlock')
        : (needsDirection(action, true) && (dir === 'open' || dir === 'close'))
      if (valid) out[action] = dir
    }
  } else if (lockState === 'locked' || lockState === 'unlocked') {
    out.lock = lockState === 'locked' ? 'unlock' : 'lock'
  }
  return out
}

export function formatControlLabel(action, direction, lynkLabels) {
  if (lynkLabels && typeof lynkLabels[action] === 'string' && lynkLabels[action]) {
    return lynkLabels[action]
  }
  if (action === 'lock') {
    if (direction === 'lock') return '上锁'
    if (direction === 'unlock') return '解锁'
  }
  if (WINDOW_ACTIONS.indexOf(action) !== -1 && direction === 'close') return '关窗'
  if (SWITCH_LABELS[action] && (direction === 'open' || direction === 'close')) {
    return (direction === 'open' ? '开' : '关') + SWITCH_LABELS[action]
  }
  return baseActionLabel(action)
}

function parseVersionParts(value) {
  const match = typeof value === 'string' && /^(\d+)\.(\d+)\.(\d+)/.exec(value)
  return match ? [Number(match[1]), Number(match[2]), Number(match[3])] : null
}

function checkCompatibility(reply) {
  if (reply.v !== PROTOCOL_VERSION || reply.protocol !== PROTOCOL_VERSION) {
    return '请将手机和手表更新到配套版本'
  }
  const phone = parseVersionParts(reply.phoneApp)
  if (!phone) return ''
  const min = parseVersionParts(MIN_PHONE_APP)
  for (let i = 0; i < 3; i++) {
    if (phone[i] < min[i]) return '请更新手机端「口袋车控」版本'
    if (phone[i] > min[i]) break
  }
  return ''
}

function validKm(value) {
  return typeof value === 'number' && isFinite(value) && value >= 0 ? Math.round(value) : null
}

function validPercent(value) {
  return typeof value === 'number' && isFinite(value) && value >= 0 && value <= 100 ? Math.round(value) : null
}

export function formatVehicleDisplay(rawVehicle, brand) {
  const data = rawVehicle && typeof rawVehicle === 'object' ? rawVehicle : {}
  const totalKm = validKm(data.totalKm)
  const electricKm = validKm(data.electricKm)
  const fuelKm = validKm(data.fuelKm)
  const electricPercent = validPercent(data.electricPercent)
  const fuelPercent = validPercent(data.fuelPercent)

  let heroValue = '—'
  let heroUnit = 'km'
  if (totalKm !== null) {
    heroValue = String(totalKm)
  } else if (electricKm !== null && fuelKm === null) {
    heroValue = String(electricKm)
  } else if (electricPercent !== null && fuelPercent === null && fuelKm === null) {
    heroValue = String(electricPercent)
    heroUnit = '%'
  }

  const energyItems = []
  if (electricKm !== null || electricPercent !== null) {
    const label = electricKm !== null
      ? ('电 ' + electricKm + ' km' + (electricPercent !== null ? ' · ' + electricPercent + '%' : ''))
      : ('电量 ' + electricPercent + '%')
    energyItems.push({
      id: 'electric',
      text: label,
      percent: electricPercent !== null ? electricPercent : 0,
      hasBar: electricPercent !== null
    })
  }
  if (fuelKm !== null || fuelPercent !== null) {
    const label = fuelKm !== null
      ? ('油 ' + fuelKm + ' km' + (fuelPercent !== null ? ' · ' + fuelPercent + '%' : ''))
      : ('油量 ' + fuelPercent + '%')
    energyItems.push({
      id: 'fuel',
      text: label,
      percent: fuelPercent !== null ? fuelPercent : 0,
      hasBar: fuelPercent !== null
    })
  }

  const rawMotion = typeof data.motion === 'string' ? data.motion.trim() : ''
  const ignoredMotions = ['', '状态未知', '未知', '--', '—']
  const motion = BUILTIN_REQUIRED_STATUS.indexOf(brand) === -1 && ignoredMotions.indexOf(rawMotion) !== -1
    ? ''
    : (rawMotion || '状态未知')

  const updatedLabel = typeof data.updatedLabel === 'string' && data.updatedLabel.trim()
    ? data.updatedLabel.trim()
    : '等待车况'

  return {
    heroValue,
    heroUnit: heroValue === '—' ? '' : heroUnit,
    energyItems,
    motion,
    updatedLabel,
    hasReading: (typeof data.updatedAt === 'number' && data.updatedAt > 0) || heroValue !== '—' || energyItems.length > 0
  }
}

export function createGarageController(options) {
  const cfg = options || {}
  const transport = cfg.transport
  const storage = cfg.storage || null
  const haptics = cfg.haptics || null
  const brightness = cfg.brightness || null
  const onRender = cfg.onRender || function () {}
  const schedule = cfg.schedule || function (fn, ms) {
    return typeof setTimeout === 'function' ? setTimeout(fn, ms) : null
  }
  const cancelSchedule = cfg.cancelSchedule || function (handle) {
    if (handle !== null && handle !== undefined && typeof clearTimeout === 'function') clearTimeout(handle)
  }
  const clock = cfg.now || function () { return Date.now() }

  let seq = 1
  let visible = false
  let bleConnected = false
  let handshakeDone = false
  let hapticsEnabled = true
  let features = ['confirm', 'cancel', 'refresh']
  let brand = ''
  let brandName = ''
  let pendingReq = null
  let requestTimer = null
  let pollTimer = null
  let toastTimer = null
  let keepScreenTimer = null

  let mappedActions = []
  let availableActions = []
  let blockedReasons = {}
  let controlDirections = {}
  let controlStates = {}
  let lynkLabels = {}
  let lockState = ''
  let phoneConfirmation = false
  let controlPending = false
  let controlNotice = ''
  let compatibilityError = ''

  const view = {
    vehicleName: '我的座驾',
    connectionText: '等待手机连接',
    connectionOnline: false,
    heroValue: '—',
    heroUnit: '',
    motion: '',
    energyItems: [],
    updatedText: '打开手机端「口袋车控」连接',
    isCached: false,
    refreshing: false,
    slots: [],
    emptyText: '连接手机后显示四个车控按钮',
    confirmVisible: false,
    confirmAction: '',
    confirmToken: '',
    confirmTitle: '',
    confirmBody: '',
    executing: false,
    toastText: ''
  }

  function nextId(prefix) {
    const id = prefix + '_' + String(seq) + '_' + String(clock() % 1000000)
    seq = seq >= 99999 ? 1 : seq + 1
    return id
  }

  function emit() {
    onRender(Object.assign({}, view, {
      energyItems: view.energyItems.slice(),
      slots: view.slots.slice()
    }))
  }

  function pulseShort() {
    if (!hapticsEnabled || !haptics || typeof haptics.short !== 'function') return
    try { haptics.short() } catch (_e) {}
  }

  function pulseFailure() {
    if (!hapticsEnabled || !haptics || typeof haptics.short !== 'function') return
    try {
      haptics.short()
      schedule(function () {
        try { haptics.short() } catch (_e) {}
      }, 180)
    } catch (_e) {}
  }

  function showToast(text) {
    if (!text) return
    cancelSchedule(toastTimer)
    view.toastText = text
    emit()
    toastTimer = schedule(function () {
      toastTimer = null
      view.toastText = ''
      emit()
    }, TOAST_DURATION_MS)
  }

  function renewKeepScreenOn() {
    if (!visible || !brightness || typeof brightness.setKeepScreenOn !== 'function') return
    cancelSchedule(keepScreenTimer)
    try { brightness.setKeepScreenOn(true) } catch (_e) {}
    keepScreenTimer = schedule(function () {
      keepScreenTimer = null
      try { brightness.setKeepScreenOn(false) } catch (_e) {}
    }, 90000)
  }

  function releaseKeepScreenOn() {
    cancelSchedule(keepScreenTimer)
    keepScreenTimer = null
    if (!brightness || typeof brightness.setKeepScreenOn !== 'function') return
    try { brightness.setKeepScreenOn(false) } catch (_e) {}
  }

  function rebuildSlots() {
    const rows = []
    for (let i = 0; i < mappedActions.length && i < 4; i++) {
      const action = mappedActions[i]
      const dir = controlDirections[action] || ''
      const label = formatControlLabel(action, dir, lynkLabels)
      const state = controlStates[action] || ''
      const isAvailable = bleConnected && handshakeDone && !controlPending && availableActions.indexOf(action) !== -1
      const isLoading = state === 'loading' || (view.executing && view.confirmAction === action)
      const blocked = blockedReasons[action] || ''
      let hint = ''
      if (isLoading) hint = '执行中'
      else if (phoneConfirmation) hint = '待手机确认'
      else if (!bleConnected || !handshakeDone) hint = '离线'
      else if (!isAvailable && blocked) hint = blocked.slice(0, 8)
      else if (action === 'lock' && (lockState === 'locked' || lockState === 'unlocked')) {
        hint = lockState === 'locked' ? '当前已锁' : '当前未锁'
      } else if (dir === 'close') {
        hint = '当前已开'
      }
      rows.push({
        id: action,
        label,
        hint,
        ready: isAvailable && !isLoading,
        active: dir === 'close' || (action === 'lock' && lockState === 'unlocked'),
        loading: isLoading
      })
    }
    view.slots = rows
    if (compatibilityError) {
      view.emptyText = compatibilityError
    } else if (controlNotice) {
      view.emptyText = controlNotice
    } else if (!bleConnected || !handshakeDone) {
      view.emptyText = '在手机「穿戴设备 → 蓝河手表」点击连接'
    } else {
      view.emptyText = '请在手机端绑定官方车控小组件'
    }
  }

  function loadCachedSnapshot() {
    if (!storage || typeof storage.get !== 'function') return
    try {
      storage.get(SNAPSHOT_STORAGE_KEY, function (raw) {
        if (!raw || handshakeDone) return
        try {
          const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw
          if (!parsed || typeof parsed !== 'object') return
          if (typeof parsed.vehicleName === 'string' && parsed.vehicleName.trim()) {
            view.vehicleName = parsed.vehicleName.trim().slice(0, 24)
          }
          const formatted = formatVehicleDisplay(parsed.vehicle, parsed.brand || '')
          if (formatted.hasReading) {
            view.heroValue = formatted.heroValue
            view.heroUnit = formatted.heroUnit
            view.energyItems = formatted.energyItems
            view.motion = formatted.motion
            view.updatedText = '缓存 · ' + formatted.updatedLabel
            view.isCached = true
            emit()
          }
        } catch (_e) {}
      })
    } catch (_e) {}
  }

  function saveCachedSnapshot(vehicleObj) {
    if (!storage || typeof storage.set !== 'function' || !vehicleObj) return
    try {
      const record = JSON.stringify({
        brand,
        vehicleName: view.vehicleName,
        vehicle: vehicleObj
      })
      storage.set(SNAPSHOT_STORAGE_KEY, record)
    } catch (_e) {}
  }

  function clearPendingRequest() {
    cancelSchedule(requestTimer)
    requestTimer = null
    pendingReq = null
    view.refreshing = false
  }

  function sendRequest(payload, timeoutMs) {
    if (!transport || !bleConnected) return false
    clearPendingRequest()
    pendingReq = payload
    transport.sendJson(payload)
    requestTimer = schedule(function () {
      requestTimer = null
      const timedOut = pendingReq
      pendingReq = null
      view.refreshing = false
      view.executing = false
      rebuildSlots()
      if (timedOut && (timedOut.type === 'prepare' || timedOut.type === 'execute' || timedOut.type === 'refresh')) {
        pulseFailure()
        showToast(timedOut.type === 'execute' ? '未收到手机回执，请核对车辆状态' : '手机响应超时，请重试')
      } else {
        emit()
      }
    }, timeoutMs || REQUEST_TIMEOUT_MS)
    return true
  }

  function scheduleStatusPoll(delayMs) {
    cancelSchedule(pollTimer)
    pollTimer = null
    if (!visible || !bleConnected || !handshakeDone || compatibilityError) return
    const wait = typeof delayMs === 'number'
      ? delayMs
      : (phoneConfirmation ? PHONE_CONFIRM_POLL_MS : STATUS_POLL_MS)
    pollTimer = schedule(function () {
      pollTimer = null
      if (!visible || !bleConnected || !handshakeDone || pendingReq || view.confirmVisible) {
        scheduleStatusPoll()
        return
      }
      requestStatus()
    }, wait)
  }

  function requestHello() {
    if (!bleConnected) return
    sendRequest({ v: PROTOCOL_VERSION, id: nextId('hello'), type: 'hello' }, 5000)
  }

  function requestStatus() {
    if (!bleConnected || !handshakeDone) return
    sendRequest({ v: PROTOCOL_VERSION, id: nextId('status'), type: 'status' }, REQUEST_TIMEOUT_MS)
  }

  function applyStatePayload(msg) {
    if (typeof msg.brand === 'string') brand = msg.brand
    if (typeof msg.brandName === 'string') brandName = msg.brandName
    if (typeof msg.haptics === 'boolean') hapticsEnabled = msg.haptics
    if (typeof msg.vehicleName === 'string' && msg.vehicleName.trim()) {
      view.vehicleName = msg.vehicleName.trim().slice(0, 24)
    }
    if (msg.vehicle && typeof msg.vehicle === 'object') {
      const formatted = formatVehicleDisplay(msg.vehicle, brand)
      view.heroValue = formatted.heroValue
      view.heroUnit = formatted.heroUnit
      view.energyItems = formatted.energyItems
      view.motion = formatted.motion
      view.isCached = !!msg.vehicleCached
      view.updatedText = (view.isCached ? '缓存 · ' : '') + formatted.updatedLabel
      if (formatted.hasReading) saveCachedSnapshot(msg.vehicle)
    }

    const hasStateSnapshot = Array.isArray(msg.mapped) || Array.isArray(msg.available) || !!msg.vehicle
    if (Array.isArray(msg.mapped)) {
      mappedActions = msg.mapped.filter(function (id, idx) {
        return typeof id === 'string' && msg.mapped.indexOf(id) === idx && isKnownAction(id)
      }).slice(0, 4)
    }
    if (Array.isArray(msg.available)) {
      availableActions = msg.available.filter(function (id) { return typeof id === 'string' && isKnownAction(id) })
    } else if (hasStateSnapshot) {
      availableActions = []
    }
    if (msg.blocked && typeof msg.blocked === 'object') blockedReasons = msg.blocked
    else if (hasStateSnapshot) blockedReasons = {}
    if (typeof msg.lockState === 'string') lockState = msg.lockState
    else if (hasStateSnapshot) lockState = ''
    if (msg.controlDirections || typeof msg.lockState === 'string' || hasStateSnapshot) {
      controlDirections = resolveControlDirections(msg.controlDirections, lockState)
    }
    if (msg.controlStates && typeof msg.controlStates === 'object') controlStates = msg.controlStates
    else if (hasStateSnapshot) controlStates = {}
    if (typeof msg.controlNotice === 'string') controlNotice = msg.controlNotice
    else if (hasStateSnapshot) controlNotice = ''
    if (typeof msg.phoneConfirmation === 'boolean') phoneConfirmation = msg.phoneConfirmation
    if (typeof msg.controlPending === 'boolean') controlPending = msg.controlPending

    lynkLabels = {}
    if (brand === 'LYNKCO' && msg.controlLabels && typeof msg.controlLabels === 'object') {
      for (let i = 0; i < mappedActions.length; i++) {
        const key = mappedActions[i]
        const rawLabel = msg.controlLabels[key]
        if (typeof rawLabel === 'string') {
          const trimmed = rawLabel.trim()
          if (trimmed && trimmed.length <= 4 && !/^功能[1-4]$/.test(trimmed) && trimmed !== '待验证') {
            lynkLabels[key] = trimmed
          }
        }
      }
    }
    rebuildSlots()
  }

  function onPhoneMessage(rawText) {
    let msg
    try {
      msg = typeof rawText === 'string' ? JSON.parse(rawText) : rawText
    } catch (_e) {
      return
    }
    if (!msg || typeof msg !== 'object' || msg.v !== PROTOCOL_VERSION) return
    const active = pendingReq
    if (active && msg.id === active.id) {
      clearPendingRequest()
    }

    if (msg.error) {
      view.executing = false
      pulseFailure()
      showToast('手机处理异常 (' + String(msg.error) + ')')
      rebuildSlots()
      emit()
      scheduleStatusPoll()
      return
    }

    if (msg.type === 'hello-reply') {
      compatibilityError = checkCompatibility(msg)
      if (typeof msg.brand === 'string') brand = msg.brand
      if (typeof msg.brandName === 'string') brandName = msg.brandName
      if (typeof msg.haptics === 'boolean') hapticsEnabled = msg.haptics
      if (Array.isArray(msg.features)) features = msg.features.slice()
      handshakeDone = !compatibilityError
      view.connectionOnline = handshakeDone
      view.connectionText = handshakeDone ? '已连接' : '版本不匹配'
      rebuildSlots()
      emit()
      if (handshakeDone) requestStatus()
      return
    }

    if (msg.type === 'execute_ack') {
      view.executing = false
      view.confirmVisible = false
      view.confirmToken = ''
      view.confirmAction = ''
      const ok = msg.status === 'triggered' || msg.status === 'ok' || msg.status === 'ready'
      if (ok) pulseShort()
      else pulseFailure()
      showToast(msg.message || (ok ? '指令已发送' : '车控未执行'))
      rebuildSlots()
      emit()
      scheduleStatusPoll(POST_EXECUTE_SYNC_MS)
      return
    }

    if (msg.type === 'reply') {
      applyStatePayload(msg)
      const status = msg.status || ''
      if (status === 'confirm' && typeof msg.token === 'string' && msg.token.length === 36) {
        const actionId = active && active.action ? active.action : ''
        const dir = (active && active.controlDirection) || controlDirections[actionId] || ''
        const actionLabel = actionId ? formatControlLabel(actionId, dir, lynkLabels) : '车控操作'
        view.confirmVisible = true
        view.confirmAction = actionId
        view.confirmToken = msg.token
        view.confirmTitle = '确认' + actionLabel + '？'
        view.confirmBody = msg.message || ('将向' + (brandName || '手机') + '小组件发送「' + actionLabel + '」指令')
        view.executing = false
        pulseShort()
        emit()
        return
      }
      if (status === 'phone_confirm') {
        view.executing = false
        view.confirmVisible = false
        pulseShort()
        showToast(msg.message || '请在手机弹窗中确认操作')
        scheduleStatusPoll(PHONE_CONFIRM_POLL_MS)
        return
      }
      if (active && active.type === 'execute') {
        view.executing = false
        view.confirmVisible = false
        view.confirmToken = ''
        view.confirmAction = ''
        const ok = status === 'triggered' || status === 'ok' || status === 'ready'
        if (ok) pulseShort()
        else pulseFailure()
        showToast(msg.message || (ok ? '指令已发送' : '操作未执行'))
        scheduleStatusPoll(POST_EXECUTE_SYNC_MS)
        return
      }
      if (active && active.type === 'prepare' && status !== 'confirm') {
        pulseFailure()
        showToast(msg.message || '当前不可执行该操作')
      } else if (active && active.type === 'refresh') {
        if (status === 'refreshed' || status === 'ready') {
          pulseShort()
          showToast(msg.message || '车况已刷新')
        } else {
          pulseFailure()
          showToast(msg.message || '刷新未完成')
        }
      }
      emit()
      scheduleStatusPoll()
    }
  }

  function onConnectionChange(isOnline) {
    bleConnected = !!isOnline
    if (bleConnected) {
      handshakeDone = false
      view.connectionOnline = false
      view.connectionText = '正在握手…'
      emit()
      requestHello()
    } else {
      cancelSchedule(pollTimer)
      pollTimer = null
      clearPendingRequest()
      handshakeDone = false
      view.connectionOnline = false
      view.connectionText = view.isCached || view.heroValue !== '—' ? '离线缓存' : '等待手机连接'
      view.confirmVisible = false
      view.confirmToken = ''
      view.confirmAction = ''
      view.executing = false
      rebuildSlots()
      emit()
    }
  }

  function cancelActiveConfirmation(sendCancelPacket) {
    const token = view.confirmToken
    view.confirmVisible = false
    view.confirmToken = ''
    view.confirmAction = ''
    view.confirmTitle = ''
    view.confirmBody = ''
    view.executing = false
    if (sendCancelPacket && token && token.length === 36 && bleConnected && features.indexOf('cancel') !== -1) {
      transport.sendJson({ v: PROTOCOL_VERSION, id: nextId('cancel'), type: 'cancel', token })
    }
    rebuildSlots()
    emit()
    scheduleStatusPoll()
  }

  function onShow() {
    visible = true
    // Isolated 3-stage startup: storage, keep-awake, and BLE server never block one another.
    loadCachedSnapshot()
    renewKeepScreenOn()
    if (transport) {
      transport.resumeForeground()
      if (!bleConnected && !transport.isServiceReady() && transport.lastError()) {
        view.updatedText = transport.lastError()
      }
    }
    rebuildSlots()
    emit()
    if (bleConnected && handshakeDone) requestStatus()
  }

  function onHide() {
    visible = false
    cancelSchedule(pollTimer)
    pollTimer = null
    if (view.confirmVisible) cancelActiveConfirmation(true)
    clearPendingRequest()
    releaseKeepScreenOn()
    if (transport) transport.prepareExit()
  }

  function onDestroy() {
    onHide()
    cancelSchedule(toastTimer)
    toastTimer = null
    if (transport) transport.close()
  }

  function tapRefresh() {
    renewKeepScreenOn()
    if (!bleConnected || !handshakeDone) {
      if (transport) transport.resumeForeground()
      showToast('等待手机连接，请在手机端开启穿戴通信')
      return
    }
    if (pendingReq || view.executing) return
    view.refreshing = true
    emit()
    if (features.indexOf('refresh') !== -1) {
      sendRequest({ v: PROTOCOL_VERSION, id: nextId('refresh'), type: 'refresh' }, 14000)
    } else {
      requestStatus()
    }
  }

  function tapSlot(actionId) {
    renewKeepScreenOn()
    if (!actionId || !bleConnected || !handshakeDone) {
      showToast('请先在手机连接蓝河手表')
      return
    }
    if (pendingReq || view.executing || view.confirmVisible) return
    if (phoneConfirmation) {
      showToast('请在手机弹窗中确认上一项操作')
      return
    }
    if (availableActions.indexOf(actionId) === -1) {
      const reason = blockedReasons[actionId] || controlNotice || '当前按钮不可操作'
      pulseFailure()
      showToast(reason)
      return
    }
    const payload = {
      v: PROTOCOL_VERSION,
      id: nextId('prep'),
      type: 'prepare',
      action: actionId,
      brand
    }
    const dir = controlDirections[actionId]
    if (dir) payload.controlDirection = dir
    sendRequest(payload, REQUEST_TIMEOUT_MS)
  }

  function confirmExecute() {
    renewKeepScreenOn()
    if (!view.confirmVisible || !view.confirmToken || !view.confirmAction || view.executing) return
    if (!bleConnected || !handshakeDone) {
      cancelActiveConfirmation(false)
      showToast('蓝牙已断开，操作已取消')
      return
    }
    view.executing = true
    rebuildSlots()
    emit()
    sendRequest({
      v: PROTOCOL_VERSION,
      id: nextId('exec'),
      type: 'execute',
      action: view.confirmAction,
      token: view.confirmToken,
      compactAck: features.indexOf('compact_execute_ack') !== -1
    }, 12000)
  }

  function dismissConfirm() {
    renewKeepScreenOn()
    cancelActiveConfirmation(true)
  }

  return {
    onShow,
    onHide,
    onDestroy,
    onPhoneMessage,
    onConnectionChange,
    tapRefresh,
    tapSlot,
    confirmExecute,
    dismissConfirm,
    getState: function () { return Object.assign({}, view) }
  }
}
