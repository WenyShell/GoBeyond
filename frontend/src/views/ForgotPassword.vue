<template>
  <div class="forgot-page">
    <div class="forgot-card">
      <div class="forgot-brand">
        <router-link to="/" aria-label="返回首页">
          <BrandLogo theme="light" size="md" />
        </router-link>
      </div>

      <div class="forgot-header">
        <h1 class="forgot-title">找回密码</h1>
        <p class="forgot-subtitle">通过注册邮箱验证码安全重置密码</p>
      </div>

      <!-- 步骤1: 输入邮箱 -->
      <div v-if="step === 1" class="step-content">
        <div class="form-group">
          <label class="field-label">注册邮箱</label>
          <Input
            v-model="emailForm.email"
            placeholder="请输入注册时的邮箱"
            prefix-icon="mail"
            size="large"
            clearable
            @keyup.enter="handleSendCode"
          />
          <span v-if="errors.email" class="error-message">{{ errors.email }}</span>
          <span v-if="sendError" class="error-message" role="alert">{{ sendError }}</span>
        </div>

        <button class="submit-btn" :disabled="sendingCode" @click="handleSendCode">
          <span v-if="sendingCode" class="loading-spinner"></span>
          <span>{{ sendingCode ? '发送中...' : '发送验证码' }}</span>
        </button>
      </div>

      <!-- 步骤2: 输入验证码和新密码 -->
      <div v-else-if="step === 2" class="step-content">
        <div class="email-display">
          <Icon name="mail" :size="16" color="#0f766e" />
          <span>验证码已发送至：{{ emailForm.email }}</span>
          <button type="button" class="text-link" @click="step = 1">修改</button>
        </div>

        <div class="form-group">
          <label class="field-label">6位验证码</label>
          <Input
            v-model="resetForm.code"
            placeholder="请输入6位验证码"
            prefix-icon="shield"
            size="large"
            clearable
            @keyup.enter="handleResetPassword"
          />
          <span v-if="errors.code" class="error-message">{{ errors.code }}</span>
        </div>

        <div class="form-group">
          <label class="field-label">新密码</label>
          <Input
            v-model="resetForm.newPassword"
            type="password"
            placeholder="请输入新密码（6-20位）"
            prefix-icon="lock"
            size="large"
            clearable
          />
          <span v-if="errors.newPassword" class="error-message">{{ errors.newPassword }}</span>
        </div>

        <div class="form-group">
          <label class="field-label">确认新密码</label>
          <Input
            v-model="resetForm.confirmPassword"
            type="password"
            placeholder="请再次输入新密码"
            prefix-icon="lock"
            size="large"
            clearable
            @keyup.enter="handleResetPassword"
          />
          <span v-if="errors.confirmPassword" class="error-message">{{ errors.confirmPassword }}</span>
        </div>

        <div class="resend-row">
          <span v-if="countdown > 0" class="muted">重新发送验证码：{{ countdown }} 秒</span>
          <template v-else>
            <span class="muted">没收到验证码？</span>
            <button type="button" class="text-link" @click="handleSendCode">重新发送</button>
          </template>
        </div>

        <button class="submit-btn" :disabled="resetting" @click="handleResetPassword">
          <span v-if="resetting" class="loading-spinner"></span>
          <span>{{ resetting ? '重置中...' : '确认重置' }}</span>
        </button>
      </div>

      <!-- 步骤3: 重置成功 -->
      <div v-else class="step-content success-content">
        <div class="success-icon">
          <Icon name="check-circle" :size="56" color="#10b981" />
        </div>
        <h2 class="success-title">密码重置成功</h2>
        <p class="success-message">您的密码已成功更新，请使用新密码登录。</p>
        <button class="submit-btn" @click="goToLogin">立即登录</button>
      </div>

      <div class="form-footer">
        <button type="button" class="back-login" @click="goToLogin">
          <Icon name="arrow-left" :size="14" />
          <span>返回登录</span>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter } from 'vue-router'
import { userApi } from '@/api'
import BrandLogo from '@/components/BrandLogo.vue'
import Input from '@/components/ui/Input.vue'
import Icon from '@/components/ui/Icon.vue'
import { Message } from '@/utils/message'
import { isCanceledRequest, requestErrorMessage } from '@/utils/requestError'

const router = useRouter()

const step = ref(1)
const sendingCode = ref(false)
const sendError = ref('')
const resetting = ref(false)
const countdown = ref(0)
let countdownTimer = null

const emailForm = reactive({ email: '' })
const resetForm = reactive({ code: '', newPassword: '', confirmPassword: '' })
const errors = reactive({ email: '', code: '', newPassword: '', confirmPassword: '' })

