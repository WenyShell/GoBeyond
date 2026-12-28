<template>
  <div class="auth-page">
    <div class="auth-split">
      <!-- 左侧 46% 视觉大片 -->
      <aside class="auth-hero">
        <img
          src="/images/gobeyond/banner-chuanxi.jpg"
          alt="川西雪山秘境"
          class="hero-photo"
          @error="handleImageError"
        />
        <div class="hero-scrim"></div>

        <div class="hero-inner">
          <router-link to="/" class="back-home-link">
            <Icon name="arrow-left" :size="15" />
            <span>返回首页</span>
          </router-link>

          <div class="hero-caption-block">
            <BrandLogo theme="dark" size="md" />
            <p class="photo-credit">川西 · 折多山与新都桥秋色</p>
          </div>
        </div>
      </aside>

      <!-- 右侧 54% 精致表单区 -->
      <main class="auth-panel">
        <div class="auth-card">
          <div class="mobile-top-bar">
            <BrandLogo theme="light" size="sm" />
            <router-link to="/" class="mobile-home-link">← 返回首页</router-link>
          </div>

          <header class="card-header">
            <h2 class="card-title">登录账号</h2>
            <p class="card-subtitle">登录后可管理订单、咨询记录与收藏夹。</p>
          </header>

          <div v-if="loginError" class="alert-banner" role="alert">
            <Icon name="error" :size="16" color="#dc2626" />
            <span>{{ loginError }}</span>
            <button type="button" class="alert-close" aria-label="关闭提示" @click="loginError = ''">×</button>
          </div>

          <form class="auth-form" novalidate @submit.prevent="handleLogin">
            <div class="form-group">
              <label class="field-label">用户名</label>
              <Input
                v-model="loginForm.username"
                placeholder="请输入用户名"
                prefix-icon="user"
                size="large"
                clearable
                @input="handleInputChange"
              />
              <span v-if="errors.username" class="error-message">{{ errors.username }}</span>
            </div>

            <div class="form-group">
              <label class="field-label">密码</label>
              <Input
                v-model="loginForm.password"
                type="password"
                placeholder="请输入密码"
                prefix-icon="lock"
                size="large"
                clearable
                @input="handleInputChange"
              />
              <span v-if="errors.password" class="error-message">{{ errors.password }}</span>
            </div>

            <div class="form-group">
              <label class="field-label">图形验证码</label>
              <div class="captcha-row">
                <div class="captcha-input-wrap">
                  <Input
                    v-model="loginForm.captcha"
                    placeholder="请输入验证码"
                    prefix-icon="shield"
                    size="large"
                    clearable
                  />
                </div>
                <button
                  type="button"
                  class="captcha-box"
                  title="点击刷新验证码"
                  aria-label="刷新验证码"
                  :disabled="captchaLoading || loading"
                  @click="refreshCaptcha()"
                >
                  <img v-if="captchaImage" :src="captchaImage" alt="验证码" class="captcha-image" @error="invalidateCaptcha" />
                  <span v-else class="captcha-placeholder">
                    <Icon name="refresh" :size="16" />
                    <span>点击刷新</span>
                  </span>
                </button>
              </div>
              <span v-if="errors.captcha" class="error-message">{{ errors.captcha }}</span>
              <span class="captcha-hint">看不清？点击右侧图片刷新验证码</span>
            </div>

            <div class="form-options">
              <label class="remember-me">
                <input type="checkbox" v-model="loginForm.remember" />
                <span>记住用户名</span>
              </label>
              <button type="button" class="text-link" @click="goToForgotPassword">忘记密码？</button>
            </div>

            <button type="submit" class="submit-btn" :disabled="loading || captchaLoading || !loginForm.captchaUuid">
              <span v-if="loading" class="loading-spinner"></span>
              <span>{{ loading ? '登录中...' : '立即登录' }}</span>
            </button>
          </form>

          <footer class="card-footer">
            <span>还没有账号？</span>
            <button type="button" class="text-link strong" @click="goToRegister">免费注册账号</button>
          </footer>
        </div>
      </main>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { resolveSafeReturn } from '@/router/inquiryReturn'
import { userApi } from '@/api'
import { accountStorage, setAuthSession } from '@/utils/session'
import { authErrorMessage, isCanceledRequest, isRateLimited, requestErrorMessage } from '@/utils/requestError'
import BrandLogo from '@/components/BrandLogo.vue'
import Input from '@/components/ui/Input.vue'
import Icon from '@/components/ui/Icon.vue'
import { Message } from '@/utils/message'
import { handleImageError } from '@/utils/media'

