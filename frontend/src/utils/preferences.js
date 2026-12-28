import { isTravelAccount, notifyTravelChange, readJson, travelAccount, writeStored } from './travelStorage.js'

export const preferenceGroups = [
  { key: 'tags', label: '想看的风景', multiple: true, options: ['雪山高原', '山水自然', '海岛度假', '古镇人文', '热带秘境', '摄影深度'] },
  { key: 'budgetLevel', label: '人均预算', options: [['all', '不限'], ['budget', '¥2000以内'], ['comfort', '¥2000–5000'], ['luxury', '¥5000以上']] },
  { key: 'daysRange', label: '行程天数', options: [['all', '不限'], ['short', '1–3天短途'], ['medium', '4–6天假期'], ['long', '7天以上长线']] },
  { key: 'travelStyles', label: '同行与节奏', multiple: true, options: ['慢游度假', '纯玩小团', '深度探索', '亲子同行', '情侣蜜月'] }
]
export const preferencesChanged = 'travel-preferences-changed'
export const preferencesOpen = 'open-travel-preferences'

const tagNames = {
  雪山高原: '雪山', 山水自然: '山水', 海岛度假: '海滩', 古镇人文: '古镇', 热带秘境: '热带', 摄影深度: '摄影游',
  慢游度假: '度假', 纯玩小团: '纯玩团', 深度探索: '深度游', 亲子同行: '亲子游', 情侣蜜月: '蜜月游'
}
const optionNames = Object.fromEntries(Object.entries(tagNames).map(([label, tag]) => [tag, label]))

/**
 * 将偏好选项转成商品目录使用的标签名，已有目录值直接透传。
 * @param {string} option 偏好选项。
 * @returns {string} 对应的目录标签。
 */
export function preferenceTag(option) {
  return Object.hasOwn(tagNames, option) ? tagNames[option] : option
}

/**
 * 打开全站共用的偏好抽屉，无浏览器窗口时跳过。
 * @returns {void}
 */
export function openTravelPreferences() {
  notifyTravelChange(preferencesOpen)
}

const prefix = 'gobeyond:preferences:'
const keyFor = account => account ? prefix + 'user:' + account.username : prefix + 'guest'
const pendingSync = new Map()
let api

function write(key, record, storage) {
  writeStored(key, JSON.stringify(record), storage)
}

/**
 * 整理偏好表单或接口对象，去重、多选最多三项，未知档位降级为不限。
 * @param {object} [data] 原始偏好。
 * @returns {{tags:string[],budgetLevel:string,daysRange:string,travelStyles:string[]}} 可编辑的偏好。
 */
export function normalizePreferences(data = {}) {
  const values = data?.preferences ?? data ?? {}
  return Object.fromEntries(preferenceGroups.map(({ key, multiple, options }) => {
    const raw = key === 'tags' ? values.tags ?? values.preferredTags : values[key]
    if (multiple) {
      const list = Array.isArray(raw) ? raw : typeof raw === 'string' ? raw.split(',') : []
      const labels = list.filter(value => typeof value === 'string').map(value => value.trim()).filter(Boolean)
      return [key, [...new Set(labels.map(value => Object.hasOwn(optionNames, value) ? optionNames[value] : value))].slice(0, 3)]
    }
    return [key, options.some(([value]) => value === raw) ? raw : 'all']
  }))
}

/**
 * 从当前游客或账号的独立缓存读取偏好。
 * @param {Storage} [storage] 可选存储。
 * @returns {object} 未设置或存储不可用时返回不限。
 */
export function readPreferences(storage) {
  const data = readJson(keyFor(travelAccount(storage)), {}, storage)
  return normalizePreferences(data.value)
}

/**
 * 生成查询参数，只传用户已设置的字段。
 * @param {object} [data] 偏好，默认读取当前缓存。
 * @returns {object} 无偏好时返回空对象。
 */
export function preferenceParams(data = readPreferences()) {
  return Object.fromEntries(Object.entries(normalizePreferences(data))
    .filter(([, value]) => Array.isArray(value) ? value.length : value !== 'all')
    .map(([key, value]) => [key, Array.isArray(value) ? value.map(preferenceTag) : value]))
}

