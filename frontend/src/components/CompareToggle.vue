<template>
  <button type="button" :class="['compare-toggle', variant, { selected }]"
    :aria-label="label" :title="variant === 'icon' ? label : undefined"
    :aria-pressed="selected" @click.stop="toggle">
    <span v-if="variant === 'icon'" class="compare-glyph" aria-hidden="true"></span>
    <template v-else>{{ label }}</template>
  </button>
</template>

<script setup>
/** 从线路卡或详情切换对比。tour 是线路快照，scene 用于上报来源，variant 控制外观，无组件事件。 */
import { computed } from 'vue'
import { reportRecommendationEvent } from '@/api'
import { isCompared, toggleCompare } from '@/utils/compare'
import { Message } from '@/utils/message'

const props = defineProps({
  tour: { type: Object, required: true },
  scene: { type: String, required: true },
  variant: { type: String, default: 'text' }
})

const selected = computed(() => isCompared(props.tour.id))
const label = computed(() => selected.value ? '移出对比' : props.variant === 'compact' ? '对比' : '加入对比')

function toggle() {
  const result = toggleCompare(props.tour)
  if (result === 'limit') Message.info('最多同时对比 3 条线路，先去掉一条再加吧')
  if (result === 'added') {
    void reportRecommendationEvent({
      targetType: 'tour', targetId: props.tour.id, actionType: 'compare', sourceScene: props.scene
    })
  }
}
</script>

<style scoped>
.compare-toggle { color: var(--brand-primary); font: inherit; background: transparent; cursor: pointer; white-space: nowrap; }
.compare-toggle.text, .compare-toggle.compact { display: inline-flex; align-items: center; border: 0; text-decoration: underline; text-underline-offset: 3px; font-size: 12px; padding: 3px 0; }
.compare-toggle.pill { display: inline-flex; align-items: center; justify-content: center; min-height: 44px; min-width: 44px; border-radius: var(--radius-pill); border: 1px solid rgb(255 255 255 / 55%); color: white; background: rgb(28 27 24 / 25%); backdrop-filter: blur(8px); padding: 8px 14px; }
.compare-toggle.icon { display: grid; place-items: center; width: 44px; height: 44px; border-radius: 50%; border: 1px solid rgb(255 255 255 / 44%); color: white; background: rgb(28 27 24 / 33%); backdrop-filter: blur(8px); }
@media (max-width: 768px) {
  .compare-toggle.text, .compare-toggle.compact { min-height: 44px; min-width: 44px; justify-content: center; padding: 8px 0; }
}
.compare-toggle.icon.selected, .compare-toggle.pill.selected { color: white; background: var(--brand-primary); }
.compare-toggle.text.selected, .compare-toggle.compact.selected { color: var(--text-secondary); }
.compare-glyph { width: 15px; height: 14px; border: 1px solid currentColor; border-radius: 2px; display: flex; justify-content: center; }
.compare-glyph::before { content: ''; border-left: 1px solid currentColor; }
</style>
