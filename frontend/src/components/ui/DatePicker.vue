<template>
  <div class="date-picker">
    <button
      :id="id"
      ref="trigger"
      type="button"
      class="date-trigger"
      :class="{ 'is-empty': !modelValue }"
      :disabled="disabled"
      :aria-label="ariaLabel ? [ariaLabel, required ? '必填' : '', modelValue || placeholder].filter(Boolean).join('，') : undefined"
      :aria-expanded="opened"
      :aria-controls="opened ? panelId : undefined"
      :aria-invalid="showError || undefined"
      :aria-describedby="showError ? errorId : undefined"
      aria-haspopup="dialog"
      @click="toggle"
    >
      <span>{{ modelValue || placeholder }}</span>
      <Icon name="calendar" :size="17" aria-hidden="true" />
    </button>
    <input
      ref="validationInput"
      class="date-validation"
      type="text"
      tabindex="-1"
      aria-hidden="true"
      :value="modelValue"
      :required="required"
      :disabled="disabled"
      @invalid.prevent="reportInvalid"
    />
    <small v-if="showError" :id="errorId" class="date-error">{{ validationMessage }}</small>
    <Teleport to="body">
      <div
        v-if="opened"
        :id="panelId"
        ref="panel"
        class="date-panel"
        :style="position"
        role="dialog"
        aria-label="选择日期"
        @keydown.tab="handleTab"
      >
        <div class="date-panel-header">
          <button type="button" class="date-month-nav" aria-label="上个月" :disabled="!canGoBack" @click="changeMonth(-1)">‹</button>
          <span aria-live="polite">{{ month.getFullYear() }}年 {{ month.getMonth() + 1 }}月</span>
          <button type="button" class="date-month-nav" aria-label="下个月" :disabled="!canGoForward" @click="changeMonth(1)">›</button>
        </div>
        <div class="date-calendar">
          <span v-for="weekday in weekdays" :key="weekday" class="date-weekday" aria-hidden="true">{{ weekday }}</span>
          <template v-for="(date, index) in dates" :key="index">
            <button
              v-if="date"
              type="button"
              class="date-day"
              :class="{ 'is-selected': date === modelValue }"
              :data-date="date"
              :disabled="!isSelectableDate(date, min)"
              :tabindex="date === activeDate ? 0 : -1"
              :aria-label="date"
              :aria-pressed="date === modelValue"
              :aria-current="date === today ? 'date' : undefined"
              @focus="activeDate = date"
              @keydown="moveDay"
              @click="choose(date)"
            >{{ Number(date.slice(-2)) }}</button>
            <span v-else aria-hidden="true"></span>
          </template>
        </div>
        <div class="date-actions">
          <button type="button" class="date-clear" @click="choose('')">清除</button>
          <button type="button" :disabled="!isSelectableDate(today, min)" @click="choose(today)">今天</button>
          <button type="button" :disabled="!isSelectableDate(nextWeek, min)" @click="choose(nextWeek)">下周</button>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, useId, watch, watchEffect } from 'vue'
import Icon from './Icon.vue'
import {
  addCalendarDays,
  firstOfMonth,
  formatCalendarDate,
  isSelectableDate,
  monthCells,
  parseCalendarDate
} from '@/utils/calendarDate'

const props = defineProps({
  modelValue: { type: String, default: '' },
  min: { type: String, default: '' },
  placeholder: { type: String, default: '选择日期' },
  required: Boolean,
  disabled: Boolean,
  id: String,
  ariaLabel: String
})
const emit = defineEmits(['update:modelValue'])

const uid = useId()
const panelId = `date-panel-${uid}`
const errorId = `date-error-${uid}`
const weekdays = ['日', '一', '二', '三', '四', '五', '六']
const dayOffsets = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }
const trigger = ref(null)
const panel = ref(null)
const validationInput = ref(null)
const opened = ref(false)
const invalidAttempt = ref(false)
const now = shallowRef(new Date())
const month = shallowRef(firstOfMonth(now.value))
const activeDate = ref('')
const position = ref({})

