import axios from 'axios'
import { Message } from '@/utils/message'

// 创建axios实例
const service = axios.create({
  baseURL: process.env.VUE_APP_API_URL || '/api',
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json'
  }
})

// 请求拦截器
service.interceptors.request.use(
  config => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`
    }
    return config
  },
  error => {
    console.error('Request error:', error)
    return Promise.reject(error)
  }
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
      if (res.code === 401) {
        localStorage.removeItem('token')
        localStorage.removeItem('isLoggedIn')
        localStorage.removeItem('username')
        window.dispatchEvent(new Event('auth-changed'))
      }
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
    console.error('Response error:', error)

    let message = '网络错误，请稍后重试'
    if (error.response) {
      switch (error.response.status) {
        case 401:
          message = '登录已过期，请重新登录'
          localStorage.removeItem('token')
          localStorage.removeItem('isLoggedIn')
          localStorage.removeItem('username')
          window.dispatchEvent(new Event('auth-changed'))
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