const router = useRouter()
const route = useRoute()

const loginForm = reactive({
  username: accountStorage.getItem('rememberedUsername') || '',
  password: '',
  captcha: '',
  captchaUuid: '',
  remember: accountStorage.getItem('rememberPassword') === 'true'
})

const errors = reactive({
  username: '',
  password: '',
  captcha: ''
})

const loading = ref(false)
const captchaImage = ref('')
const loginError = ref('')
const captchaLoading = ref(false)
const captchaController = new AbortController()

const showError = (message) => {
  loginError.value = message
}

const validateForm = () => {
  let isValid = true
  errors.username = ''
  errors.password = ''
  errors.captcha = ''

  if (!loginForm.username.trim()) {
    errors.username = '请输入用户名'
    isValid = false
  }
  if (!loginForm.password) {
    errors.password = '请输入密码'
    isValid = false
  }
  if (!loginForm.captcha.trim()) {
    errors.captcha = '请输入验证码'
    isValid = false
  }
  if (!loginForm.captchaUuid) {
    errors.captcha = '请刷新验证码后再登录'
    isValid = false
  }
  return isValid
}

const invalidateCaptcha = () => {
  captchaImage.value = ''
  loginForm.captchaUuid = ''
  errors.captcha = '验证码加载失败，请点击刷新重试'
}

const refreshCaptcha = async () => {
  if (captchaLoading.value) return
  captchaLoading.value = true
  captchaImage.value = ''
  loginForm.captchaUuid = ''
  loginForm.captcha = ''
  errors.captcha = ''
  try {
    const response = await userApi.getCaptcha({ signal: captchaController.signal })
    const [image, uuid, extra] = String(response).split('|')
    if (!image.startsWith('data:image/') || !uuid?.trim() || extra !== undefined) {
      invalidateCaptcha()
      return
    }
    captchaImage.value = image
    loginForm.captchaUuid = uuid
  } catch (error) {
    if (!captchaController.signal.aborted && !isCanceledRequest(error)) {
      invalidateCaptcha()
      errors.captcha = `${requestErrorMessage(error, '验证码加载失败，请点击刷新重试')}。请点击图片位置重试`
    }
  } finally {
    captchaLoading.value = false
  }
}

const handleInputChange = () => {
  if (loginError.value) {
    loginError.value = ''
  }
}

const handleLogin = async () => {
  if (loading.value || captchaLoading.value || !validateForm()) return

  loading.value = true
  loginError.value = ''

  try {
    const response = await userApi.login({
      username: loginForm.username.trim(),
      password: loginForm.password,
      captcha: loginForm.captcha.trim().toUpperCase(),
      captchaUuid: loginForm.captchaUuid
    })

    if (response?.token) {
      setAuthSession(response)

      if (loginForm.remember) {
        accountStorage.setItem('rememberedUsername', loginForm.username)
        accountStorage.setItem('rememberPassword', 'true')
      } else {
        accountStorage.removeItem('rememberedUsername')
        accountStorage.removeItem('rememberPassword')
      }

      Message.success('登录成功，欢迎回来！')
      const redirect = resolveSafeReturn(router, route.query.redirect)
      await router.replace(redirect || '/')
    } else {
      throw new Error(response?.message || '登录失败，请重试')
    }
  } catch (error) {
    // 验证码必验前后端状态码不同，登录页统一就地展示 Result.message，5xx 固定繁忙文案；不触发全局会话清理或跳转。
    if (isCanceledRequest(error)) return
    showError(authErrorMessage(error, '登录失败，请检查用户名和密码'))
    // 429 表示请求被频控拦截、验证码尚未核销，保留当前验证码避免连续刷新加重限流。
    if (!isRateLimited(error)) await refreshCaptcha()
  } finally {
    loading.value = false
  }
}

const goToRegister = () => {
  const redirect = resolveSafeReturn(router, route.query.redirect)
  router.push({ name: 'Register', query: redirect ? { redirect } : {} })
}

const goToForgotPassword = () => {
  router.push('/forgot-password')
}

onMounted(refreshCaptcha)
onUnmounted(() => captchaController.abort())
</script>

<style scoped>
.auth-page {
  min-height: 100vh;
  background: #faf9f6;
}

.auth-split {
  display: flex;
  min-height: 100vh;
}

.auth-hero {
  flex: 0 0 46%;
  position: relative;
  overflow: hidden;
  background: #18231d;
  display: flex;
}

.hero-photo {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.hero-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(24, 35, 29, 0.28) 0%,
    rgba(24, 35, 29, 0.08) 45%,
    rgba(24, 35, 29, 0.72) 100%
  );
}