const today = computed(() => formatCalendarDate(now.value))
const nextWeek = computed(() => formatCalendarDate(addCalendarDays(now.value, 7)))
const dates = computed(() => monthCells(month.value))
const minimum = computed(() => parseCalendarDate(props.min))
const canGoBack = computed(() => {
  const previous = firstOfMonth(month.value, -1)
  return previous.getFullYear() >= 1 && (!minimum.value || previous >= firstOfMonth(minimum.value))
})
const canGoForward = computed(() => firstOfMonth(month.value, 1).getFullYear() <= 9999)
const validationMessage = computed(() => {
  if (!props.modelValue) return props.required ? '请选择日期。' : ''
  if (!parseCalendarDate(props.modelValue)) return '请选择有效日期。'
  return isSelectableDate(props.modelValue, props.min) ? '' : `请选择 ${props.min} 或之后的日期。`
})
const showError = computed(() => invalidAttempt.value && Boolean(validationMessage.value))

watchEffect(() => validationInput.value?.setCustomValidity(validationMessage.value))

function reportInvalid() {
  invalidAttempt.value = true
  trigger.value?.focus()
}

function placePanel() {
  if (!trigger.value || !panel.value) return
  const rect = trigger.value.getBoundingClientRect()
  const viewport = document.documentElement
  const margin = 8
  const gap = 6
  const height = panel.value.scrollHeight + 2
  const width = panel.value.offsetWidth
  const below = viewport.clientHeight - rect.bottom - gap - margin
  const above = rect.top - gap - margin
  const openAbove = below < height && above > below
  position.value = {
    left: `${Math.max(margin, Math.min(rect.left, viewport.clientWidth - width - margin))}px`,
    top: openAbove ? 'auto' : `${Math.max(margin, rect.bottom + gap)}px`,
    bottom: openAbove ? `${Math.max(margin, viewport.clientHeight - rect.top + gap)}px` : 'auto',
    maxHeight: `${Math.max(0, openAbove ? above : below)}px`
  }
}

function focusDay() {
  const day = panel.value?.querySelector(`[data-date="${activeDate.value}"]`)
  const target = day || panel.value?.querySelector('button:enabled')
  target?.focus({ preventScroll: true })
}

async function toggle() {
  if (opened.value) {
    close()
    return
  }
  if (trigger.value?.matches(':disabled')) return
  now.value = new Date()
  let date = isSelectableDate(props.modelValue, props.min) ? props.modelValue : today.value
  if (!isSelectableDate(date, props.min)) date = props.min
  activeDate.value = date
  month.value = firstOfMonth(parseCalendarDate(date))
  position.value = {}
  opened.value = true
  addListeners()
  await nextTick()
  placePanel()
  focusDay()
}

async function changeMonth(offset) {
  month.value = firstOfMonth(month.value, offset)
  activeDate.value = dates.value.find(date => isSelectableDate(date, props.min)) || ''
  await nextTick()
  placePanel()
  if (panel.value?.contains(document.activeElement) && document.activeElement.disabled) focusDay()
}

async function moveDay(event) {
  const offset = dayOffsets[event.key]
  if (!offset) return
  event.preventDefault()
  const date = addCalendarDays(parseCalendarDate(activeDate.value), offset)
  const value = formatCalendarDate(date)
  if (!isSelectableDate(value, props.min)) return
  activeDate.value = value
  month.value = firstOfMonth(date)
  await nextTick()
  placePanel()
  focusDay()
}

function close(restoreFocus = false) {
  opened.value = false
  removeListeners()
  if (restoreFocus) trigger.value?.focus({ preventScroll: true })
}

function choose(date) {
  if (trigger.value?.matches(':disabled') || (date && !isSelectableDate(date, props.min))) return
  emit('update:modelValue', date)
  invalidAttempt.value = false
  close(true)
}

function handleTab(event) {
  const buttons = [...panel.value.querySelectorAll('button:enabled:not([tabindex="-1"])')]
  if (event.target === (event.shiftKey ? buttons[0] : buttons[buttons.length - 1])) {
    event.preventDefault()
    close(true)
  }
}

