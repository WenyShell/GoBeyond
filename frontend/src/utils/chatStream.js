import { isRejectedOutcome, requestErrorMessage } from './requestError.js'

/**
 * 识别 HTTP 或业务层的登录失效。
 * @param {object} error 请求或事件错误。
 * @returns {boolean} 无有效错误码时为 false。
 */
export function isUnauthorized(error) {
  return Number(error?.response?.status) === 401 || Number(error?.status) === 401 || Number(error?.code) === 401
}

function eventError(payload, message, status) {
  const code = Number(payload?.code ?? payload?.status ?? payload?.error?.code)
  return Object.assign(new Error(payload?.message || payload?.error?.message || (typeof payload?.error === 'string' ? payload.error : message)), {
    code: Number.isFinite(code) ? code : undefined,
    ...(status ? { status } : {})
  })
}

function decodeEvent(type, lines) {
  const raw = lines.join('\n')
  let data
  try {
    data = JSON.parse(raw)
  } catch {
    data = raw
  }
  return { type: type || data?.type, data }
}

/**
 * 按 SSE 消息边界解码回复，收到 done 正常结束。
 * @param {ReadableStream} body 字节流。
 * @param {object} [handlers] 步骤、增量和取消信号。
 * @returns {Promise<object>} 缺少结束事件时抛出类型错误，业务错误与取消向上传递。
 */
export async function readChatStream(body, { onStatus, onDelta, signal } = {}) {
  const reader = body.getReader()
  const stopReading = () => reader.cancel().catch(() => {})
  signal?.addEventListener('abort', stopReading, { once: true })
  const decoder = new TextDecoder()
  let buffer = ''
  let eventType = ''
  let dataLines = []

  try {
    while (true) {
      signal?.throwIfAborted()
      const { value, done } = await reader.read()
      signal?.throwIfAborted()
      buffer += done ? decoder.decode() : decoder.decode(value, { stream: true })

      const lines = buffer.split(/\r\n|\r(?!$)|\n/)
      buffer = lines.pop()
      // 分片末尾的 CR 可能等待下一个字节组成 CRLF，连接结束时才把它当作独立换行。
      if (done && buffer.endsWith('\r')) lines.push(buffer.slice(0, -1))

      for (const line of lines) {
        if (line === '') {
          if (dataLines.length) {
            const { type, data } = decodeEvent(eventType, dataLines)
            const payload = data?.data ?? data
            if (type === 'status') onStatus?.(payload)
            if (type === 'delta') {
              const text = typeof payload === 'string' ? payload : payload?.delta ?? payload?.text ?? payload?.content
              if (typeof text === 'string') onDelta?.(text)
            }
            if (type === 'error') {
              throw eventError(
                typeof payload === 'string' ? { message: payload } : { ...payload, code: data?.code ?? payload?.code },
                '旅行助理暂时无法回复'
              )
            }
            if (type === 'done') {
              if (data?.code != null && ![0, 200].includes(Number(data.code))) {
                throw eventError(data, '旅行助理暂时无法回复')
              }
              const result = payload?.result ?? payload?.response ?? payload
              if (result && typeof result === 'object' && !Array.isArray(result)) return result
              throw unavailable()
            }
          }
          eventType = ''
          dataLines = []
        } else if (!line.startsWith(':')) {
          const separator = line.indexOf(':')
          const field = separator === -1 ? line : line.slice(0, separator)
          const value = separator === -1 ? '' : line.slice(separator + 1).replace(/^ /, '')
          if (field === 'event') eventType = value
          if (field === 'data') dataLines.push(value)
        }
      }

      if (done) throw new TypeError('流式回复提前结束')
    }
  } finally {
    // 收到终止事件后立即释放读取器，即使服务端还保持连接。
    signal?.removeEventListener('abort', stopReading)
    stopReading()
    reader.releaseLock()
  }
}

function unavailable() {
  return new TypeError('流式接口暂不可用')
}