const validateEmail = () => {
  errors.email = ''
  if (!emailForm.email.trim()) {
    errors.email = '请输入邮箱地址'
    return false
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(emailForm.email)) {
    errors.email = '请输入有效的邮箱地址'
    return false
  }
  return true
}

const handleSendCode = async () => {
  if (sendingCode.value || !validateEmail()) return
  sendError.value = ''
  sendingCode.value = true
  try {
    await userApi.sendResetPasswordCode(emailForm.email)
    Message.success('验证码已发送至您的邮箱')
    step.value = 2
    startCountdown()
  } catch (error) {
    if (isCanceledRequest(error)) return
    // 统一使用固定安全文案，429 频控提示等待后再试，不直出服务端原始 message。
    sendError.value = requestErrorMessage(error, '发送失败，请重试')
    Message.error(sendError.value)
  } finally {
    sendingCode.value = false
  }
}

const startCountdown = () => {
  countdown.value = 60
  if (countdownTimer) clearInterval(countdownTimer)
  countdownTimer = setInterval(() => {
    countdown.value--
    if (countdown.value <= 0) clearInterval(countdownTimer)
  }, 1000)
}

const validateResetForm = () => {
  let isValid = true
  errors.code = ''
  errors.newPassword = ''
  errors.confirmPassword = ''

  if (!resetForm.code.trim()) {
    errors.code = '请输入验证码'
    isValid = false
  } else if (resetForm.code.length !== 6) {
    errors.code = '验证码为6位数字'
    isValid = false
  }
  if (!resetForm.newPassword) {
    errors.newPassword = '请输入新密码'
    isValid = false
  } else if (resetForm.newPassword.length < 6 || resetForm.newPassword.length > 20) {
    errors.newPassword = '密码长度应为6-20位'
    isValid = false
  }
  if (!resetForm.confirmPassword) {
    errors.confirmPassword = '请再次输入新密码'
    isValid = false
  } else if (resetForm.newPassword !== resetForm.confirmPassword) {
    errors.confirmPassword = '两次输入的密码不一致'
    isValid = false
  }
  return isValid
}

const handleResetPassword = async () => {
  if (resetting.value || !validateResetForm()) return
  resetting.value = true
  try {
    await userApi.resetPassword({
      email: emailForm.email,
      code: resetForm.code,
      newPassword: resetForm.newPassword
    })
    Message.success('密码重置成功')
    step.value = 3
  } catch (error) {
    if (isCanceledRequest(error)) return
    Message.error(requestErrorMessage(error, '重置失败，请重试'))
  } finally {
    resetting.value = false
  }
}

const goToLogin = () => {
  router.push('/login')
}
</script>

<style scoped>
.forgot-page {
  min-height: 100vh;
  background: #faf9f6;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
}

.forgot-card {
  width: 100%;
  max-width: 430px;
  background: #ffffff;
  border-radius: 12px;
  padding: 36px 34px;
  border: 1px solid #e6e2d8;
}

.forgot-brand {
  text-align: center;
  margin-bottom: 22px;
}

.forgot-header {
  text-align: center;
  margin-bottom: 26px;
}

.forgot-title {
  font-size: 1.65rem;
  font-weight: 800;
  color: #0f172a;
  margin-bottom: 6px;
}

.forgot-subtitle {
  font-size: 0.9rem;
  color: #64748b;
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

.email-display {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  background: #f0fdfa;
  border: 1px solid #ccfbf1;
  border-radius: 10px;
  margin-bottom: 18px;
  color: #115e59;
  font-size: 0.86rem;
}

.email-display .text-link {
  margin-left: auto;
}

.resend-row {
  text-align: center;
  font-size: 0.84rem;
  margin-bottom: 18px;
  display: flex;
  justify-content: center;
  gap: 6px;
}

.muted { color: #64748b; }

.text-link {
  border: none;
  background: transparent;
  color: #0f766e;
  font-weight: 600;
  cursor: pointer;
}

.text-link:hover { text-decoration: underline; }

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

.form-footer {
  margin-top: 22px;
  padding-top: 18px;
  border-top: 1px solid #f1f5f9;
  text-align: center;
}

.back-login {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: none;
  background: transparent;
  color: #0f766e;
  font-weight: 600;
  font-size: 0.88rem;
  cursor: pointer;
}

.success-content {
  text-align: center;
  padding: 12px 0;
}

.success-icon { margin-bottom: 14px; }
.success-title { font-size: 1.35rem; font-weight: 800; color: #0f172a; margin-bottom: 8px; }
.success-message { color: #64748b; font-size: 0.92rem; margin-bottom: 24px; }
</style>
