<template>
  <form id="inquiry" class="inquiry-form" novalidate @submit.prevent="submit">
    <p v-if="sourceLabel" class="inquiry-source">咨询对象：{{ sourceLabel }}</p>
    <fieldset :disabled="submitting || pending">
      <div class="inquiry-fields">
        <label>姓名 <span aria-hidden="true">*</span>
          <input v-model="form.name" autocomplete="name" required />
        </label>
        <label>电话 <span aria-hidden="true">*</span>
          <input v-model="form.phone" type="tel" autocomplete="tel" required />
        </label>
        <label>邮箱（选填）
          <input v-model="form.email" type="email" autocomplete="email" />
        </label>
        <label>咨询类型 <span aria-hidden="true">*</span>
          <select v-model="form.type" required>
            <option value="" disabled>请选择咨询类型</option>
            <option v-for="(label, value) in inquiryTypes" :key="value" :value="value">{{ label }}</option>
          </select>
        </label>
        <label>目的地（选填）
          <input v-model="form.destination" />
        </label>
        <div class="inquiry-date">
          <label :for="dateId">出行日期（选填）</label>
          <DatePicker
            :id="dateId"
            v-model="form.travelDate"
            aria-label="出行日期（选填）"
            :disabled="submitting || pending"
          />
        </div>
        <label>出行人数（选填）
          <input v-model.number="form.peopleCount" type="number" min="1" max="99" step="1" />
        </label>
        <label>预算（选填）
          <input v-model="form.budget" />
        </label>
        <label class="inquiry-content">咨询内容 <span aria-hidden="true">*</span>
          <textarea v-model="form.content" rows="5" required aria-describedby="inquiry-content-limit"></textarea>
          <small id="inquiry-content-limit">{{ form.content.length }} / {{ contentLimit }} 字符</small>
        </label>
      </div>
      <div class="inquiry-actions">
        <Button type="primary" native-type="submit" :loading="submitting" :disabled="pending">
          {{ submitting ? '提交中…' : '提交咨询' }}
        </Button>
        <Button v-if="!source" :disabled="pending" @click="reset">重置表单</Button>
      </div>
    </fieldset>
    <p v-if="inquiryNo" class="inquiry-success" role="status">
      咨询已提交。咨询编号：<strong>{{ inquiryNo }}</strong>
    </p>
    <p v-if="pending" class="inquiry-pending" role="status">
      提交结果待确认。已保留填写内容，请先联系客户服务核实提交结果。
    </p>
    <p v-if="errorMessage" class="inquiry-error" role="alert">{{ errorMessage }}</p>
  </form>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, useId } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { inquiryApi } from '@/api'
import { Button, DatePicker } from '@/components/ui'
import { clearAuthSession, inquiryHash, resolveInquiryReturn } from '@/router/inquiryReturn'
import { createInquiryPayload, getInquiryResult, inquiryContentLimit, inquiryTypes } from '@/utils/inquiry'
import { requestErrorMessage } from '@/utils/requestError'

const props = defineProps({
  source: { type: String, default: '' },
  sourceId: { type: Number, default: null },
  sourceLabel: { type: String, default: '' },
  destination: { type: String, default: '' }
})
const dateId = `inquiry-date-${useId()}`

const router = useRouter()
const route = useRoute()
const returnTarget = resolveInquiryReturn(router, route.path + inquiryHash)
const storageKey = `gobeyond:inquiry:${returnTarget}`
const defaults = {
  name: '', phone: '', type: props.source ? 'product' : '', email: '',
  destination: props.destination, travelDate: '', peopleCount: 1, budget: '', content: ''
}

let stored
try {
  if (returnTarget) stored = JSON.parse(sessionStorage.getItem(storageKey))
} catch {
  // The form is usable if browser storage is unavailable.
}
const form = reactive({ ...defaults, ...stored?.fields })
const pending = ref(stored?.pending === true)
const submitting = ref(false)
const inquiryNo = ref('')
const errorMessage = ref(stored && !stored.pending ? '已恢复咨询草稿，请确认后提交。' : '')
const contentLimit = computed(() => inquiryContentLimit(props.source, props.sourceId))
let active = true

onMounted(() => {
  if (route.hash === inquiryHash) document.getElementById('inquiry')?.scrollIntoView()
})
onBeforeUnmount(() => { active = false })

function saveDraft(isPending) {
  if (!returnTarget) return
  try {
    sessionStorage.setItem(storageKey, JSON.stringify({ fields: { ...form }, pending: isPending }))
  } catch {
    // Keep the current form in memory if this tab cannot write browser storage.
  }
}

