<template>
  <component
    :is="tag"
    :class="colClasses"
    :style="colStyle"
  >
    <slot />
  </component>
</template>

<script setup>
import { computed, inject } from 'vue'

const props = defineProps({
  span: {
    type: Number,
    default: 24
  },
  offset: {
    type: Number,
    default: 0
  },
  push: {
    type: Number,
    default: 0
  },
  pull: {
    type: Number,
    default: 0
  },
  xs: {
    type: [Number, Object],
    default: null
  },
  sm: {
    type: [Number, Object],
    default: null
  },
  md: {
    type: [Number, Object],
    default: null
  },
  lg: {
    type: [Number, Object],
    default: null
  },
  xl: {
    type: [Number, Object],
    default: null
  },
  tag: {
    type: String,
    default: 'div'
  }
})

const gutter = inject('gutter', 0)

const colClasses = computed(() => {
  const classes = ['custom-col']
  
  // Base span and offset
  if (props.span || props.span === 0) {
    classes.push(`col-${props.span}`)
  }
  if (props.offset) {
    classes.push(`offset-${props.offset}`)
  }
  if (props.push) {
    classes.push(`push-${props.push}`)
  }
  if (props.pull) {
    classes.push(`pull-${props.pull}`)
  }
  
  // Responsive breakpoints
  const breakpoints = ['xs', 'sm', 'md', 'lg', 'xl']
  breakpoints.forEach(bp => {
    const value = props[bp]
    if (value !== null) {
      if (typeof value === 'number') {
        classes.push(`${bp}-col-${value}`)
      } else if (typeof value === 'object') {
        if (value.span) classes.push(`${bp}-col-${value.span}`)
        if (value.offset) classes.push(`${bp}-offset-${value.offset}`)
        if (value.push) classes.push(`${bp}-push-${value.push}`)
        if (value.pull) classes.push(`${bp}-pull-${value.pull}`)
      }
    }
  })
  
  return classes
})

const colStyle = computed(() => {
  const style = {}
  if (gutter) {
    style.paddingLeft = `${gutter / 2}px`
    style.paddingRight = `${gutter / 2}px`
  }
  return style
})
</script>

<style scoped>
.custom-col {
  box-sizing: border-box;
  flex: 0 0 auto;
}

/* Generate column classes */
.col-0 { display: none; }
.col-1 { flex: 0 0 4.16667%; max-width: 4.16667%; }
.col-2 { flex: 0 0 8.33333%; max-width: 8.33333%; }
.col-3 { flex: 0 0 12.5%; max-width: 12.5%; }
.col-4 { flex: 0 0 16.66667%; max-width: 16.66667%; }
.col-5 { flex: 0 0 20.83333%; max-width: 20.83333%; }
.col-6 { flex: 0 0 25%; max-width: 25%; }
.col-7 { flex: 0 0 29.16667%; max-width: 29.16667%; }
.col-8 { flex: 0 0 33.33333%; max-width: 33.33333%; }
.col-9 { flex: 0 0 37.5%; max-width: 37.5%; }
.col-10 { flex: 0 0 41.66667%; max-width: 41.66667%; }
.col-11 { flex: 0 0 45.83333%; max-width: 45.83333%; }
.col-12 { flex: 0 0 50%; max-width: 50%; }
.col-13 { flex: 0 0 54.16667%; max-width: 54.16667%; }
.col-14 { flex: 0 0 58.33333%; max-width: 58.33333%; }
.col-15 { flex: 0 0 62.5%; max-width: 62.5%; }
.col-16 { flex: 0 0 66.66667%; max-width: 66.66667%; }
.col-17 { flex: 0 0 70.83333%; max-width: 70.83333%; }
.col-18 { flex: 0 0 75%; max-width: 75%; }
.col-19 { flex: 0 0 79.16667%; max-width: 79.16667%; }
.col-20 { flex: 0 0 83.33333%; max-width: 83.33333%; }
.col-21 { flex: 0 0 87.5%; max-width: 87.5%; }
.col-22 { flex: 0 0 91.66667%; max-width: 91.66667%; }
.col-23 { flex: 0 0 95.83333%; max-width: 95.83333%; }
.col-24 { flex: 0 0 100%; max-width: 100%; }

