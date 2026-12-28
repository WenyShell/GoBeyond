import axios from 'axios'
import { Message } from '@/utils/message'
import { accountStorage, clearAuthSession } from '@/utils/session'
import { isRejectedOutcome, requestErrorMessage, requestErrorStatus } from '@/utils/requestError'
import { getOrCreateVisitorId } from '../utils/travelStorage.js'

/** 返回匿名访客标识，首次访问生成；存储受限时在当前页面复用。 */
export function getVisitorId() {
  return getOrCreateVisitorId()
}

const configuredBase = process.env.VUE_APP_API_URL || '/api'
// 部署只配置 API 域名时补上后端统一前缀，已有代理路径继续沿用。
const baseURL = /^https?:\/\/[^/]+\/?$/.test(configuredBase) ? configuredBase.replace(/\/$/, '') + '/api' : configuredBase

/** 全站 Axios 客户端，业务失败返回拒绝；silent 请求由页面自行处理降级。 */
const service = axios.create({
  baseURL,
  timeout: 10000,
  headers: { 'Content-Type': 'application/json' }
})

service.interceptors.request.use(config => {
  const token = config.anonymous ? null : (config.authToken ?? accountStorage.getItem('token'))
  config.sentToken = token
  if (token) config.headers.Authorization = `Bearer ${token}`
  config.headers['X-Visitor-Id'] = getVisitorId()
  return config
}, error => Promise.reject(error), { synchronous: true })

function rejectRequest(error, config) {
  // 主动取消不是失败，交给调用方静默处理，不弹提示也不清会话。
  if (axios.isCancel(error)) return Promise.reject(error)
  const status = requestErrorStatus(error)
  // 仅受保护请求且令牌与当前会话一致时判定为真正过期，避免登录自身或旧请求误清会话。
  if (status === 401 && config?.protectedRequest &&
      config.sentToken && config.sentToken === accountStorage.getItem('token')) {
    clearAuthSession()
    window.dispatchEvent(new Event('auth-expired'))
  }
  error.status = status
  error.rejected = isRejectedOutcome(error)
  error.message = requestErrorMessage(error)
  if (config?.preserveResult) return Promise.reject(error)
  if (!config?.silent) Message.error(error.message)
  return Promise.reject(error)
}

service.interceptors.response.use(response => {
  if (response.config.preserveResult) return response
  const result = response.data
  if (result && typeof result === 'object' && 'code' in result) {
    if ([0, 200].includes(Number(result.code))) {
      return result.data !== undefined ? result.data : result
    }
    const error = Object.assign(new Error(), { code: result.code, response })
    return rejectRequest(error, response.config)
  }
  return result
}, error => rejectRequest(error, error.config))

export default service
