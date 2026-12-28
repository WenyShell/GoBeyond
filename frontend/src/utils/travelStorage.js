const memory = new Map()

/** 本地持久化的匿名访客标识存储键。 */
export const VISITOR_ID_KEY = 'gobeyond_visitor_id'

/**
 * 读取或生成匿名访客标识，首次访问写入本地存储；存储受限时在当前页面复用。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {string} 发给服务端的访客标识。
 */
export function getOrCreateVisitorId(storage = browserStorage()) {
  const existing = readStored(VISITOR_ID_KEY, storage)
  if (existing) return existing
  const id = globalThis.crypto?.randomUUID?.() || `visitor-${Date.now()}-${Math.random().toString(36).slice(2)}`
  writeStored(VISITOR_ID_KEY, id, storage)
  return id
}

/**
 * 读取旅行设置使用的存储，浏览器禁用存储时返回空值。
 * @returns {Storage|null} 当前本地存储。
 */
export function browserStorage() {
  try { return globalThis.localStorage ?? null } catch { return null }
}

/**
 * 读取文本，写入曾失败时优先采用内存里的最新值。
 * @param {string} key 存储键。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {string|null} 缺失或不可读时返回空值。
 */
export function readStored(key, storage = browserStorage()) {
  if (memory.has(key) && storage === browserStorage()) return memory.get(key)
  try { return storage?.getItem(key) ?? null } catch { return null }
}

/**
 * 写入文本，浏览器存储不可用时在当前页面保留最新值。
 * @param {string} key 存储键。
 * @param {string} value 文本值。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {boolean} 是否成功持久化。
 */
export function writeStored(key, value, storage = browserStorage()) {
  try {
    if (storage) {
      storage.setItem(key, value)
      if (storage === browserStorage()) memory.delete(key)
      return true
    }
  } catch { /* 在当前页面继续使用 */ }
  if (storage === browserStorage()) memory.set(key, value)
  return false
}

/**
 * 删除指定键，同时清理内存里的最新值。
 * @param {string} key 存储键。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {void}
 */
export function removeStored(key, storage = browserStorage()) {
  if (storage === browserStorage()) memory.delete(key)
  try { storage?.removeItem(key) } catch { /* 在当前页面继续使用 */ }
}

/**
 * 读取 JSON，旧键缺失或内容损坏时采用调用方的默认值。
 * @param {string} key 存储键。
 * @param {*} fallback 默认值。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {*} 已解析数据或默认值。
 */
export function readJson(key, fallback, storage) {
  try { return JSON.parse(readStored(key, storage)) ?? fallback } catch { return fallback }
}

/**
 * 读取当前登录会话，缺少凭证或用户名时按游客处理。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {{username:string,token:string}|null} 当前会话。
 */
export function travelAccount(storage = browserStorage()) {
  const username = readStored('username', storage)?.trim()
  const token = readStored('token', storage)
  return readStored('isLoggedIn', storage) === 'true' && username && token ? { username, token } : null
}

/**
 * 判断异步请求发起后的账号和令牌是否仍有效。
 * @param {{username:string,token:string}} account 发起请求时的会话。
 * @param {Storage|null} [storage] 可选存储。
 * @returns {boolean} 登出、换号时返回 false。
 */
export function isTravelAccount(account, storage) {
  const current = travelAccount(storage)
  return current?.username === account.username && current?.token === account.token
}

/**
 * 通知订阅旅行状态的页面，非浏览器环境直接跳过。
 * @param {string} name 全局事件名。
 * @returns {void}
 */
export function notifyTravelChange(name) {
  globalThis.window?.dispatchEvent(new Event(name))
}
