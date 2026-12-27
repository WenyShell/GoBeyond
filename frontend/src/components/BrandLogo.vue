<template>
  <span :class="['brand-logo', `theme-${theme}`, `size-${size}`]">
    <svg
      class="brand-mark"
      viewBox="0 0 44 44"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
    >
      <rect
        x="2"
        y="2"
        width="40"
        height="40"
        rx="8"
        :fill="theme === 'dark' ? 'rgba(255,255,255,0.12)' : '#1b4332'"
        :stroke="theme === 'dark' ? 'rgba(255,255,255,0.3)' : 'none'"
        stroke-width="1.2"
      />
      <circle cx="30" cy="14" r="3.4" fill="#c87d32" />
      <path
        d="M9.5 29.5L18.4 17C19 16.2 20.1 16.2 20.7 17L25.4 23.4L28.5 19.6C29.1 18.9 30.2 18.9 30.8 19.6L34.8 24.8"
        stroke="#faf9f6"
        stroke-width="2.2"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
      <path
        d="M10.5 33.2C15 31.2 19.8 31.2 24.4 33.2C28 34.8 31.4 34.2 34.2 32.4"
        stroke="#b7d4c4"
        stroke-width="1.8"
        stroke-linecap="round"
      />
    </svg>
    <span v-if="!iconOnly" class="brand-wordmark">
      <span class="brand-en">GoBeyond</span>
      <span class="brand-cn">去远方</span>
    </span>
  </span>
</template>

<script setup>
defineProps({
  theme: {
    type: String,
    default: 'light',
    validator: (v) => ['light', 'dark'].includes(v)
  },
  size: {
    type: String,
    default: 'md',
    validator: (v) => ['sm', 'md', 'lg'].includes(v)
  },
  iconOnly: {
    type: Boolean,
    default: false
  }
})
</script>

<style scoped>
.brand-logo {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  user-select: none;
  vertical-align: middle;
}

.brand-mark {
  flex-shrink: 0;
  display: block;
}

.brand-wordmark {
  display: inline-flex;
  flex-direction: column;
  line-height: 1.1;
  text-align: left;
}

.brand-en {
  font-family: var(--font-serif);
  font-weight: 700;
  letter-spacing: -0.01em;
}

.brand-cn {
  font-weight: 500;
  letter-spacing: 0.2em;
  margin-top: 2px;
}

.size-sm .brand-mark { width: 30px; height: 30px; }
.size-sm .brand-en { font-size: 0.98rem; }
.size-sm .brand-cn { font-size: 0.64rem; }

.size-md .brand-mark { width: 36px; height: 36px; }
.size-md .brand-en { font-size: 1.12rem; }
.size-md .brand-cn { font-size: 0.7rem; }

.size-lg .brand-mark { width: 42px; height: 42px; }
.size-lg .brand-en { font-size: 1.38rem; }
.size-lg .brand-cn { font-size: 0.78rem; }

.theme-light .brand-en { color: #1c1b18; }
.theme-light .brand-cn { color: #1b4332; }

.theme-dark .brand-en { color: #faf9f6; }
.theme-dark .brand-cn { color: #d8e5dc; }
</style>
