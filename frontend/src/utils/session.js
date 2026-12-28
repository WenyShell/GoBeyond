import { notifyTravelChange, readStored, removeStored, writeStored } from './travelStorage.js'

/** 与浏览器 localStorage 接口一致、但存储受限时自动回退到内存的会话存储。 */
export const accountStorage = {
  getItem(key) {
    return readStored(key)
  },
  setItem(key, value) {
    writeStored(key, String(value))
  },
  removeItem(key) {
    removeStored(key)
  }
}

const AUTH_KEYS = ['token', 'isLoggedIn', 'username', 'role', 'gobeyond.profile-avatar']

/**
 * 清理登录凭证，同时清掉持久存储与内存回退，并通知订阅者身份已变化。
 * @returns {void}
 */
export function clearAuthSession() {
  const previous = accountStorage.getItem('token')
  const hadSession = Boolean(previous) || accountStorage.getItem('isLoggedIn') === 'true'
  for (const key of AUTH_KEYS) accountStorage.removeItem(key)
  notifyTravelChange('auth-changed')
  // 原本就没有会话时不派发，避免游客浏览受保护页面时误清助理对话。
  if (hadSession && typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent('auth-cleared', { detail: { previous } }))
  }
}

/**
 * 写入登录会话，身份变化时通知订阅者清掉旧会话状态。
 * @param {{token:string,username:string,role?:number|string}} user 登录响应。
 * @returns {void}
 */
export function setAuthSession(user) {
  const previous = accountStorage.getItem('token')
  accountStorage.removeItem('gobeyond.profile-avatar')
  accountStorage.setItem('token', user.token)
  accountStorage.setItem('username', user.username)
  accountStorage.setItem('isLoggedIn', 'true')
  accountStorage.setItem('role', user.role ?? '')
  notifyTravelChange('auth-changed')
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent('auth-cleared', { detail: { previous } }))
  }
}

export function hasActiveSession() {
  return accountStorage.getItem('isLoggedIn') === 'true' && Boolean(accountStorage.getItem('token'))
}
