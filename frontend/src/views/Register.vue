<template>
  <div class="auth-page">
    <div class="auth-split">
      <!-- 左侧 46% 视觉大片 -->
      <aside class="auth-hero">
        <img
          src="/images/gobeyond/banner-dali.jpg"
          alt="大理苍山洱海"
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
            <p class="photo-credit">云南 · 大理洱海海西清晨</p>
          </div>
        </div>
      </aside>

      <!-- 右侧 54% 精致表单区 -->
      <main class="auth-panel">
        <div class="auth-card register-card">
          <div class="mobile-top-bar">
            <BrandLogo theme="light" size="sm" />
            <router-link to="/" class="mobile-home-link">← 返回首页</router-link>
          </div>

          <header class="card-header">
            <h2 class="card-title">注册账号</h2>
            <p class="card-subtitle">填写基本信息，手机号可留空。</p>
          </header>

          <div v-if="registerError" class="alert-banner" role="alert">
            <Icon name="error" :size="16" color="#dc2626" />
            <span>{{ registerError }}</span>
            <button type="button" class="alert-close" aria-label="关闭提示" @click="registerError = ''">×</button>
          </div>

          <form class="auth-form" novalidate @submit.prevent="handleRegister">
            <div class="form-grid-2">
              <div class="form-group">
                <label class="field-label">用户名 <span class="req">*</span></label>
                <Input
                  v-model="registerForm.username"
                  placeholder="3-20 位字符"
                  prefix-icon="user"
                  size="large"
                  clearable
                />
                <span v-if="errors.username" class="error-message">{{ errors.username }}</span>
              </div>

              <div class="form-group">
                <label class="field-label">真实姓名（选填）</label>
                <Input
                  v-model="registerForm.realName"
                  placeholder="请输入姓名"
                  prefix-icon="id-card"
                  size="large"
                  clearable
                />
              </div>
            </div>

            <div class="form-grid-2">
              <div class="form-group">
                <label class="field-label">设置密码 <span class="req">*</span></label>
                <Input
                  v-model="registerForm.password"
                  type="password"
                  placeholder="6-20 位密码"
                  prefix-icon="lock"
                  size="large"
                  clearable
                />
                <span v-if="errors.password" class="error-message">{{ errors.password }}</span>
              </div>

              <div class="form-group">
                <label class="field-label">确认密码 <span class="req">*</span></label>
                <Input
                  v-model="registerForm.confirmPassword"
                  type="password"
                  placeholder="再次输入密码"
                  prefix-icon="verified"
                  size="large"
                  clearable
                />
                <span v-if="errors.confirmPassword" class="error-message">{{ errors.confirmPassword }}</span>
              </div>
            </div>

            <div class="form-grid-2">
              <div class="form-group">
                <label class="field-label">电子邮箱 <span class="req">*</span></label>
                <Input
                  v-model="registerForm.email"
                  placeholder="name@example.com"
                  prefix-icon="mail"
                  size="large"
                  clearable
                />
                <span v-if="errors.email" class="error-message">{{ errors.email }}</span>
              </div>

              <div class="form-group">
                <label class="field-label">手机号（选填）</label>
                <Input
                  v-model="registerForm.phone"
                  placeholder="11 位手机号（可留空）"
                  prefix-icon="phone"
                  size="large"
                  clearable
                />
                <span v-if="errors.phone" class="error-message">{{ errors.phone }}</span>
              </div>
            </div>

            <div class="form-group">
              <label class="field-label">图形验证码 <span class="req">*</span></label>
              <div class="captcha-row">
                <div class="captcha-input-wrap">
                  <Input
                    v-model="registerForm.captcha"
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
                  @click="refreshCaptcha"
                >
                  <img v-if="captchaImage" :src="captchaImage" alt="验证码" class="captcha-image" />
                  <span v-else class="captcha-placeholder">
                    <Icon name="refresh" :size="16" />
                    <span>点击刷新</span>
                  </span>
                </button>
              </div>
              <span v-if="errors.captcha" class="error-message">{{ errors.captcha }}</span>
            </div>

            <div class="form-options">
              <label class="remember-me">
                <input type="checkbox" v-model="registerForm.remember" />
                <span>记住邮箱</span>
              </label>
            </div>

            <button type="submit" class="submit-btn" :disabled="loading">
              <span v-if="loading" class="loading-spinner"></span>
              <span>{{ loading ? '注册中...' : '立即注册' }}</span>
            </button>
          </form>

          <footer class="card-footer">
            <span>已有账号？</span>
            <button type="button" class="text-link strong" @click="goToLogin">立即登录</button>
          </footer>
        </div>
      </main>
    </div>
  </div>