.hero-inner {
  position: relative;
  z-index: 2;
  padding: 36px 40px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: 100%;
  color: #faf9f6;
}

.back-home-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  padding: 7px 14px;
  border-radius: 6px;
  background: rgba(24, 35, 29, 0.45);
  border: 1px solid rgba(250, 249, 246, 0.25);
  color: #faf9f6;
  font-size: 0.84rem;
  font-weight: 500;
}

.back-home-link:hover {
  background: rgba(24, 35, 29, 0.68);
  color: #faf9f6;
}

.hero-caption-block {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.photo-credit {
  font-size: 0.86rem;
  color: rgba(250, 249, 246, 0.84);
  letter-spacing: 0.04em;
}

.auth-panel {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 28px;
  background: #faf9f6;
}

.auth-card {
  width: 100%;
  max-width: 430px;
  background: #ffffff;
  border-radius: 12px;
  padding: 38px 36px;
  border: 1px solid #e6e2d8;
}

.mobile-top-bar {
  display: none;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
  padding-bottom: 16px;
  border-bottom: 1px solid #f1f5f9;
}

.mobile-home-link {
  font-size: 0.86rem;
  font-weight: 600;
  color: #0f766e;
}

.card-header {
  margin-bottom: 28px;
}

.card-title {
  font-size: 1.75rem;
  font-weight: 800;
  color: #0f172a;
  letter-spacing: -0.02em;
  margin-bottom: 6px;
}

.card-subtitle {
  font-size: 0.92rem;
  color: #64748b;
}

.alert-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-radius: 10px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: 0.86rem;
  margin-bottom: 18px;
}

.alert-close {
  margin-left: auto;
  border: none;
  background: transparent;
  color: #b91c1c;
  font-size: 1.15rem;
  cursor: pointer;
  line-height: 1;
}

.form-group {
  margin-bottom: 18px;
}

.field-label {
  display: block;
  font-size: 0.84rem;
  font-weight: 600;
  color: #334155;
  margin-bottom: 6px;
}

.error-message {
  display: block;
  color: #dc2626;
  font-size: 0.78rem;
  margin-top: 5px;
}

.captcha-row {
  display: flex;
  gap: 10px;
  align-items: stretch;
}

.captcha-input-wrap {
  flex: 1;
  min-width: 0;
}

.captcha-box {
  flex: 0 0 124px;
  height: 44px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #f8fafc;
  padding: 2px;
  cursor: pointer;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.captcha-box:hover {
  border-color: #0f766e;
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.1);
}

.captcha-image {
  width: 100%;
  height: 100%;
  object-fit: contain;
  border-radius: 7px;
}

.captcha-placeholder {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #64748b;
  font-size: 0.78rem;
}

.captcha-hint {
  display: block;
  margin-top: 5px;
  font-size: 0.76rem;
  color: #94a3b8;
}

.form-options {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 22px;
}

.remember-me {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 0.86rem;
  color: #475569;
  cursor: pointer;
  user-select: none;
}

.remember-me input {
  width: 15px;
  height: 15px;
  accent-color: #0f766e;
  cursor: pointer;
}

.text-link {
  border: none;
  background: transparent;
  color: #1b4332;
  font-size: 0.88rem;
  font-weight: 500;
  cursor: pointer;
  padding: 0;
}

.text-link:hover {
  color: #2d6a4f;
  text-decoration: underline;
}

.text-link.strong {
  font-weight: 700;
}

.submit-btn {
  width: 100%;
  height: 44px;
  border: none;
  border-radius: 6px;
  background: #1b4332;
  color: #faf9f6;
  font-size: 0.95rem;
  font-weight: 600;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  transition: background-color 0.2s;
}

.submit-btn:hover:not(:disabled) {
  background: #2d6a4f;
}

.submit-btn:disabled {
  opacity: 0.7;
  cursor: not-allowed;
}

.loading-spinner {
  width: 16px;
  height: 16px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.75s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

.card-footer {
  margin-top: 24px;
  padding-top: 20px;
  border-top: 1px solid #f1f5f9;
  text-align: center;
  font-size: 0.88rem;
  color: #64748b;
  display: flex;
  justify-content: center;
  gap: 6px;
}

@media (max-width: 960px) {
  .auth-hero {
    display: none;
  }
  .mobile-top-bar {
    display: flex;
  }
  .auth-panel {
    padding: 24px 16px;
  }
  .auth-card {
    padding: 28px 24px;
  }
}
</style>
