const messages = {
  400: '请检查填写的内容后重试',
  401: '登录已过期，请重新登录',
  403: '你没有权限执行此操作',
  404: '请求的资源不存在',
  409: '当前状态已变化，请刷新后重试',
  422: '提交未被保存，请检查后重试',
  429: '操作太频繁，请稍等再试',
  500: '服务器繁忙，请稍后重试'
}

/**
 * 取错误对应的状态码，HTTP 状态优先，其次业务 Result.code。
 * @param {object} error 请求或事件错误。
 * @returns {number|null} 无法识别状态时返回空值。
 */
export function requestErrorStatus(error) {
  const response = error?.response
  const httpStatus = Number(response?.status ?? error?.status)
  if (Number.isFinite(httpStatus) && httpStatus >= 400) return httpStatus
  const code = Number(response?.data?.code ?? error?.code)
  return Number.isFinite(code) && code >= 400 ? code : null
}

/**
 * 生成固定安全文案，绝不直出服务端原始 message。
 * @param {object} error 请求或事件错误。
 * @param {string} [fallback] 无法识别状态时的兜底文案。
 * @returns {string} 面向用户的提示。
 */
export function requestErrorMessage(error, fallback = '网络连接失败，请检查网络后重试') {
  const status = requestErrorStatus(error)
  if (status === null) {
    if (error?.code === 'ECONNABORTED' || error?.code === 'ETIMEDOUT') return '请求超时，请重试'
    return fallback
  }
  if (status >= 500) return messages[500]
  return messages[status] || '请求失败，请重试'
}

/**
 * 判断请求是否被主动取消，取消不算失败，页面不应提示错误。
 * @param {object} error 请求错误。
 * @returns {boolean} 取消或中止时为 true。
 */
export function isCanceledRequest(error) {
  return error?.name === 'CanceledError' || error?.name === 'AbortError' || error?.code === 'ERR_CANCELED'
}

/**
 * 判断服务端是否明确拒绝写入，5xx 结果不确定一律不算拒绝。
 * @param {object} error 请求错误。
 * @returns {boolean} 仅 409/422 且带 outcome=rejected 时为 true。
 */
export function isRejectedOutcome(error) {
  const status = requestErrorStatus(error)
  if (status !== 409 && status !== 422) return false
  return error?.response?.data?.data?.outcome === 'rejected'
}

export function isRateLimited(error) {
  return requestErrorStatus(error) === 429
}

/**
 * 认证表单读取服务端 Result.message，但频控、5xx 与异常结构统一降级为固定文案，
 * 401 且无业务提示时使用表单自身兜底，避免在登录页误报“登录已过期”。
 * @param {object} error 请求错误。
 * @param {string} fallback 兜底文案。
 * @returns {string} 可展示且不泄露内部细节的提示。
 */
export function authErrorMessage(error, fallback) {
  const status = requestErrorStatus(error)
  if (status === 429 || (status !== null && status >= 500)) return requestErrorMessage(error, fallback)
  const message = error?.response?.data?.message
  if (typeof message === 'string' && message.trim()) return message.trim()
  if (status === 401) return fallback
  if (status === null) return requestErrorMessage(error, fallback)
  return fallback
}