async function responseResult(response) {
  const contentType = response.headers.get('content-type') || ''
  if (!/^application\/json(?:\s*;|$)/i.test(contentType)) return null
  return response.json().catch(() => null)
}

/**
 * 建流前的 HTTP 错误统一带状态与业务码，403 等明确拒绝绝不按流解析或自动重发。
 * @param {Response} response 失败响应。
 * @param {object|null} body 已解析的业务 Result。
 * @param {boolean} authenticated 请求是否携带令牌。
 * @returns {Error} 带 code、status 与安全文案的错误。
 */
function httpError(response, body, authenticated) {
  const status = Number(response.status)
  const code = Number(body?.code)
  const resolved = Number.isFinite(code) && code >= 400 ? code : status
  const error = new Error(requestErrorMessage({ response: { status, data: body } }, '旅行助理暂时无法回复'))
  error.code = resolved
  error.status = status
  error.rejected = isRejectedOutcome({ response: { status, data: body } })
  error.authenticated = authenticated
  return error
}

async function requestStream(payload, handlers, { url, token, visitorId, crossOrigin, fetchStream }) {
  const { signal } = handlers
  signal?.throwIfAborted()
  if (!fetchStream || typeof TextDecoder === 'undefined') throw unavailable()

  const controller = new AbortController()
  const cancel = () => controller.abort(signal.reason)
  const timeout = setTimeout(() => controller.abort(unavailable()), 90000)
  signal?.addEventListener('abort', cancel, { once: true })
  try {
    const response = await fetchStream(url, {
      method: 'POST',
      credentials: crossOrigin ? 'include' : 'same-origin',
      headers: {
        Accept: 'text/event-stream',
        'Content-Type': 'application/json',
        ...(visitorId ? { 'X-Visitor-Id': visitorId } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {})
      },
      body: JSON.stringify(payload),
      signal: controller.signal
    })
    controller.signal.throwIfAborted()

    // 建流前先检查 HTTP 状态，错误响应带业务 Result 时直接抛出，绝不按事件流解析或自动重发。
    const contentType = response.headers.get('content-type') || ''
    if (!response.ok) {
      const body = await responseResult(response)
      response.body?.cancel().catch(() => {})
      // 旧部署可能以 401 拒绝未开放流接口的游客，此时仍可回退一次普通请求。
      if (response.status === 401 && !token) throw unavailable()
      throw httpError(response, body, Boolean(token))
    }

    if (response.body?.getReader && /^text\/event-stream(?:\s*;|$)/i.test(contentType)) {
      return await readChatStream(response.body, { ...handlers, signal: controller.signal })
    }

    const body = await responseResult(response)
    response.body?.cancel().catch(() => {})
    if (body && typeof body === 'object' && 'code' in body && ![0, 200].includes(Number(body.code))) {
      throw httpError(response, body, Boolean(token))
    }
    throw unavailable()
  } finally {
    clearTimeout(timeout)
    signal?.removeEventListener('abort', cancel)
  }
}

/**
 * 优先走 SSE；仅旧版服务缺少流式能力时清理片段并回退一次普通请求，403 等明确拒绝不重试。
 * @param {object} payload 会话 ID 与消息。
 * @param {object} handlers 流式回调和取消信号。
 * @param {object} transport 流 URL、令牌、访客标识及请求实现。
 * @returns {Promise<object>} 返回最终答复，登录失效、业务错误或取消不重试。
 */
export async function sendChatWithStream(payload, handlers, { url, token, visitorId, crossOrigin, chat, fetchStream = globalThis.fetch }) {
  const { signal, onFallback } = handlers
  try {
    return await requestStream(payload, handlers, { url, token, visitorId, crossOrigin, fetchStream })
  } catch (error) {
    signal?.throwIfAborted()
    if (!(error instanceof TypeError) || isUnauthorized(error) || error.status) throw error
    onFallback?.()
    signal?.throwIfAborted()
    return chat(payload, { signal })
  }
}
