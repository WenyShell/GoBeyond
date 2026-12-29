import { h, render } from 'vue'
import Toastify from 'toastify-js'
import 'toastify-js/src/toastify.css'

const createMessage = (options) => {
  const defaultOptions = {
    message: '',
    type: 'info',
    duration: 3000,
    showClose: false
  }
  
  const config = typeof options === 'string' 
    ? { ...defaultOptions, message: options }
    : { ...defaultOptions, ...options }
  
  const toastConfig = {
    text: config.message,
    duration: config.duration,
    close: config.showClose,
    gravity: 'top',
    position: 'center',
    stopOnFocus: true,
    escapeMarkup: false,
    style: {
      background: '#1b4332',
      borderRadius: '8px',
      boxShadow: '0 6px 18px rgba(28, 27, 24, 0.16)',
      fontSize: '14px'
    }
  }
  
  switch (config.type) {
    case 'success':
      toastConfig.style.background = '#2d6a4f'
      break
    case 'warning':
      toastConfig.style.background = '#b86b35'
      break
    case 'error':
      toastConfig.style.background = '#b91c1c'
      break
    case 'info':
    default:
      toastConfig.style.background = '#1b4332'
      break
  }
  
  const toast = Toastify(toastConfig)
  toast.showToast()
  
  return {
    close: () => toast.recycle()
  }
}

// Message 方法
export const Message = {
  success(message, options = {}) {
    return createMessage({ ...options, message, type: 'success' })
  },
  warning(message, options = {}) {
    return createMessage({ ...options, message, type: 'warning' })
  },
  error(message, options = {}) {
    return createMessage({ ...options, message, type: 'error' })
  },
  info(message, options = {}) {
    return createMessage({ ...options, message, type: 'info' })
  }
}

// MessageBox 组件
const MessageBoxComponent = {
  props: {
    title: { type: String, default: '提示' },
    message: { type: String, default: '' },
    type: { type: String, default: 'warning' },
    showCancelButton: { type: Boolean, default: false },
    confirmButtonText: { type: String, default: '确定' },
    cancelButtonText: { type: String, default: '取消' },
    isHtml: { type: Boolean, default: false },
    done: { type: Function, default: null }
  },
  data() {
    return { visible: false, settled: false }
  },
  mounted() {
    this.showTimer = setTimeout(() => { this.visible = true }, 10)
    // Esc 等同取消，避免用户困在弹窗里；键盘事件挂在 document 上以覆盖初始焦点不在弹窗的情况。
    this.onKeydown = (event) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        event.stopPropagation()
        this.cancel()
      }
    }
    document.addEventListener('keydown', this.onKeydown)
    this.$nextTick(() => {
      const target = this.$el?.querySelector?.('[data-autofocus]') || this.$el?.querySelector?.('.messagebox-btn-confirm')
      target?.focus?.()
    })
  },
  beforeUnmount() {
    clearTimeout(this.showTimer)
    clearTimeout(this.closeTimer)
    document.removeEventListener('keydown', this.onKeydown)
  },
  methods: {
    settle(confirmed) {
      if (this.settled) return
      this.settled = true
      this.visible = false
      this.closeTimer = setTimeout(() => { this.done?.(confirmed) }, 180)
    },
    cancel() { this.settle(false) },
    confirm() { this.settle(true) }
  },
  render() {
    const messageNode = this.isHtml
      ? h('div', { class: 'messagebox-message', innerHTML: this.message })
      : h('p', { class: 'messagebox-message' }, this.message)
    const titleId = `messagebox-title-${Math.random().toString(36).slice(2, 8)}`

    return h('div', {
      class: ['messagebox-overlay', this.visible ? 'is-visible' : ''],
      onClick: (event) => {
        if (event.target === event.currentTarget) this.cancel()
      }
    }, [
      h('div', {
        class: 'messagebox',
        role: 'alertdialog',
        'aria-modal': 'true',
        'aria-labelledby': titleId,
        onClick: event => event.stopPropagation()
      }, [
        h('div', { class: 'messagebox-header' }, [
          h('h3', { class: 'messagebox-title', id: titleId }, this.title),
          h('button', {
            type: 'button',
            class: 'messagebox-close',
            'aria-label': '关闭',
            onClick: this.cancel
          }, '×')
        ]),
        h('div', { class: 'messagebox-content' }, [
          h('span', { class: `messagebox-icon messagebox-icon-${this.type}`, 'aria-hidden': 'true' }, '!'),
          messageNode
        ]),
        h('div', { class: 'messagebox-footer' }, [
          this.showCancelButton
            ? h('button', {
                type: 'button',
                class: 'messagebox-btn messagebox-btn-cancel',
                'data-autofocus': '',
                onClick: this.cancel
              }, this.cancelButtonText)
            : null,
          h('button', {
            type: 'button',
            class: 'messagebox-btn messagebox-btn-confirm',
            'data-autofocus': this.showCancelButton ? undefined : '',
            onClick: this.confirm
          }, this.confirmButtonText)
        ])
      ])
    ])
  }
}

