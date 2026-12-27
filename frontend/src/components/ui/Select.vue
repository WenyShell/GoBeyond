<template>
  <div :class="selectClasses" v-click-outside="handleClose">
    <div
      ref="triggerRef"
      class="select-trigger"
      @click="toggleDropdown"
    >
      <div class="select-value">
        <template v-if="multiple">
          <span
            v-for="tag in selectedTags"
            :key="tag.value"
            class="select-tag"
          >
            {{ tag.label }}
            <span class="tag-close" @click.stop="removeTag(tag.value)">×</span>
          </span>
          <span v-if="!selectedTags.length" class="placeholder">{{ placeholder }}</span>
        </template>
        <template v-else>
          <span v-if="selectedLabel" class="selected-text">{{ selectedLabel }}</span>
          <span v-else class="placeholder">{{ placeholder }}</span>
        </template>
      </div>
      <div class="select-suffix">
        <Icon
          :name="visible ? 'chevron-up' : 'chevron-down'"
          :size="16"
          :class="{ 'is-reverse': visible }"
        />
      </div>
    </div>
    
    <transition name="dropdown">
      <div v-show="visible" class="select-dropdown">
        <div v-if="filterable" class="select-filter">
          <input
            v-model="filterText"
            type="text"
            placeholder="搜索..."
            class="filter-input"
            @click.stop
          />
        </div>
        <ul class="select-options">
          <li
            v-for="option in filteredOptions"
            :key="option.value"
            :class="{
              'option-item': true,
              'is-selected': isSelected(option.value),
              'is-disabled': option.disabled
            }"
            @click="selectOption(option)"
          >
            <span class="option-label">{{ option.label }}</span>
            <Icon v-if="isSelected(option.value)" name="check" :size="14" />
          </li>
          <li v-if="filteredOptions.length === 0" class="option-empty">
            无匹配数据
          </li>
        </ul>
      </div>
    </transition>
  </div>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  modelValue: {
    type: [String, Number, Array],
    default: ''
  },
  options: {
    type: Array,
    default: () => []
  },
  placeholder: {
    type: String,
    default: '请选择'
  },
  disabled: {
    type: Boolean,
    default: false
  },
  multiple: {
    type: Boolean,
    default: false
  },
  filterable: {
    type: Boolean,
    default: false
  },
  clearable: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['update:modelValue', 'change'])

const visible = ref(false)
const filterText = ref('')
const triggerRef = ref(null)

const vClickOutside = {
  mounted(el, binding) {
    el._clickOutside = (event) => {
      if (!(el === event.target || el.contains(event.target))) {
        binding.value()
      }
    }
    document.addEventListener('click', el._clickOutside)
  },
  unmounted(el) {
    document.removeEventListener('click', el._clickOutside)
  }
}

const selectClasses = computed(() => {
  return [
    'custom-select',
    {
      'is-open': visible.value,
      'is-disabled': props.disabled,
      'is-multiple': props.multiple
    }
  ]
})

const filteredOptions = computed(() => {
  if (!filterText.value) return props.options
  return props.options.filter(opt => 
    opt.label.toLowerCase().includes(filterText.value.toLowerCase())
  )
})

const selectedLabel = computed(() => {
  if (props.multiple) return ''
  const option = props.options.find(opt => opt.value === props.modelValue)
  return option?.label || ''
})

const selectedTags = computed(() => {
  if (!props.multiple) return []
  const values = Array.isArray(props.modelValue) ? props.modelValue : []
  return values.map(val => {
    const option = props.options.find(opt => opt.value === val)
    return option || { value: val, label: val }
  })
})

const toggleDropdown = () => {
  if (props.disabled) return
  visible.value = !visible.value
}

const handleClose = () => {
  visible.value = false
  filterText.value = ''
}

const isSelected = (value) => {
  if (props.multiple) {
    return Array.isArray(props.modelValue) && props.modelValue.includes(value)
  }
  return props.modelValue === value
}

const selectOption = (option) => {
  if (option.disabled) return
  
  if (props.multiple) {
    const values = Array.isArray(props.modelValue) ? [...props.modelValue] : []
    const index = values.indexOf(option.value)
    if (index > -1) {
      values.splice(index, 1)
    } else {
      values.push(option.value)
    }
    emit('update:modelValue', values)
    emit('change', values)
  } else {
    emit('update:modelValue', option.value)
    emit('change', option.value)
    handleClose()
  }
}

const removeTag = (value) => {
  if (props.multiple) {
    const values = Array.isArray(props.modelValue) ? [...props.modelValue] : []
    const index = values.indexOf(value)
    if (index > -1) {
      values.splice(index, 1)
      emit('update:modelValue', values)
      emit('change', values)
    }
  }
}
</script>

<style scoped>
.custom-select {
  position: relative;
  display: inline-block;
  width: 100%;
}

.select-trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 12px;
  height: 40px;
  background-color: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.select-trigger:hover {
  border-color: #cbd5e1;
}

.custom-select.is-open .select-trigger {
  border-color: #0f766e;
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.12);
}

.custom-select.is-disabled .select-trigger {
  background-color: #f5f7fa;
  cursor: not-allowed;
  color: #c0c4cc;
}

.select-value {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: flex;
  align-items: center;
  gap: 6px;
}

.placeholder {
  color: #a8abb2;
}

.selected-text {
  color: #606266;
}

.select-suffix {
  display: flex;
  align-items: center;
  margin-left: 8px;
  color: #a8abb2;
}

.select-suffix .is-reverse {
  transform: rotate(180deg);
}

/* Tags in multiple mode */
.select-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  background-color: #f0f2f5;
  border-radius: 4px;
  font-size: 12px;
  color: #606266;
}

.tag-close {
  cursor: pointer;
  font-size: 14px;
  line-height: 1;
  color: #909399;
  transition: color 0.2s;
}

.tag-close:hover {
  color: #409eff;
}

/* Dropdown */
.select-dropdown {
  position: absolute;
  top: calc(100% + 4px);
  left: 0;
  right: 0;
  background-color: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.1);
  z-index: 1000;
  max-height: 274px;
  overflow-y: auto;
}

.select-filter {
  padding: 10px;
  border-bottom: 1px solid #e4e7ed;
}

.filter-input {
  width: 100%;
  padding: 8px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  outline: none;
  font-size: 14px;
}

.filter-input:focus {
  border-color: #409eff;
}

.select-options {
  list-style: none;
  margin: 0;
  padding: 6px 0;
}

.option-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  cursor: pointer;
  transition: background-color 0.2s;
  color: #606266;
}

.option-item:hover:not(.is-disabled) {
  background-color: #f5f7fa;
}

.option-item.is-selected {
  color: #0f766e;
  font-weight: 600;
}

.option-item.is-disabled {
  color: #c0c4cc;
  cursor: not-allowed;
}

.option-empty {
  padding: 20px;
  text-align: center;
  color: #909399;
  font-size: 14px;
}

/* Dropdown animation */
.dropdown-enter-active,
.dropdown-leave-active {
  transition: all 0.2s ease;
}

.dropdown-enter-from,
.dropdown-leave-to {
  opacity: 0;
  transform: translateY(-10px);
}
</style>