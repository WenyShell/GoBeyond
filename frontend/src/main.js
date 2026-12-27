import { createApp } from 'vue'
import router from './router'
import App from './App.vue'

import './assets/styles/index.css'

// 修复ResizeObserver错误
const resizeObserverErrorHandler = (e) => {
  if (e.message === 'ResizeObserver loop completed with undelivered notifications.') {
    return
  }
  console.error(e)
}
window.addEventListener('error', resizeObserverErrorHandler)

const app = createApp(App)

app.use(router)

app.mount('#app')