</template>

<script setup>
import { accountStorage, setAuthSession } from '@/utils/session'
import { ref, reactive, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { resolveSafeReturn } from '@/router/inquiryReturn'
import { userApi } from '@/api'
import { authErrorMessage, isCanceledRequest, isRateLimited, requestErrorMessage } from '@/utils/requestError'
import BrandLogo from '@/components/BrandLogo.vue'
import Input from '@/components/ui/Input.vue'
import Icon from '@/components/ui/Icon.vue'
import { Message } from '@/utils/message'
import { handleImageError } from '@/utils/media'

const router = useRouter()
const route = useRoute()

const registerForm = reactive({
  username: accountStorage.getItem('rememberedEmail') || '',
  realName: '',
  password: '',
  confirmPassword: '',
  email: accountStorage.getItem('rememberedEmail') || '',
  phone: '',
  captcha: '',
  captchaUuid: '',
  remember: accountStorage.getItem('rememberEmail') === 'true'
})

const loading = ref(false)
const captchaImage = ref('')
const registerError = ref('')
let errorTimeout = null

const showError = (message) => {
  registerError.value = message
  if (errorTimeout) clearTimeout(errorTimeout)
  errorTimeout = setTimeout(() => {
    registerError.value = ''
  }, 5000)
}

const errors = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  email: '',
  phone: '',
  captcha: ''
})

const validateForm = (phone) => {
  let isValid = true
  errors.username = ''
  errors.password = ''
  errors.confirmPassword = ''
  errors.email = ''
  errors.phone = ''
  errors.captcha = ''

  if (!registerForm.username || registerForm.username.length < 3 || registerForm.username.length > 20) {
    errors.username = '用户名长度必须在3-20个字符之间'
    isValid = false
  }
  if (!registerForm.password || registerForm.password.length < 6 || registerForm.password.length > 20) {
    errors.password = '密码长度必须在6-20个字符之间'
    isValid = false
  }
  if (registerForm.password !== registerForm.confirmPassword) {
    errors.confirmPassword = '两次输入的密码不一致'
    isValid = false
  }
  if (!registerForm.email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(registerForm.email)) {
    errors.email = '请输入有效的邮箱地址'
    isValid = false
  }
  if (phone && !/^1[3-9]\d{9}$/.test(phone)) {
    errors.phone = '请输入有效的手机号'
    isValid = false
  }
  if (!registerForm.captcha) {
    errors.captcha = '请输入验证码'
    isValid = false
  }
  if (!registerForm.captchaUuid) {
    errors.captcha = '请刷新验证码后再注册'
    isValid = false
  }
  return isValid
}

const refreshCaptcha = async () => {
  try {
    const response = await userApi.getCaptcha()
    const [image, uuid, extra] = String(response).split('|')
    if (!image.startsWith('data:image/') || !uuid?.trim() || extra !== undefined) {
      throw new Error('验证码格式错误')
    }
    captchaImage.value = image
    registerForm.captchaUuid = uuid
  } catch (error) {
    if (isCanceledRequest(error)) return
    showError(requestErrorMessage(error, '验证码加载失败，请点击刷新重试'))
    captchaImage.value = ''
    registerForm.captchaUuid = ''
  }
}

