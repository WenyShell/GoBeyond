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
  props: ['title', 'message', 'type', 'showCancelButton', 'confirmButtonText', 'cancelButtonText', 'isHtml'],
  data() {
    return {
      visible: false
    }
  },
  mounted() {
    setTimeout(() => this.visible = true, 10)
  },
  methods: {
    close() {
      this.visible = false
      setTimeout(() => {
        this.$el.remove()
        this.reject?.()
      }, 300)
    },
    confirm() {
      this.visible = false
      setTimeout(() => {
        this.$el.remove()
        this.resolve?.()
      }, 300)
    }
  },
  render() {
    const messageNode = this.isHtml
      ? h('div', { class: 'messagebox-message', innerHTML: this.message })
      : h('span', { class: 'messagebox-message' }, this.message)
    
    return h('div', {
      class: ['messagebox-overlay', this.visible ? 'is-visible' : '']
    }, [
      h('div', { class: 'messagebox' }, [
        h('div', { class: 'messagebox-header' }, [
          h('span', { class: 'messagebox-title' }, this.title),
          h('span', { class: 'messagebox-close', onClick: this.close }, '×')
        ]),
        h('div', { class: 'messagebox-content' }, [
          h('span', { class: `messagebox-icon messagebox-icon-${this.type}` }),
          messageNode
        ]),
        h('div', { class: 'messagebox-footer' }, [
          this.showCancelButton 
            ? h('button', { 
                class: 'messagebox-btn messagebox-btn-cancel',
                onClick: this.close 
              }, this.cancelButtonText)
            : null,
          h('button', { 
            class: 'messagebox-btn messagebox-btn-confirm',
            onClick: this.confirm 
          }, this.confirmButtonText)
        ])
      ])
    ])
  }
}

// MessageBox 方法
export const MessageBox = {
  confirm(message, title = '提示', options = {}) {
    return new Promise((resolve, reject) => {
      const container = document.createElement('div')
      document.body.appendChild(container)
      
      const vnode = h(MessageBoxComponent, {
        title,
        message,
        type: 'warning',
        showCancelButton: true,
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        isHtml: false,
        ...options
      })
      
      vnode.component = { exposed: { resolve, reject } }
      render(vnode, container)
    })
  },
  
  alert(message, title = '提示', options = {}) {
    return new Promise((resolve) => {
      const container = document.createElement('div')
      document.body.appendChild(container)
      
      const vnode = h(MessageBoxComponent, {
        title,
        message,
        type: 'info',
        showCancelButton: false,
        confirmButtonText: '确定',
        isHtml: false,
        ...options
      })
      
      vnode.component = { exposed: { resolve, reject: resolve } }
      render(vnode, container)
    })
  }
}

// 添加全局样式
const style = document.createElement('style')
style.textContent = `
  .messagebox-overlay {
    position: fixed;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    background: rgba(0, 0, 0, 0.5);
    display: flex;
    align-items: center;
    justify-content: center;
    z-index: 9999;
    opacity: 0;
    transition: opacity 0.3s ease;
  }
  
  .messagebox-overlay.is-visible { opacity: 1; }
  
  .messagebox {
    background: #fff;
    border-radius: 12px;
    min-width: 400px;
    max-width: 500px;
    transform: scale(0.9);
    transition: transform 0.3s ease;
    box-shadow: 0 8px 32px rgba(0, 0, 0, 0.2);
  }
  
  .messagebox-overlay.is-visible .messagebox { transform: scale(1); }
  
  .messagebox-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 16px 20px;
    border-bottom: 1px solid #e4e7ed;
  }
  
  .messagebox-title {
    font-size: 16px;
    font-weight: 600;
    color: #303133;
  }
  
  .messagebox-close {
    font-size: 20px;
    color: #909399;
    cursor: pointer;
    transition: color 0.2s;
  }
  
  .messagebox-close:hover { color: #606266; }
  
  .messagebox-content {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 24px 20px;
  }
  
  .messagebox-message {
    font-size: 14px;
    color: #606266;
    line-height: 1.5;
  }
  
  .messagebox-footer {
    display: flex;
    justify-content: flex-end;
    gap: 12px;
    padding: 12px 20px;
    border-top: 1px solid #e4e7ed;
  }
  
  .messagebox-btn {
    padding: 8px 20px;
    border: 1px solid #dcdfe6;
    border-radius: 6px;
    background: #fff;
    color: #606266;
    cursor: pointer;
    font-size: 14px;
    transition: all 0.2s;
  }
  
  .messagebox-btn:hover {
    border-color: #1b4332;
    color: #1b4332;
  }
  
  .messagebox-btn-confirm {
    background: #1b4332;
    border-color: #1b4332;
    color: #faf9f6;
  }
  
.messagebox-btn-confirm:hover {
  background: #2d6a4f;
  border-color: #2d6a4f;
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

export default { Message, MessageBox }