/* Offset classes */
.offset-1 { margin-left: 4.16667%; }
.offset-2 { margin-left: 8.33333%; }
.offset-3 { margin-left: 12.5%; }
.offset-4 { margin-left: 16.66667%; }
.offset-5 { margin-left: 20.83333%; }
.offset-6 { margin-left: 25%; }
.offset-7 { margin-left: 29.16667%; }
.offset-8 { margin-left: 33.33333%; }
.offset-9 { margin-left: 37.5%; }
.offset-10 { margin-left: 41.66667%; }
.offset-11 { margin-left: 45.83333%; }
.offset-12 { margin-left: 50%; }
.offset-13 { margin-left: 54.16667%; }
.offset-14 { margin-left: 58.33333%; }
.offset-15 { margin-left: 62.5%; }
.offset-16 { margin-left: 66.66667%; }
.offset-17 { margin-left: 70.83333%; }
.offset-18 { margin-left: 75%; }
.offset-19 { margin-left: 79.16667%; }
.offset-20 { margin-left: 83.33333%; }
.offset-21 { margin-left: 87.5%; }
.offset-22 { margin-left: 91.66667%; }
.offset-23 { margin-left: 95.83333%; }

/* Responsive breakpoints - xs (mobile) */
@media (max-width: 767px) {
  .xs-col-0 { display: none; }
  .xs-col-1 { flex: 0 0 4.16667%; max-width: 4.16667%; }
  .xs-col-2 { flex: 0 0 8.33333%; max-width: 8.33333%; }
  .xs-col-3 { flex: 0 0 12.5%; max-width: 12.5%; }
  .xs-col-4 { flex: 0 0 16.66667%; max-width: 16.66667%; }
  .xs-col-5 { flex: 0 0 20.83333%; max-width: 20.83333%; }
  .xs-col-6 { flex: 0 0 25%; max-width: 25%; }
  .xs-col-7 { flex: 0 0 29.16667%; max-width: 29.16667%; }
  .xs-col-8 { flex: 0 0 33.33333%; max-width: 33.33333%; }
  .xs-col-9 { flex: 0 0 37.5%; max-width: 37.5%; }
  .xs-col-10 { flex: 0 0 41.66667%; max-width: 41.66667%; }
  .xs-col-11 { flex: 0 0 45.83333%; max-width: 45.83333%; }
  .xs-col-12 { flex: 0 0 50%; max-width: 50%; }
  .xs-col-13 { flex: 0 0 54.16667%; max-width: 54.16667%; }
  .xs-col-14 { flex: 0 0 58.33333%; max-width: 58.33333%; }
  .xs-col-15 { flex: 0 0 62.5%; max-width: 62.5%; }
  .xs-col-16 { flex: 0 0 66.66667%; max-width: 66.66667%; }
  .xs-col-17 { flex: 0 0 70.83333%; max-width: 70.83333%; }
  .xs-col-18 { flex: 0 0 75%; max-width: 75%; }
  .xs-col-19 { flex: 0 0 79.16667%; max-width: 79.16667%; }
  .xs-col-20 { flex: 0 0 83.33333%; max-width: 83.33333%; }
  .xs-col-21 { flex: 0 0 87.5%; max-width: 87.5%; }
  .xs-col-22 { flex: 0 0 91.66667%; max-width: 91.66667%; }
  .xs-col-23 { flex: 0 0 95.83333%; max-width: 95.83333%; }
  .xs-col-24 { flex: 0 0 100%; max-width: 100%; }
}

