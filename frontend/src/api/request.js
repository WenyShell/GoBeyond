import axios from 'axios'
import { Message } from '@/utils/message'
import { clearAuthSession } from '../router/inquiryReturn.js'
import { getOrCreateVisitorId, readStored } from '../utils/travelStorage.js'

/**
 * 返回匿名访客标识，首次访问生成；存储受限时在当前页面复用。
 * @returns {string} 发给服务端的访客标识。
 */
export function getVisitorId() {
  return getOrCreateVisitorId()
}

function expireRequestSession(config) {
  // 跨账号的旧请求可能晚于新登录返回，只有同一个令牌才能清除会话。
  const token = readStored('token')
  if (token && config?.headers?.Authorization === `Bearer ${token}`) clearAuthSession()
}

const configuredBase = process.env.VUE_APP_API_URL || '/api'
// 部署只配置 API 域名时补上后端统一前缀，已有代理路径继续沿用。
const baseURL = /^https?:\/\/[^/]+\/?$/.test(configuredBase) ? configuredBase.replace(/\/$/, '') + '/api' : configuredBase

/** 全站 Axios 客户端，业务失败返回拒绝；silent 请求由页面自行处理降级。 */
const service = axios.create({
  baseURL,
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json'
  }
})

// 请求拦截器
service.interceptors.request.use(
  config => {
    const token = readStored('token')
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`
    }
    config.headers['X-Visitor-Id'] = getVisitorId()
    return config
  },
  error => {
    throw error
  },
  { synchronous: true }
)

// 响应拦截器
service.interceptors.response.use(
  response => {
    if (response.config.preserveResult) {
      return response
    }
    const res = response.data
    if (res && typeof res === 'object' && 'code' in res) {
      if (res.code === 200 || res.code === 0) {
        return res.data !== undefined ? res.data : res
      }
      if (res.code === 401) expireRequestSession(response.config)
      const err = new Error(res.message || '请求失败')
      err.code = res.code
      err.response = response
      return Promise.reject(err)
    }
    return res
  },
  error => {
    if (error.config?.preserveResult) {
      return Promise.reject(error)
    }
    if (!error.config?.silent) console.error('Response error:', error)

    let message = '网络错误，请稍后重试'
    if (error.response) {
      switch (error.response.status) {
        case 401:
          message = '登录已过期，请重新登录'
          expireRequestSession(error.config)
          break
        case 403:
          message = '拒绝访问'
          break
        case 404:
          message = '请求的资源不存在'
          break
        case 500:
          message = '服务器繁忙，请稍后重试'
          break
        default:
          message = error.response.data?.message || '请求失败'
      }
    }

    if (!error.config?.silent) {
      Message.error(message)
    }
    return Promise.reject(error)
  }
)

export default service