function clearDraft() {
  if (!returnTarget) return
  try {
    sessionStorage.removeItem(storageKey)
  } catch {
    // The form can still reset without browser storage.
  }
}

function reset() {
  Object.assign(form, defaults)
  errorMessage.value = ''
  inquiryNo.value = ''
  clearDraft()
}

async function submit() {
  if (submitting.value || pending.value) return
  submitting.value = true
  errorMessage.value = ''
  inquiryNo.value = ''

  try {
    let payload
    try {
      payload = createInquiryPayload(form, props.source, props.sourceId)
    } catch (error) {
      errorMessage.value = error.message
      return
    }

    let response
    try {
      response = await inquiryApi.submitInquiry(payload)
    } catch (error) {
      if (!error.response) {
        errorMessage.value = requestErrorMessage(error, '网络连接失败，请检查网络后重试')
        return
      }
      response = error.response
    }
    const result = getInquiryResult(response)

    switch (result.state) {
      case 'success':
        reset()
        inquiryNo.value = result.inquiryNo
        break
      case 'error':
        errorMessage.value = result.message
        break
      case 'unauthorized':
        saveDraft(false)
        clearAuthSession()
        if (active) {
          await router.replace({
            name: 'Login',
            query: returnTarget ? { redirect: returnTarget } : {}
          })
        }
        break
      case 'pending':
        pending.value = true
        saveDraft(true)
        break
    }
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.inquiry-form {
  scroll-margin-top: 90px;
}

.inquiry-form fieldset {
  border: 0;
  margin: 0;
  min-width: 0;
  padding: 0;
}

.inquiry-source {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 18px;
  padding: 6px 12px;
  border-radius: 6px;
  background: #eef5f0;
  border: 1px solid #d5e5db;
  color: #1b4332;
  font-size: 0.84rem;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.inquiry-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 18px;
}

.inquiry-fields label {
  display: block;
  font-size: 0.84rem;
  font-weight: 600;
  color: #334155;
}

.inquiry-fields label span {
  color: #dc2626;
  margin-left: 2px;
}

.inquiry-date {
  --date-trigger-height: 42px;
  min-width: 0;
  display: grid;
  gap: 6px;
  font-size: 0.9rem;
}

.inquiry-fields input,
.inquiry-fields select,
.inquiry-fields textarea {
  display: block;
  width: 100%;
  min-width: 0;
  margin-top: 6px;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  padding: 0 12px;
  color: #1c1b18;
  font: inherit;
  font-size: 0.9rem;
  font-weight: 400;
  background: #ffffff;
  outline: none;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.inquiry-fields input,
.inquiry-fields select {
  height: 42px;
}

.inquiry-fields select {
  appearance: none;
  -webkit-appearance: none;
  padding-right: 36px;
  cursor: pointer;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='16' height='16' viewBox='0 0 24 24' fill='none' stroke='%2364748b' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='M6 9l6 6 6-6'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 12px center;
  background-size: 16px;
}

.inquiry-fields textarea {
  padding: 11px 13px;
  line-height: 1.65;
  resize: vertical;
  min-height: 116px;
}

.inquiry-fields input:hover,
.inquiry-fields select:hover,
.inquiry-fields textarea:hover {
  border-color: #cbd5e1;
}

.inquiry-fields input:focus,
.inquiry-fields select:focus,
.inquiry-fields textarea:focus {
  border-color: #1b4332;
  box-shadow: 0 0 0 3px rgba(27, 67, 50, 0.1);
}

.inquiry-fields input:disabled,
.inquiry-fields select:disabled,
.inquiry-fields textarea:disabled {
  background-color: #f8fafc;
  color: #94a3b8;
  cursor: not-allowed;
}

.inquiry-content {
  grid-column: 1 / -1;
}

.inquiry-content small {
  display: block;
  margin-top: 6px;
  text-align: right;
  font-size: 0.78rem;
  font-weight: 400;
  color: #94a3b8;
}

.inquiry-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-top: 20px;
}

.inquiry-actions :deep(.custom-btn) {
  border-radius: 6px;
  padding-left: 22px;
  padding-right: 22px;
  height: 42px;
  font-weight: 500;
}

.inquiry-success,
.inquiry-pending,
.inquiry-error {
  margin-top: 16px;
  padding: 12px 16px;
  border-radius: 12px;
  font-size: 0.88rem;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

.inquiry-success {
  background: #ecfdf5;
  border: 1px solid #a7f3d0;
  color: #065f46;
}

.inquiry-pending {
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
}

.inquiry-error {
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
}

@media (max-width: 600px) {
  .inquiry-fields {
    grid-template-columns: 1fr;
  }
}
</style>