const handleRegister = async () => {
  const phone = registerForm.phone.trim()
  if (!validateForm(phone) || loading.value) return

  loading.value = true
  registerError.value = ''

  try {
    const response = await userApi.register({
      username: registerForm.username.trim(),
      realName: registerForm.realName.trim(),
      password: registerForm.password,
      confirmPassword: registerForm.confirmPassword,
      email: registerForm.email.trim().toLowerCase(),
      ...(phone && { phone }),
      captcha: registerForm.captcha.trim().toUpperCase(),
      captchaUuid: registerForm.captchaUuid
    })

    if (response?.token) {
      setAuthSession(response)

      if (registerForm.remember) {
        accountStorage.setItem('rememberedEmail', registerForm.email)
        accountStorage.setItem('rememberEmail', 'true')
      } else {
        accountStorage.removeItem('rememberedEmail')
        accountStorage.removeItem('rememberEmail')
      }

      Message.success('注册成功！欢迎加入GoBeyond！')
      const redirect = resolveSafeReturn(router, route.query.redirect)
      await router.replace(redirect || '/')
    } else {
      throw new Error(response?.message || '注册失败')
    }
  } catch (error) {
    if (isCanceledRequest(error)) return
    showError(authErrorMessage(error, '注册失败，请检查信息'))
    // 429 表示请求被频控拦截、验证码尚未核销，保留当前验证码避免连续刷新加重限流。
    if (!isRateLimited(error)) {
      registerForm.captcha = ''
      await refreshCaptcha()
    }
  } finally {
    loading.value = false
  }
}

const goToLogin = () => {
  const redirect = resolveSafeReturn(router, route.query.redirect)
  router.push({ name: 'Login', query: redirect ? { redirect } : {} })
}

onMounted(() => {
  refreshCaptcha()
})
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
  padding: 36px 28px;
  background: #faf9f6;
}

.auth-card {
  width: 100%;
  max-width: 530px;
  background: #ffffff;
  border-radius: 12px;
  padding: 34px 36px;
  border: 1px solid #e6e2d8;
}

.mobile-top-bar {
  display: none;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
  padding-bottom: 14px;
  border-bottom: 1px solid #f1f5f9;
}

.mobile-home-link {
  font-size: 0.86rem;
  font-weight: 600;
  color: #0f766e;
}

.card-header {
  margin-bottom: 24px;
}

.card-title {
  font-size: 1.7rem;
  font-weight: 800;
  color: #0f172a;
  letter-spacing: -0.02em;
  margin-bottom: 6px;
}

.card-subtitle {
  font-size: 0.9rem;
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

.form-grid-2 {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14px;
}

.form-group {
  margin-bottom: 14px;
}

.field-label {
  display: block;
  font-size: 0.82rem;
  font-weight: 600;
  color: #334155;
  margin-bottom: 6px;
}

.req {
  color: #dc2626;
}

.error-message {
  display: block;
  color: #dc2626;
  font-size: 0.76rem;
  margin-top: 4px;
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

.form-options {
  display: flex;
  align-items: center;
  margin: 6px 0 20px;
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
  margin-top: 22px;
  padding-top: 18px;
  border-top: 1px solid #f1f5f9;
  text-align: center;
  font-size: 0.88rem;
  color: #64748b;
  display: flex;
  justify-content: center;
  gap: 6px;
}

.text-link {
  border: none;
  background: transparent;
  color: #1b4332;
  font-size: 0.88rem;
  cursor: pointer;
  padding: 0;
}

.text-link.strong {
  font-weight: 700;
}

.text-link:hover {
  color: #2d6a4f;
  text-decoration: underline;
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
    padding: 26px 22px;
  }
}

@media (max-width: 560px) {
  .form-grid-2 {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>
