<template>
  <div :class="rowClasses" :style="rowStyle">
    <slot />
  </div>
</template>

<script setup>
import { computed, provide } from 'vue'

const props = defineProps({
  gutter: {
    type: Number,
    default: 0
  },
  justify: {
    type: String,
    default: 'start',
    validator: (value) => ['start', 'end', 'center', 'space-around', 'space-between', 'space-evenly'].includes(value)
  },
  align: {
    type: String,
    default: 'top',
    validator: (value) => ['top', 'middle', 'bottom'].includes(value)
  },
  tag: {
    type: String,
    default: 'div'
  }
})

provide('gutter', props.gutter)

const rowClasses = computed(() => {
  return [
    'custom-row',
    `justify-${props.justify}`,
    `align-${props.align}`
  ]
})

const rowStyle = computed(() => {
  const style = {}
  if (props.gutter) {
    style.marginLeft = `-${props.gutter / 2}px`
    style.marginRight = `-${props.gutter / 2}px`
  }
  return style
})
</script>

<style scoped>
.custom-row {
  display: flex;
  flex-wrap: wrap;
  position: relative;
  box-sizing: border-box;
}

/* Justify variants */
.justify-start {
  justify-content: flex-start;
}

.justify-end {
  justify-content: flex-end;
}

.justify-center {
  justify-content: center;
}

.justify-space-around {
  justify-content: space-around;
}

.justify-space-between {
  justify-content: space-between;
}

.justify-space-evenly {
  justify-content: space-evenly;
}

/* Align variants */
.align-top {
  align-items: flex-start;
}

.align-middle {
  align-items: center;
}

.align-bottom {
  align-items: flex-end;
}
</style>