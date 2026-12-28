<template>
  <button
    :class="buttonClasses"
    :disabled="disabled || loading"
    :type="nativeType"
    @click="handleClick"
  >
    <span v-if="loading" class="btn-loading">
      <Icon name="loading" :size="iconSize" spin />
    </span>
    <span v-if="icon && !loading" class="btn-icon">
      <Icon :name="icon" :size="iconSize" />
    </span>
    <span v-if="$slots.default" class="btn-content">
      <slot />
    </span>
  </button>
</template>

<script setup>
import { computed } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  type: {
    type: String,
    default: 'default',
    validator: (value) => ['default', 'primary', 'success', 'warning', 'danger', 'text'].includes(value)
  },
  size: {
    type: String,
    default: 'default',
    validator: (value) => ['large', 'default', 'small'].includes(value)
  },
  disabled: {
    type: Boolean,
    default: false
  },
  loading: {
    type: Boolean,
    default: false
  },
  icon: {
    type: String,
    default: ''
  },
  nativeType: {
    type: String,
    default: 'button'
  },
  round: {
    type: Boolean,
    default: false
  },
  circle: {
    type: Boolean,
    default: false
  },
  plain: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['click'])

const buttonClasses = computed(() => {
  return [
    'custom-btn',
    `btn-${props.type}`,
    `btn-${props.size}`,
    {
      'btn-round': props.round,
      'btn-circle': props.circle,
      'btn-plain': props.plain,
      'btn-disabled': props.disabled || props.loading,
      'btn-loading': props.loading
    }
  ]
})

const iconSize = computed(() => {
  const sizes = {
    large: 20,
    default: 16,
    small: 14
  }
  return sizes[props.size]
})

const handleClick = (event) => {
  if (!props.disabled && !props.loading) {
    emit('click', event)
  }
}
</script>

<style scoped>
.custom-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-weight: 500;
  border: 1px solid transparent;
  border-radius: 6px;
  cursor: pointer;
  transition: background-color 0.2s ease, border-color 0.2s ease, color 0.2s ease;
  outline: none;
  white-space: nowrap;
  user-select: none;
  font-family: inherit;
}

.custom-btn:focus {
  outline: 2px solid rgba(27, 67, 50, 0.24);
  outline-offset: 2px;
}

/* Size variants */
.btn-large {
  padding: 12px 24px;
  font-size: 16px;
  height: 48px;
}

.btn-default {
  padding: 10px 20px;
  font-size: 14px;
  height: 40px;
}

.btn-small {
  padding: 6px 12px;
  font-size: 12px;
  height: 32px;
}

@media (max-width: 768px) {
  .custom-btn.btn-small,
  .custom-btn.btn-default {
    min-height: 44px;
    min-width: 44px;
    height: auto;
  }
}

/* Type variants */
.btn-default {
  background-color: #ffffff;
  border-color: #d8d3c8;
  color: #4a4842;
}

.btn-default:hover:not(.btn-disabled) {
  color: #1b4332;
  border-color: #1b4332;
  background-color: #eef5f0;
}

.btn-primary {
  background-color: #1b4332;
  border-color: #1b4332;
  color: #faf9f6;
}

.btn-primary:hover:not(.btn-disabled) {
  background-color: #2d6a4f;
  border-color: #2d6a4f;
}

.btn-success {
  background: linear-gradient(135deg, #67c23a 0%, #85ce61 100%);
  border-color: #67c23a;
  color: #fff;
}

.btn-success:hover:not(.btn-disabled) {
  background: linear-gradient(135deg, #85ce61 0%, #67c23a 100%);
  border-color: #85ce61;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(103, 194, 58, 0.4);
}

.btn-warning {
  background: linear-gradient(135deg, #e6a23c 0%, #ebb563 100%);
  border-color: #e6a23c;
  color: #fff;
}

.btn-warning:hover:not(.btn-disabled) {
  background: linear-gradient(135deg, #ebb563 0%, #e6a23c 100%);
  border-color: #ebb563;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(230, 162, 60, 0.4);
}

.btn-danger {
  background: linear-gradient(135deg, #f56c6c 0%, #f78989 100%);
  border-color: #f56c6c;
  color: #fff;
}

.btn-danger:hover:not(.btn-disabled) {
  background: linear-gradient(135deg, #f78989 0%, #f56c6c 100%);
  border-color: #f78989;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(245, 108, 108, 0.4);
}

.btn-text {
  background: transparent;
  border-color: transparent;
  color: #409eff;
  padding-left: 0;
  padding-right: 0;
}

.btn-text:hover:not(.btn-disabled) {
  color: #66b1ff;
  text-decoration: underline;
}

/* Plain variants */
.btn-plain.btn-primary {
  background: transparent;
  color: #409eff;
}

.btn-plain.btn-primary:hover:not(.btn-disabled) {
  background: #ecf5ff;
}

.btn-plain.btn-success {
  background: transparent;
  color: #67c23a;
}

.btn-plain.btn-success:hover:not(.btn-disabled) {
  background: #f0f9eb;
}

.btn-plain.btn-warning {
  background: transparent;
  color: #e6a23c;
}

.btn-plain.btn-warning:hover:not(.btn-disabled) {
  background: #fdf6ec;
}

.btn-plain.btn-danger {
  background: transparent;
  color: #f56c6c;
}

.btn-plain.btn-danger:hover:not(.btn-disabled) {
  background: #fef0f0;
}

/* Shape variants */
.btn-round {
  border-radius: 20px;
}

.btn-circle {
  border-radius: 50%;
  padding: 0;
  width: 40px;
}

.btn-circle.btn-large {
  width: 48px;
}

.btn-circle.btn-small {
  width: 32px;
}

/* Disabled state */
.btn-disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

/* Loading state */
.btn-loading {
  pointer-events: none;
}

.btn-loading .btn-content {
  opacity: 0.7;
}

.btn-icon,
.btn-loading {
  display: inline-flex;
  align-items: center;
}

.btn-content {
  display: inline-flex;
  align-items: center;
}
</style>