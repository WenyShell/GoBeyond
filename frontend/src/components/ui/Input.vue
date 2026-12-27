<template>
  <div :class="inputWrapperClasses">
    <div v-if="prefixIcon || $slots.prefix" class="input-prefix">
      <slot name="prefix">
        <Icon v-if="prefixIcon" :name="prefixIcon" :size="iconSize" />
      </slot>
    </div>
    <input
      ref="inputRef"
      :value="modelValue"
      :type="type"
      :placeholder="placeholder"
      :disabled="disabled"
      :readonly="readonly"
      :class="inputClasses"
      @input="handleInput"
      @focus="handleFocus"
      @blur="handleBlur"
      @change="handleChange"
      @keyup.enter="handleEnter"
    />
    <div v-if="suffixIcon || $slots.suffix || clearable" class="input-suffix">
      <slot name="suffix">
        <Icon
          v-if="clearable && modelValue"
          name="close"
          :size="iconSize"
          class="clear-icon"
          @click="handleClear"
        />
        <Icon v-else-if="suffixIcon" :name="suffixIcon" :size="iconSize" />
      </slot>
    </div>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  modelValue: {
    type: [String, Number],
    default: ''
  },
  type: {
    type: String,
    default: 'text'
  },
  placeholder: {
    type: String,
    default: ''
  },
  disabled: {
    type: Boolean,
    default: false
  },
  readonly: {
    type: Boolean,
    default: false
  },
  size: {
    type: String,
    default: 'default',
    validator: (value) => ['large', 'default', 'small'].includes(value)
  },
  clearable: {
    type: Boolean,
    default: false
  },
  prefixIcon: {
    type: String,
    default: ''
  },
  suffixIcon: {
    type: String,
    default: ''
  }
})

const emit = defineEmits(['update:modelValue', 'focus', 'blur', 'change', 'enter', 'clear'])

const inputRef = ref(null)
const isFocused = ref(false)

const inputWrapperClasses = computed(() => {
  return [
    'custom-input-wrapper',
    `input-${props.size}`,
    {
      'input-focused': isFocused.value,
      'input-disabled': props.disabled,
      'input-has-prefix': props.prefixIcon || props.$slots?.prefix,
      'input-has-suffix': props.suffixIcon || props.$slots?.suffix || props.clearable
    }
  ]
})

const inputClasses = computed(() => {
  return [
    'custom-input',
    `input-${props.size}`
  ]
})

const iconSize = computed(() => {
  const sizes = {
    large: 18,
    default: 16,
    small: 14
  }
  return sizes[props.size]
})

const handleInput = (event) => {
  emit('update:modelValue', event.target.value)
}

const handleFocus = (event) => {
  isFocused.value = true
  emit('focus', event)
}

const handleBlur = (event) => {
  isFocused.value = false
  emit('blur', event)
}

const handleChange = (event) => {
  emit('change', event.target.value)
}

const handleEnter = (event) => {
  emit('enter', event)
}

const handleClear = () => {
  emit('update:modelValue', '')
  emit('clear')
  inputRef.value?.focus()
}

const focus = () => {
  inputRef.value?.focus()
}

const blur = () => {
  inputRef.value?.blur()
}

defineExpose({
  focus,
  blur
})
</script>

<style scoped>
.custom-input-wrapper {
  display: flex;
  align-items: center;
  position: relative;
  background-color: #ffffff;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
  width: 100%;
}

.custom-input-wrapper:hover {
  border-color: #b5b1a7;
}

.custom-input-wrapper.input-focused {
  border-color: #1b4332;
  box-shadow: 0 0 0 3px rgba(27, 67, 50, 0.1);
}

.custom-input-wrapper.input-disabled {
  background-color: #f5f7fa;
  cursor: not-allowed;
}

.custom-input-wrapper.input-disabled .custom-input {
  cursor: not-allowed;
  color: #c0c4cc;
}

/* Size variants */
.custom-input-wrapper.input-large {
  height: 44px;
  font-size: 15px;
}

.custom-input-wrapper.input-default {
  height: 40px;
  font-size: 14px;
}

.custom-input-wrapper.input-small {
  height: 32px;
  font-size: 12px;
}

.custom-input {
  flex: 1;
  border: none;
  background: transparent;
  outline: none;
  padding: 0 12px;
  color: #606266;
  font-size: inherit;
  font-family: inherit;
  width: 100%;
  min-width: 0;
}

.custom-input::placeholder {
  color: #a8abb2;
}

/* Prefix and Suffix */
.input-prefix,
.input-suffix {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #a8abb2;
  flex-shrink: 0;
}

.input-prefix {
  padding-left: 12px;
}

.input-suffix {
  padding-right: 12px;
}

.input-has-prefix .custom-input {
  padding-left: 8px;
}

.input-has-suffix .custom-input {
  padding-right: 8px;
}

.clear-icon {
  cursor: pointer;
  color: #c0c4cc;
  transition: color 0.2s ease;
}

.clear-icon:hover {
  color: #909399;
}
</style>