function captureReturnFocusTarget(options) {
  if (options?.returnFocusTo && typeof options.returnFocusTo.focus === 'function') {
    return options.returnFocusTo
  }
  if (typeof document === 'undefined') return null
  const active = document.activeElement
  if (!active || active === document.body || active === document.documentElement) return null
  return typeof active.focus === 'function' ? active : null
}

function restoreReturnFocus(target) {
  if (!target || typeof target.focus !== 'function') return
  if (target.isConnected === false || target.disabled) return
  try {
    target.focus({ preventScroll: true })
  } catch {
    target.focus()
  }
}

function mountMessageBox({ message, title, options, defaultType, showCancelButton, resolve, reject }) {
  if (typeof document === 'undefined') {
    reject?.(new Error('当前环境不支持确认框'))
    return
  }
  const returnFocusTarget = captureReturnFocusTarget(options)
  const container = document.createElement('div')
  document.body.appendChild(container)
  const cleanup = () => {
    render(null, container)
    container.remove()
    restoreReturnFocus(returnFocusTarget)
  }
  const done = (confirmed) => {
    cleanup()
    if (confirmed) resolve()
    else reject?.()
  }
  render(h(MessageBoxComponent, {
    title,
    message,
    type: defaultType,
    showCancelButton,
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    isHtml: false,
    ...options,
    done
  }), container)
}

// MessageBox 方法
export const MessageBox = {
  /**
   * 打开确认框，确认时 resolve，取消、关闭、点击遮罩或按 Esc 时 reject。
   * @param {string} message 提示正文。
   * @param {string} [title] 标题。
   * @param {object} [options] 按钮文案与样式覆盖。
   * @returns {Promise<void>} 用户确认后完成。
   */
  confirm(message, title = '提示', options = {}) {
    return new Promise((resolve, reject) => {
      mountMessageBox({ message, title, options, defaultType: 'warning', showCancelButton: true, resolve, reject })
    })
  },
  /**
   * 打开仅含确认按钮的提示框。
   * @param {string} message 提示正文。
   * @param {string} [title] 标题。
   * @param {object} [options] 按钮文案与样式覆盖。
   * @returns {Promise<void>} 用户关闭后完成。
   */
  alert(message, title = '提示', options = {}) {
    return new Promise((resolve, reject) => {
      mountMessageBox({ message, title, options, defaultType: 'info', showCancelButton: false, resolve, reject })
    })
  }
}

