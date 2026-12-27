<template>
  <div :class="cardClasses" :style="cardStyle">
    <div v-if="$slots.header || header" class="card-header">
      <slot name="header">
        <span class="card-title">{{ header }}</span>
      </slot>
    </div>
    <div class="card-body" :style="bodyStyle">
      <slot />
    </div>
    <div v-if="$slots.footer" class="card-footer">
      <slot name="footer" />
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  header: {
    type: String,
    default: ''
  },
  shadow: {
    type: String,
    default: 'always',
    validator: (value) => ['always', 'hover', 'never'].includes(value)
  },
  bodyStyle: {
    type: Object,
    default: () => ({})
  },
  bodyClass: {
    type: String,
    default: ''
  },
  hoverable: {
    type: Boolean,
    default: false
  },
  bordered: {
    type: Boolean,
    default: true
  },
  padding: {
    type: String,
    default: '20px'
  }
})

const cardClasses = computed(() => {
  return [
    'custom-card',
    `shadow-${props.shadow}`,
    {
      'card-hoverable': props.hoverable,
      'card-bordered': props.bordered
    }
  ]
})

const cardStyle = computed(() => {
  return {
    padding: props.padding
  }
})
</script>

<style scoped>
.custom-card {
  background-color: #fff;
  border-radius: 8px;
  overflow: hidden;
  transition: all 0.3s ease;
  position: relative;
}

.card-bordered {
  border: 1px solid #e4e7ed;
}

/* Shadow variants */
.shadow-always {
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.08);
}

.shadow-hover {
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.05);
}

.shadow-hover:hover {
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.12);
}

.shadow-never {
  box-shadow: none;
}

/* Hover effect */
.card-hoverable {
  cursor: pointer;
}

.card-hoverable:hover {
  transform: translateY(-4px);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.15);
}

/* Header */
.card-header {
  padding: 16px 20px;
  border-bottom: 1px solid #e4e7ed;
  font-weight: 600;
  color: #303133;
  font-size: 16px;
}

.card-title {
  display: block;
}

/* Body */
.card-body {
  padding: 20px;
  color: #606266;
  line-height: 1.6;
}

.custom-card > .card-body {
  padding: 0;
}

/* Footer */
.card-footer {
  padding: 12px 20px;
  border-top: 1px solid #e4e7ed;
  background-color: #fafafa;
}
</style>