<template>
  <div class="custom-rate" @mouseleave="handleMouseLeave">
    <span
      v-for="index in max"
      :key="index"
      class="rate-item"
      :class="{
        'is-active': index <= currentValue,
        'is-hover': index <= hoverValue && hoverValue > 0
      }"
      @mousemove="handleMouseMove(index, $event)"
      @click="handleClick(index)"
    >
      <Icon
        :name="index <= currentValue ? 'star-filled' : 'star'"
        :size="size"
        :color="getStarColor(index)"
        filled
      />
    </span>
    <span v-if="showText" class="rate-text">{{ currentText }}</span>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  modelValue: {
    type: Number,
    default: 0
  },
  max: {
    type: Number,
    default: 5
  },
  disabled: {
    type: Boolean,
    default: false
  },
  allowHalf: {
    type: Boolean,
    default: false
  },
  showText: {
    type: Boolean,
    default: false
  },
  texts: {
    type: Array,
    default: () => ['极差', '失望', '一般', '满意', '惊喜']
  },
  colors: {
    type: [String, Array],
    default: () => ['#F7BA2A', '#F7BA2A', '#F7BA2A']
  },
  size: {
    type: Number,
    default: 20
  }
})

const emit = defineEmits(['update:modelValue', 'change'])

const hoverValue = ref(0)
const isHovering = ref(false)

const currentValue = computed(() => {
  return isHovering.value ? hoverValue.value : props.modelValue
})

const currentText = computed(() => {
  const index = Math.ceil(currentValue.value) - 1
  return props.texts[index] || ''
})

const getStarColor = (index) => {
  if (Array.isArray(props.colors)) {
    if (index <= Math.ceil(props.max / 3)) return props.colors[0]
    if (index <= Math.ceil(props.max * 2 / 3)) return props.colors[1]
    return props.colors[2]
  }
  return props.colors
}

const handleMouseMove = (index, event) => {
  if (props.disabled) return
  
  isHovering.value = true
  
  if (props.allowHalf) {
    const rect = event.currentTarget.getBoundingClientRect()
    const offsetX = event.clientX - rect.left
    hoverValue.value = offsetX < rect.width / 2 ? index - 0.5 : index
  } else {
    hoverValue.value = index
  }
}

const handleMouseLeave = () => {
  if (props.disabled) return
  isHovering.value = false
  hoverValue.value = 0
}

const handleClick = (index) => {
  if (props.disabled) return
  
  const value = isHovering.value ? hoverValue.value : index
  emit('update:modelValue', value)
  emit('change', value)
}
</script>

<style scoped>
.custom-rate {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.rate-item {
  cursor: pointer;
  transition: transform 0.2s ease;
  color: #c6d1de;
}

.rate-item:hover {
  transform: scale(1.1);
}

.rate-item.is-active,
.rate-item.is-hover {
  color: #f7ba2a;
}

.custom-rate.is-disabled .rate-item {
  cursor: not-allowed;
}

.rate-text {
  margin-left: 8px;
  font-size: 14px;
  color: #606266;
}
</style>