// 添加全局样式
if (typeof document !== 'undefined' && document.head) {
  const style = document.createElement('style')
  style.textContent = `
  .messagebox-overlay {
    position: fixed;
    inset: 0;
    background: rgba(20, 34, 27, 0.46);
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 20px;
    z-index: 10200;
    opacity: 0;
    transition: opacity 0.2s ease;
  }

  .messagebox-overlay.is-visible { opacity: 1; }

  .messagebox {
    width: min(440px, 100%);
    background: #faf9f6;
    border: 1px solid #e6e2d8;
    border-radius: 14px;
    transform: translateY(8px) scale(0.98);
    transition: transform 0.2s ease;
    box-shadow: 0 20px 48px rgba(24, 35, 29, 0.24);
    overflow: hidden;
  }

  .messagebox-overlay.is-visible .messagebox { transform: none; }

  .messagebox-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 18px 22px 12px;
  }

  .messagebox-title {
    margin: 0;
    font-size: 17px;
    font-weight: 600;
    color: #1c1b18;
  }

  .messagebox-close {
    width: 44px;
    height: 44px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    border: 0;
    border-radius: 50%;
    background: transparent;
    font-size: 22px;
    line-height: 1;
    color: #6f6c64;
    cursor: pointer;
    transition: background-color 0.2s, color 0.2s;
  }

  .messagebox-close:hover,
  .messagebox-close:focus-visible {
    background: #ece8de;
    color: #1c1b18;
    outline: none;
  }

  .messagebox-content {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 6px 22px 22px;
  }

  .messagebox-icon {
    flex: 0 0 24px;
    width: 24px;
    height: 24px;
    margin-top: 1px;
    border-radius: 50%;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    font-size: 14px;
    font-weight: 700;
    color: #faf9f6;
    background: #b86b35;
  }

  .messagebox-icon-info { background: #1b4332; }

  .messagebox-message {
    margin: 0;
    font-size: 14px;
    line-height: 1.7;
    color: #46443f;
    overflow-wrap: anywhere;
  }

  .messagebox-footer {
    display: flex;
    justify-content: flex-end;
    gap: 10px;
    padding: 14px 22px 18px;
    background: #f3f0e8;
    border-top: 1px solid #e6e2d8;
  }

  .messagebox-btn {
    min-height: 44px;
    padding: 10px 20px;
    border: 1px solid #d6d1c4;
    border-radius: 8px;
    background: #ffffff;
    color: #46443f;
    cursor: pointer;
    font-size: 14px;
    font-weight: 500;
    transition: background-color 0.2s, border-color 0.2s, color 0.2s;
  }

  .messagebox-btn:hover,
  .messagebox-btn:focus-visible {
    border-color: #1b4332;
    color: #1b4332;
    outline: none;
  }

  .messagebox-btn:focus-visible {
    box-shadow: 0 0 0 3px rgba(27, 67, 50, 0.25);
  }

  .messagebox-btn-confirm {
    background: #9a5a2c;
    border-color: #9a5a2c;
    color: #faf9f6;
  }

  .messagebox-btn-confirm:hover,
  .messagebox-btn-confirm:focus-visible {
    background: #7f4921;
    border-color: #7f4921;
    color: #faf9f6;
  }

  @media (max-width: 480px) {
    .messagebox-footer { flex-direction: row; }
    .messagebox-btn { flex: 1 1 0; width: auto; padding: 10px 12px; }
  }

  /* 快速查看弹窗样式 */
.quick-view-content {
  padding: 0;
}

.quick-view-image {
  position: relative;
  margin: -20px -20px 15px -20px;
  height: 180px;
  overflow: hidden;
}

.quick-view-image img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.quick-view-badge {
  position: absolute;
  top: 12px;
  right: 12px;
  background: linear-gradient(135deg, #0f766e 0%, #0d9488 100%);
  color: #fff;
  padding: 4px 10px;
  border-radius: 20px;
  font-size: 13px;
  font-weight: bold;
}

.quick-view-title {
  font-size: 1.4rem;
  font-weight: bold;
  color: #333;
  margin: 0 0 10px 0;
}

.quick-view-location {
  display: flex;
  align-items: center;
  gap: 5px;
  color: #666;
  font-size: 14px;
  margin: 0 0 10px 0;
}

.quick-view-desc {
  color: #666;
  font-size: 14px;
  line-height: 1.6;
  margin: 0 0 15px 0;
}

.quick-view-section {
  margin-bottom: 15px;
}

.quick-view-section h4 {
  font-size: 14px;
  font-weight: bold;
  color: #333;
  margin: 0 0 8px 0;
}

.quick-view-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.quick-view-tags .tag {
  background: #f0fdfa;
  color: #0f766e;
  padding: 4px 10px;
  border-radius: 15px;
  font-size: 12px;
}

.quick-view-tips {
  color: #666;
  font-size: 13px;
  line-height: 1.6;
  margin: 0;
  background: #f8f9fa;
  padding: 10px;
  border-radius: 8px;
}

.quick-view-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 15px;
  border-top: 1px solid #eee;
  margin-top: 10px;
}

.quick-view-price {
  display: flex;
  flex-direction: column;
}

.quick-view-price .label {
  font-size: 12px;
  color: #999;
}

.quick-view-price .price {
  font-size: 1.4rem;
  font-weight: bold;
  color: #ff6b6b;
}

.quick-view-time {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: #999;
}
`
  document.head.appendChild(style)
}

export default { Message, MessageBox }
