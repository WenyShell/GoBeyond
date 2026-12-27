<template>
  <div :class="itemClasses">
    <label
      v-if="label || $slots.label"
      class="form-item-label"
      :style="labelStyle"
    >
      <slot name="label">{{ label }}</slot>
      <span v-if="required" class="required-marker">*</span>
    </label>
    <div class="form-item-content">
      <slot />
      <transition name="fade">
        <div v-if="validateMessage" class="form-item-error">
          {{ validateMessage }}
        </div>
      </transition>
    </div>
  </div>
</template>

<script setup>
import { computed, inject, onMounted, onUnmounted, ref, watch, getCurrentInstance } from 'vue'

const props = defineProps({
  label: {
    type: String,
    default: ''
  },
  prop: {
    type: String,
    default: ''
  },
  required: {
    type: Boolean,
    default: false
  },
  rules: {
    type: [Object, Array],
    default: null
  },
  error: {
    type: String,
    default: ''
  }
})

const form = inject('form', null)
const instance = getCurrentInstance()

const validateMessage = ref('')
const validateState = ref('')

const itemClasses = computed(() => {
  return [
    'form-item',
    {
      'is-required': isRequired.value,
      'is-error': validateState.value === 'error',
      'is-success': validateState.value === 'success'
    }
  ]
})

const labelStyle = computed(() => {
  if (!form) return {}
  const width = form.labelWidth?.value
  return width ? { width } : {}
})

const fieldValue = computed(() => {
  if (!form || !props.prop) return undefined
  const model = form.model?.value || {}
  return model[props.prop]
})

const itemRules = computed(() => {
  const rules = props.rules || (form?.rules?.value?.[props.prop] || [])
  return Array.isArray(rules) ? rules : [rules]
})

const isRequired = computed(() => {
  return props.required || itemRules.value.some(rule => rule.required)
})

const getFilteredRule = (trigger) => {
  return itemRules.value.filter(rule => {
    if (!rule.trigger || trigger === '') return true
    return rule.trigger === trigger
  })
}

const validate = (trigger, callback) => {
  const rules = getFilteredRule(trigger)
  
  if (rules.length === 0) {
    callback && callback(true)
    return Promise.resolve()
  }
  
  validateState.value = 'validating'
  
  for (const rule of rules) {
    if (rule.required && (fieldValue.value === undefined || fieldValue.value === '' || fieldValue.value === null)) {
      const message = rule.message || `${props.label || props.prop}是必填项`
      validateState.value = 'error'
      validateMessage.value = message
      callback && callback(false)
      return Promise.reject(new Error(message))
    }
    
    if (rule.validator && typeof rule.validator === 'function') {
      const result = rule.validator(rule, fieldValue.value, (error) => {
        if (error) {
          validateState.value = 'error'
          validateMessage.value = error.message
        }
      })
      
      if (result === false) {
        const message = rule.message || '验证失败'
        validateState.value = 'error'
        validateMessage.value = message
        callback && callback(false)
        return Promise.reject(new Error(message))
      }
    }
    
    if (rule.min !== undefined && fieldValue.value !== undefined) {
      const len = typeof fieldValue.value === 'string' ? fieldValue.value.length : fieldValue.value
      if (len < rule.min) {
        const message = rule.message || `${props.label || props.prop}不能少于${rule.min}个字符`
        validateState.value = 'error'
        validateMessage.value = message
        callback && callback(false)
        return Promise.reject(new Error(message))
      }
    }
    
    if (rule.max !== undefined && fieldValue.value !== undefined) {
      const len = typeof fieldValue.value === 'string' ? fieldValue.value.length : fieldValue.value
      if (len > rule.max) {
        const message = rule.message || `${props.label || props.prop}不能超过${rule.max}个字符`
        validateState.value = 'error'
        validateMessage.value = message
        callback && callback(false)
        return Promise.reject(new Error(message))
      }
    }
    
    if (rule.pattern && fieldValue.value !== undefined && fieldValue.value !== '') {
      if (!rule.pattern.test(fieldValue.value)) {
        const message = rule.message || `${props.label || props.prop}格式不正确`
        validateState.value = 'error'
        validateMessage.value = message
        callback && callback(false)
        return Promise.reject(new Error(message))
      }
    }
  }
  
  validateState.value = 'success'
  validateMessage.value = ''
  callback && callback(true)
  return Promise.resolve()
}

const resetField = () => {
  validateState.value = ''
  validateMessage.value = ''
  if (form && props.prop) {
    const model = form.model.value
    if (model && props.prop in model) {
      model[props.prop] = undefined
    }
  }
}

const clearValidate = () => {
  validateState.value = ''
  validateMessage.value = ''
}

watch(() => props.error, (val) => {
  validateMessage.value = val
  validateState.value = val ? 'error' : ''
}, { immediate: true })

watch(fieldValue, () => {
  if (validateState.value === 'error') {
    validate('change')
  }
})

onMounted(() => {
  if (form && props.prop) {
    form.addField({
      prop: props.prop,
      validate,
      resetField,
      clearValidate
    })
  }
})

onUnmounted(() => {
  if (form && props.prop) {
    form.removeField({
      prop: props.prop,
      validate,
      resetField,
      clearValidate
    })
  }
})

defineExpose({
  validate,
  resetField,
  clearValidate,
  prop: props.prop
})
</script>

<style scoped>
.form-item {
  display: flex;
  align-items: flex-start;
  margin-bottom: 20px;
}

.form-label-top .form-item {
  flex-direction: column;
}

.form-item-label {
  flex-shrink: 0;
  padding-right: 12px;
  color: #606266;
  font-size: 14px;
  line-height: 40px;
}

.form-label-top .form-item-label {
  line-height: 1.5;
  padding-right: 0;
}

.required-marker {
  color: #f56c6c;
  margin-left: 4px;
}

.form-item-content {
  flex: 1;
  position: relative;
}

.form-item-error {
  color: #f56c6c;
  font-size: 12px;
  margin-top: 4px;
  line-height: 1.2;
}

.form-item.is-error :deep(.custom-input-wrapper) {
  border-color: #f56c6c;
}

.form-item.is-error :deep(.custom-input-wrapper:focus-within) {
  box-shadow: 0 0 0 3px rgba(245, 108, 108, 0.1);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.3s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>