/* Responsive breakpoints - sm (tablet) */
@media (min-width: 768px) {
  .sm-col-0 { display: none; }
  .sm-col-1 { flex: 0 0 4.16667%; max-width: 4.16667%; }
  .sm-col-2 { flex: 0 0 8.33333%; max-width: 8.33333%; }
  .sm-col-3 { flex: 0 0 12.5%; max-width: 12.5%; }
  .sm-col-4 { flex: 0 0 16.66667%; max-width: 16.66667%; }
  .sm-col-5 { flex: 0 0 20.83333%; max-width: 20.83333%; }
  .sm-col-6 { flex: 0 0 25%; max-width: 25%; }
  .sm-col-7 { flex: 0 0 29.16667%; max-width: 29.16667%; }
  .sm-col-8 { flex: 0 0 33.33333%; max-width: 33.33333%; }
  .sm-col-9 { flex: 0 0 37.5%; max-width: 37.5%; }
  .sm-col-10 { flex: 0 0 41.66667%; max-width: 41.66667%; }
  .sm-col-11 { flex: 0 0 45.83333%; max-width: 45.83333%; }
  .sm-col-12 { flex: 0 0 50%; max-width: 50%; }
  .sm-col-13 { flex: 0 0 54.16667%; max-width: 54.16667%; }
  .sm-col-14 { flex: 0 0 58.33333%; max-width: 58.33333%; }
  .sm-col-15 { flex: 0 0 62.5%; max-width: 62.5%; }
  .sm-col-16 { flex: 0 0 66.66667%; max-width: 66.66667%; }
  .sm-col-17 { flex: 0 0 70.83333%; max-width: 70.83333%; }
  .sm-col-18 { flex: 0 0 75%; max-width: 75%; }
  .sm-col-19 { flex: 0 0 79.16667%; max-width: 79.16667%; }
  .sm-col-20 { flex: 0 0 83.33333%; max-width: 83.33333%; }
  .sm-col-21 { flex: 0 0 87.5%; max-width: 87.5%; }
  .sm-col-22 { flex: 0 0 91.66667%; max-width: 91.66667%; }
  .sm-col-23 { flex: 0 0 95.83333%; max-width: 95.83333%; }
  .sm-col-24 { flex: 0 0 100%; max-width: 100%; }
}

/* Responsive breakpoints - md (desktop) */
@media (min-width: 992px) {
  .md-col-0 { display: none; }
  .md-col-1 { flex: 0 0 4.16667%; max-width: 4.16667%; }
  .md-col-2 { flex: 0 0 8.33333%; max-width: 8.33333%; }
  .md-col-3 { flex: 0 0 12.5%; max-width: 12.5%; }
  .md-col-4 { flex: 0 0 16.66667%; max-width: 16.66667%; }
  .md-col-5 { flex: 0 0 20.83333%; max-width: 20.83333%; }
  .md-col-6 { flex: 0 0 25%; max-width: 25%; }
  .md-col-7 { flex: 0 0 29.16667%; max-width: 29.16667%; }
  .md-col-8 { flex: 0 0 33.33333%; max-width: 33.33333%; }
  .md-col-9 { flex: 0 0 37.5%; max-width: 37.5%; }
  .md-col-10 { flex: 0 0 41.66667%; max-width: 41.66667%; }
  .md-col-11 { flex: 0 0 45.83333%; max-width: 45.83333%; }
  .md-col-12 { flex: 0 0 50%; max-width: 50%; }
  .md-col-13 { flex: 0 0 54.16667%; max-width: 54.16667%; }
  .md-col-14 { flex: 0 0 58.33333%; max-width: 58.33333%; }
  .md-col-15 { flex: 0 0 62.5%; max-width: 62.5%; }
  .md-col-16 { flex: 0 0 66.66667%; max-width: 66.66667%; }
  .md-col-17 { flex: 0 0 70.83333%; max-width: 70.83333%; }
  .md-col-18 { flex: 0 0 75%; max-width: 75%; }
  .md-col-19 { flex: 0 0 79.16667%; max-width: 79.16667%; }
  .md-col-20 { flex: 0 0 83.33333%; max-width: 83.33333%; }
  .md-col-21 { flex: 0 0 87.5%; max-width: 87.5%; }
  .md-col-22 { flex: 0 0 91.66667%; max-width: 91.66667%; }
  .md-col-23 { flex: 0 0 95.83333%; max-width: 95.83333%; }
  .md-col-24 { flex: 0 0 100%; max-width: 100%; }
}