function handleOutside(event) {
  if (!trigger.value?.contains(event.target) && !panel.value?.contains(event.target)) close()
}

function handleEscape(event) {
  if (event.key !== 'Escape') return
  event.preventDefault()
  event.stopPropagation()
  close(true)
}

function addListeners() {
  document.addEventListener('pointerdown', handleOutside, true)
  document.addEventListener('focusin', handleOutside)
  document.addEventListener('keydown', handleEscape, true)
  window.addEventListener('resize', placePanel)
  window.addEventListener('scroll', placePanel, true)
}

function removeListeners() {
  document.removeEventListener('pointerdown', handleOutside, true)
  document.removeEventListener('focusin', handleOutside)
  document.removeEventListener('keydown', handleEscape, true)
  window.removeEventListener('resize', placePanel)
  window.removeEventListener('scroll', placePanel, true)
}

watch(() => props.disabled, disabled => { if (disabled && opened.value) close() })
onBeforeUnmount(removeListeners)
</script>

<style scoped>
.date-picker {
  position: relative;
  min-width: 0;
}

.date-trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-height: var(--date-trigger-height, 40px);
  padding: 6px 10px;
  border: 1px solid #e6e2d8;
  border-radius: 6px;
  background: #fff;
  color: #1b4332;
  text-align: left;
  font: inherit;
  font-weight: 400;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
}

.date-trigger.is-empty { color: #706958; }
.date-trigger svg { flex-shrink: 0; color: #2d6a4f; }
.date-trigger:hover:not(:disabled),
.date-trigger[aria-expanded="true"] { border-color: #2d6a4f; }
.date-trigger:disabled { color: #746f62; background: #faf9f6; cursor: not-allowed; }
.date-trigger[aria-invalid="true"] { border-color: #ab4837; }
.date-error { display: block; margin-top: 4px; color: #ab4837; }

.date-validation {
  position: absolute;
  width: 1px;
  height: 1px;
  margin: 0;
  padding: 0;
  clip-path: inset(50%);
  pointer-events: none;
}

.date-panel {
  position: fixed;
  z-index: 10010;
  box-sizing: border-box;
  width: min(18rem, calc(100vw - 24px));
  overflow: auto;
  padding: 10px 12px;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 8px 24px rgba(27, 67, 50, 0.13);
  color: #1b4332;
  font-size: 0.875rem;
  overscroll-behavior: contain;
}

.date-panel-header,
.date-actions {
  display: flex;
  align-items: center;
}

.date-panel-header {
  justify-content: space-between;
  padding-bottom: 8px;
  border-bottom: 1px solid #e6e2d8;
  font-weight: 600;
}

.date-panel button {
  border: 0;
  background: transparent;
  color: inherit;
  font: inherit;
  cursor: pointer;
}

.date-panel button:hover:enabled { background: #faf9f6; }
.date-panel button:disabled { color: #9b978c; cursor: not-allowed; }
.date-panel button:focus-visible,
.date-trigger:focus-visible { outline: 2px solid #b86b35; outline-offset: 1px; }

.date-panel .date-month-nav {
  width: 34px;
  height: 32px;
  border-radius: 6px;
  font-size: 1.5rem;
  line-height: 1;
}

.date-calendar {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  justify-items: center;
  row-gap: 2px;
  padding: 6px 0;
}

.date-weekday { line-height: 26px; font-size: 0.75rem; color: #706958; }

.date-panel .date-day {
  width: min(32px, 100%);
  height: 32px;
  border-radius: 50%;
  font-variant-numeric: tabular-nums;
}

.date-day[aria-current="date"] {
  box-shadow: inset 0 0 0 1px #b86b35;
  color: #9d5021;
}

.date-panel .date-day.is-selected:enabled {
  background: #1b4332;
  color: #fff;
}

.date-actions {
  gap: 4px;
  border-top: 1px solid #e6e2d8;
  padding-top: 6px;
}

.date-actions button { padding: 5px 9px; border-radius: 5px; }
.date-actions .date-clear { margin-right: auto; color: #706958; }
</style>
