export const unsupportedSpeechMessage = '当前浏览器暂不支持语音转文字，建议使用 Chrome / Edge / Safari'

const speechErrors = {
  'not-allowed': '无法访问麦克风，请在浏览器设置中允许麦克风权限。',
  'service-not-allowed': '浏览器限制了语音识别，请检查浏览器设置。',
  'no-speech': '没有听到声音，请再试一次。',
  'audio-capture': '无法使用麦克风，请检查设备连接和权限。',
  network: '语音识别连接中断，请检查网络后重试。',
  'language-not-supported': '当前浏览器的语音识别不支持普通话。'
}

/**
 * 把浏览器识别错误转换成中文提示。
 * @param {string} code 语音识别错误码。
 * @returns {string} 未知错误使用通用重试提示。
 */
export function speechErrorMessage(code) {
  return Object.hasOwn(speechErrors, code) ? speechErrors[code] : '语音识别未能完成，请重试。'
}

function getRecognition(browser) {
  if (typeof browser?.SpeechRecognition === 'function') return browser.SpeechRecognition
  if (typeof browser?.webkitSpeechRecognition === 'function') return browser.webkitSpeechRecognition
  return null
}

/**
 * 检测浏览器的标准或带前缀的语音识别能力。
 * @param {Window} [browser] 浏览器窗口。
 * @returns {boolean} 无可用实现时返回 false。
 */
export function isSpeechRecognitionSupported(browser = globalThis.window) {
  return Boolean(getRecognition(browser))
}

function joinTranscripts(parts) {
  return parts.reduce((text, part) => {
    const separator = /[a-z0-9]$/i.test(text) && /^[a-z0-9]/i.test(part) ? ' ' : ''
    return text + separator + part
  }, '')
}

function abortRecognition(recognition) {
  try {
    recognition.abort()
  } catch {
    try {
      recognition.stop()
    } catch {
      // 若权限交互尚未完成，等启动回调触发时再次取消。
    }
  }
}

/**
 * 管理一次或多次普通话识别，隔离已结束会话的回调。
 * @param {object} [handlers] 状态、全文转写和错误回调。
 * @param {Window} [browser] 浏览器窗口。
 * @returns {{start:Function,stop:Function}} 不支持或启动失败时 start 返回 false。
 */
export function createSpeechInput({ onState, onTranscript, onError } = {}, browser = globalThis.window) {
  let active = null

  function stop() {
    if (!active) return
    const recognition = active
    active = null
    recognition.onresult = recognition.onerror = null
    // 用户关闭语音后，浏览器的权限提示仍可能触发延迟启动。
    recognition.onstart = () => abortRecognition(recognition)
    abortRecognition(recognition)
    onState?.('idle')
  }

  function start() {
    if (active) return false
    const Recognition = getRecognition(browser)
    if (!Recognition) {
      onError?.(unsupportedSpeechMessage)
      return false
    }

    try {
      const recognition = new Recognition()
      recognition.lang = 'zh-CN'
      recognition.interimResults = true
      recognition.continuous = true
      const parts = []
      let previous = null

      recognition.onstart = () => {
        if (active === recognition) onState?.('listening')
        else abortRecognition(recognition)
      }
      recognition.onresult = ({ results, resultIndex }) => {
        if (active !== recognition) return
        // 按结果索引覆盖临时语句，避免同一句话在多次回调中重复。
        parts.length = results.length
        for (let index = resultIndex ?? 0; index < results.length; index++) {
          const result = results[index]
          parts[index] = { text: result[0]?.transcript || '', final: result.isFinal }
        }
        const text = joinTranscripts(parts.map(part => part.text)).trim()
        const final = joinTranscripts(parts.filter(part => part.final).map(part => part.text)).trim()
        if (previous?.text !== text || previous.final !== final) {
          previous = { text, final }
          onTranscript?.(previous)
        }
      }
      recognition.onerror = ({ error }) => {
        if (active !== recognition) return
        stop()
        if (error !== 'aborted') onError?.(speechErrorMessage(error))
      }
      recognition.onend = () => {
        recognition.onstart = recognition.onresult = recognition.onerror = recognition.onend = null
        if (active !== recognition) return
        active = null
        onState?.('idle')
      }

      active = recognition
      onState?.('starting')
      if (active !== recognition) return false
      recognition.start()
      return active === recognition
    } catch (error) {
      stop()
      onError?.(speechErrorMessage(error.name === 'NotAllowedError' ? 'not-allowed' : error.name))
      return false
    }
  }

  return { start, stop }
}