/**
 * 将当前偏好汇总为简短中文摘要，供个人中心偏好条展示。
 * @param {object} [data] 偏好对象，默认读取当前缓存。
 * @returns {string} 未配置任何偏好时返回空字符串。
 */
export function summarizePreferences(data = readPreferences()) {
  const current = normalizePreferences(data)
  const parts = [...current.tags]
  for (const key of ['budgetLevel', 'daysRange']) {
    if (current[key] === 'all') continue
    const group = preferenceGroups.find(item => item.key === key)
    const matched = group?.options.find(([value]) => value === current[key])
    if (matched) parts.push(matched[1])
  }
  parts.push(...current.travelStyles)
  return parts.join(' · ')
}

/**
 * 编辑胶囊的选中值，已选三项时保留当前选择。
 * @param {object} data 当前草稿。
 * @param {string} field 偏好字段。
 * @param {string} value 当前选项。
 * @returns {object} 更新后的偏好。
 */
export function changePreference(data, field, value) {
  const current = normalizePreferences(data)
  if (!Object.hasOwn(current, field)) return current
  const list = current[field]
  return normalizePreferences({
    ...current,
    [field]: Array.isArray(list)
      ? (list.includes(value) ? list.filter(item => item !== value) : [...list, value])
      : value
  })
}

/**
 * 保存偏好并立即通知推荐页面，远端失败时保留本地变更以便重试。
 * @param {object} data 当前表单。
 * @param {Storage} [storage] 可选存储。
 * @returns {object} 已保存的本地偏好。
 */
export function savePreferences(data, storage) {
  const account = travelAccount(storage)
  const value = normalizePreferences(data)
  write(keyFor(account), { value, dirty: Boolean(account), revision: `${Date.now()}-${Math.random()}` }, storage)
  notifyTravelChange(preferencesChanged)
  if (account) void syncPreferences(api, storage)
  return value
}

/**
 * 登录后接收本次游客偏好并同步，随后读取服务端当前值。
 * @param {{getTravelPreferences:Function,updateTravelPreferences:Function}} [client] 接口实现。
 * @param {Storage} [storage] 可选存储。
 * @returns {Promise<boolean>} 失败时保留账号的待同步版本并返回 false。
 */
export function syncPreferences(client = api, storage) {
  api = client
  const account = travelAccount(storage)
  if (!account || !client) return Promise.resolve(false)
  const key = keyFor(account)
  if (pendingSync.has(key)) return pendingSync.get(key)

  // 游客设置只交给接收它的账号。切换账号也不会重放这个账号的变更。
  const guestKey = keyFor(null)
  const guest = readJson(guestKey, {}, storage)
  if (guest.value) {
    const cached = readJson(key, {}, storage)
    if (!cached.dirty && Object.keys(preferenceParams(guest.value)).length) {
      write(key, { value: guest.value, dirty: true, revision: guest.revision }, storage)
    }
    write(guestKey, {}, storage)
    notifyTravelChange(preferencesChanged)
  }

  const sync = async () => {
    try {
      let record = readJson(key, {}, storage)
      while (record.dirty && isTravelAccount(account, storage)) {
        await client.updateTravelPreferences(record.value)
        if (!isTravelAccount(account, storage)) return false
        const latest = readJson(key, {}, storage)
        // 用户可能在 PUT 返回前又保存了一次。
        if (latest.revision === record.revision) {
          record = { ...latest, dirty: false }
          write(key, record, storage)
        } else {
          record = latest
        }
      }
      if (!isTravelAccount(account, storage)) return false
      const result = await client.getTravelPreferences()
      if (!isTravelAccount(account, storage)) return false
      const latest = readJson(key, {}, storage)
      if (latest.dirty) return null
      if (!result || typeof result !== 'object' || Array.isArray(result)) return false
      const value = normalizePreferences(result)
      write(key, { ...latest, value }, storage)
      if (JSON.stringify(normalizePreferences(latest.value)) !== JSON.stringify(value)) {
        notifyTravelChange(preferencesChanged)
      }
      return true
    } catch {
      return false
    }
  }

  const promise = Promise.resolve().then(sync).then(result => {
    pendingSync.delete(key)
    const current = travelAccount(storage)
    if (result === null || (current?.username === account.username && current.token !== account.token)) {
      return syncPreferences(client, storage)
    }
    return result
  })
  pendingSync.set(key, promise)
  return promise
}
