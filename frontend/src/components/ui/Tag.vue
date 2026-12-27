<template>
  <span
    :class="tagClasses"
    :style="tagStyle"
  >
    <slot />
    <span
      v-if="closable"
      class="tag-close"
      @click.stop="handleClose"
    >
      ×
    </span>
  </span>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  type: {
    type: String,
    default: '',
    validator: (value) => ['', 'success', 'info', 'warning', 'danger'].includes(value)
  },
  closable: {
    type: Boolean,
    default: false
  },
  hit: {
    type: Boolean,
    default: false
  },
  disableTransitions: {
    type: Boolean,
    default: false
  },
  color: {
    type: String,
    default: ''
  },
  size: {
    type: String,
    default: 'default',
    validator: (value) => ['large', 'default', 'small'].includes(value)
  },
  effect: {
    type: String,
    default: 'light',
    validator: (value) => ['dark', 'light', 'plain'].includes(value)
  }
})

const emit = defineEmits(['close', 'click'])

const tagClasses = computed(() => {
  return [
    'custom-tag',
    props.type ? `tag-${props.type}` : '',
    `tag-${props.effect}`,
    `tag-size-${props.size}`,
    {
      'tag-hit': props.hit,
      'is-closable': props.closable
    }
  ]
})

const tagStyle = computed(() => {
  const style = {}
  if (props.color) {
    if (props.effect === 'dark') {
      style.backgroundColor = props.color
      style.borderColor = props.color
      style.color = '#fff'
    } else if (props.effect === 'plain') {
      style.borderColor = props.color
      style.color = props.color
    } else {
      style.backgroundColor = props.color + '20'
      style.borderColor = props.color
      style.color = props.color
    }
  }
  return style
})

const handleClose = (event) => {
  emit('close', event)
}

const handleClick = (event) => {
  emit('click', event)
}
</script>

<style scoped>
.custom-tag {
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 0 12px;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  border-width: 1px;
  border-style: solid;
  border-radius: 4px;
  white-space: nowrap;
  transition: all 0.2s ease;
  cursor: default;
}

/* Size variants */
.tag-size-large {
  height: 40px;
  padding: 0 16px;
  font-size: 14px;
}

.tag-size-small {
  height: 24px;
  padding: 0 8px;
  font-size: 12px;
}

/* Light effect (default) */
.tag-light {
  background-color: #f4f4f5;
  border-color: #e9e9eb;
  color: #909399;
}

.tag-light.tag-success {
  background-color: #f0f9eb;
  border-color: #e1f3d8;
  color: #67c23a;
}

.tag-light.tag-info {
  background-color: #f4f4f5;
  border-color: #e9e9eb;
  color: #909399;
}

.tag-light.tag-warning {
  background-color: #fdf6ec;
  border-color: #faecd8;
  color: #e6a23c;
}

.tag-light.tag-danger {
  background-color: #fef0f0;
  border-color: #fde2e2;
  color: #f56c6c;
}

/* Dark effect */
.tag-dark {
  background-color: #909399;
  border-color: #909399;
  color: #fff;
}

.tag-dark.tag-success {
  background-color: #67c23a;
  border-color: #67c23a;
}

.tag-dark.tag-info {
  background-color: #909399;
  border-color: #909399;
}

.tag-dark.tag-warning {
  background-color: #e6a23c;
  border-color: #e6a23c;
}

.tag-dark.tag-danger {
  background-color: #f56c6c;
  border-color: #f56c6c;
}

/* Plain effect */
.tag-plain {
  background-color: #fff;
  border-color: #d3d4d6;
  color: #909399;
}

.tag-plain.tag-success {
  background-color: #fff;
  border-color: #b3e19d;
  color: #67c23a;
}

.tag-plain.tag-info {
  background-color: #fff;
  border-color: #c8c9cc;
  color: #909399;
}

.tag-plain.tag-warning {
  background-color: #fff;
  border-color: #f3d19e;
  color: #e6a23c;
}

.tag-plain.tag-danger {
  background-color: #fff;
  border-color: #fab6b6;
  color: #f56c6c;
}

/* Hit border */
.tag-hit {
  border-width: 2px;
}

/* Close button */
.tag-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-left: 6px;
  width: 14px;
  height: 14px;
  font-size: 14px;
  line-height: 1;
  cursor: pointer;
  border-radius: 50%;
  transition: all 0.2s ease;
}

.tag-close:hover {
  background-color: rgba(0, 0, 0, 0.1);
}

.tag-dark .tag-close:hover {
  background-color: rgba(255, 255, 255, 0.2);
}
</style>