<template>
  <p v-if="reason.text" :class="['recommendation-reason', { accent: reason.tone === 'accent', quiet }]" :title="reason.text">
    {{ reason.text }}
  </p>
</template>

<script setup>
/** 显示单行推荐理由。value 接收文本或理由对象，tone 补充颜色，quiet 用于助理卡片。无事件。 */
import { computed } from 'vue'
import { recommendationReason } from '@/utils/recommendations'

const props = defineProps({ value: [String, Object], tone: String, quiet: Boolean })
const reason = computed(() => recommendationReason(props.value, props.tone))
</script>

<style scoped>
.recommendation-reason {
  position: relative;
  color: var(--brand-primary);
  font-size: 12.5px;
  line-height: 1.4;
  padding-left: 9px;
  margin: 2px 0 7px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.recommendation-reason::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  width: 2px;
  height: 12px;
  transform: translateY(-50%);
  background: currentColor;
  border-radius: 1px;
}
.recommendation-reason.accent { color: var(--brand-accent); }
.recommendation-reason.quiet { color: var(--text-secondary); padding: 0; line-height: 1.4; margin: 2px 0 3px; }
.recommendation-reason.quiet::before { display: none; }
</style>
