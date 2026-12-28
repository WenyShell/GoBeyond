/**
 * 识别 HTTP 或业务层的登录失效。
 * @param {object} error 请求或事件错误。
 * @returns {boolean} 无有效错误码时为 false。
 */
export function isUnauthorized(error) {
  return Number(error?.response?.status) === 401 || Number(error?.code) === 401
}

function eventError(payload, message) {
  return Object.assign(new Error(payload?.message || payload?.error?.message || (typeof payload?.error === 'string' ? payload.error : message)), {
    code: payload?.code ?? payload?.status ?? payload?.error?.code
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

async function requestStream(payload, handlers, { url, token, visitorId, fetchStream }) {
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

    const contentType = response.headers.get('content-type') || ''
    if (response.ok && response.body?.getReader && /^text\/event-stream(?:\s*;|$)/i.test(contentType)) {
      return await readChatStream(response.body, { ...handlers, signal: controller.signal })
    }

    if (token && response.ok && /^application\/json(?:\s*;|$)/i.test(contentType)) {
      const body = await response.json().catch(() => null)
      controller.signal.throwIfAborted()
      if (Number(body?.code) === 401) throw eventError(body, '登录状态已过期，请重新登录')
    } else {
      response.body?.cancel().catch(() => {})
    }
    // 旧版服务可能以 401 拒绝游客访问未开放的流接口，此时仍可试普通请求。
    if (response.status === 401 && token) {
      throw eventError({ code: 401 }, '登录状态已过期，请重新登录')
    }
    throw unavailable()
  } finally {
    clearTimeout(timeout)
    signal?.removeEventListener('abort', cancel)
  }
}

/**
 * 优先走 SSE，流服务不可用时清理片段并重发一次普通请求。
 * @param {object} payload 会话 ID 与消息。
 * @param {object} handlers 流式回调和取消信号。
 * @param {object} transport 流 URL、令牌、访客标识及请求实现。
 * @returns {Promise<object>} 返回最终答复，登录失效、业务错误或取消不重试。
 */
export async function sendChatWithStream(payload, handlers, { url, token, visitorId, chat, fetchStream = globalThis.fetch }) {
  const { signal, onFallback } = handlers
  try {
    return await requestStream(payload, handlers, { url, token, visitorId, fetchStream })
  } catch (error) {
    signal?.throwIfAborted()
    if (!(error instanceof TypeError) || isUnauthorized(error)) throw error
    onFallback?.()
    signal?.throwIfAborted()
    return chat(payload, { signal })
  }
}