/* Responsive breakpoints - lg (large desktop) */
@media (min-width: 1200px) {
  .lg-col-0 { display: none; }
  .lg-col-1 { flex: 0 0 4.16667%; max-width: 4.16667%; }
  .lg-col-2 { flex: 0 0 8.33333%; max-width: 8.33333%; }
  .lg-col-3 { flex: 0 0 12.5%; max-width: 12.5%; }
  .lg-col-4 { flex: 0 0 16.66667%; max-width: 16.66667%; }
  .lg-col-5 { flex: 0 0 20.83333%; max-width: 20.83333%; }
  .lg-col-6 { flex: 0 0 25%; max-width: 25%; }
  .lg-col-7 { flex: 0 0 29.16667%; max-width: 29.16667%; }
  .lg-col-8 { flex: 0 0 33.33333%; max-width: 33.33333%; }
  .lg-col-9 { flex: 0 0 37.5%; max-width: 37.5%; }
  .lg-col-10 { flex: 0 0 41.66667%; max-width: 41.66667%; }
  .lg-col-11 { flex: 0 0 45.83333%; max-width: 45.83333%; }
  .lg-col-12 { flex: 0 0 50%; max-width: 50%; }
  .lg-col-13 { flex: 0 0 54.16667%; max-width: 54.16667%; }
  .lg-col-14 { flex: 0 0 58.33333%; max-width: 58.33333%; }
  .lg-col-15 { flex: 0 0 62.5%; max-width: 62.5%; }
  .lg-col-16 { flex: 0 0 66.66667%; max-width: 66.66667%; }
  .lg-col-17 { flex: 0 0 70.83333%; max-width: 70.83333%; }
  .lg-col-18 { flex: 0 0 75%; max-width: 75%; }
  .lg-col-19 { flex: 0 0 79.16667%; max-width: 79.16667%; }
  .lg-col-20 { flex: 0 0 83.33333%; max-width: 83.33333%; }
  .lg-col-21 { flex: 0 0 87.5%; max-width: 87.5%; }
  .lg-col-22 { flex: 0 0 91.66667%; max-width: 91.66667%; }
  .lg-col-23 { flex: 0 0 95.83333%; max-width: 95.83333%; }
  .lg-col-24 { flex: 0 0 100%; max-width: 100%; }
}

/* Responsive breakpoints - xl (extra large) */
@media (min-width: 1920px) {
  .xl-col-0 { display: none; }
  .xl-col-1 { flex: 0 0 4.16667%; max-width: 4.16667%; }
  .xl-col-2 { flex: 0 0 8.33333%; max-width: 8.33333%; }
  .xl-col-3 { flex: 0 0 12.5%; max-width: 12.5%; }
  .xl-col-4 { flex: 0 0 16.66667%; max-width: 16.66667%; }
  .xl-col-5 { flex: 0 0 20.83333%; max-width: 20.83333%; }
  .xl-col-6 { flex: 0 0 25%; max-width: 25%; }
  .xl-col-7 { flex: 0 0 29.16667%; max-width: 29.16667%; }
  .xl-col-8 { flex: 0 0 33.33333%; max-width: 33.33333%; }
  .xl-col-9 { flex: 0 0 37.5%; max-width: 37.5%; }
  .xl-col-10 { flex: 0 0 41.66667%; max-width: 41.66667%; }
  .xl-col-11 { flex: 0 0 45.83333%; max-width: 45.83333%; }
  .xl-col-12 { flex: 0 0 50%; max-width: 50%; }
  .xl-col-13 { flex: 0 0 54.16667%; max-width: 54.16667%; }
  .xl-col-14 { flex: 0 0 58.33333%; max-width: 58.33333%; }
  .xl-col-15 { flex: 0 0 62.5%; max-width: 62.5%; }
  .xl-col-16 { flex: 0 0 66.66667%; max-width: 66.66667%; }
  .xl-col-17 { flex: 0 0 70.83333%; max-width: 70.83333%; }
  .xl-col-18 { flex: 0 0 75%; max-width: 75%; }
  .xl-col-19 { flex: 0 0 79.16667%; max-width: 79.16667%; }
  .xl-col-20 { flex: 0 0 83.33333%; max-width: 83.33333%; }
  .xl-col-21 { flex: 0 0 87.5%; max-width: 87.5%; }
  .xl-col-22 { flex: 0 0 91.66667%; max-width: 91.66667%; }
  .xl-col-23 { flex: 0 0 95.83333%; max-width: 95.83333%; }
  .xl-col-24 { flex: 0 0 100%; max-width: 100%; }
}
</style>