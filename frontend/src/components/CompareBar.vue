<template>
  <aside v-if="compareTours.length" :class="['compare-bar', { collapsed }]" aria-label="已选对比线路">
    <button type="button" class="bar-fold" :aria-expanded="!collapsed"
      :aria-label="collapsed ? '展开对比栏' : '折叠对比栏'" @click="collapsed = !collapsed">
      <span aria-hidden="true">{{ collapsed ? '⌃' : '⌄' }}</span>
      <span v-if="collapsed">线路对比 ({{ compareTours.length }})</span>
    </button>
    <template v-if="!collapsed">
      <div class="compare-slots">
        <div v-for="slot in compareLimit" :key="slot" class="compare-slot">
          <template v-if="compareTours[slot - 1]">
            <img :src="compareTours[slot - 1].image" alt="" @error="handleImageError" />
            <button type="button" class="remove-slot" :aria-label="'移除' + compareTours[slot - 1].title"
              :title="compareTours[slot - 1].title" @click="removeCompared(compareTours[slot - 1].id)">×</button>
          </template>
        </div>
      </div>
      <button type="button" class="clear-slots" aria-label="清空对比" title="清空对比" @click="clearCompare">
        <span class="clear-label">清空</span><span class="clear-icon" aria-hidden="true">×</span>
      </button>
      <button type="button" class="start-compare" @click="setCompareDrawer(true)">开始对比 ({{ compareTours.length }})</button>
    </template>
  </aside>
</template>

<script setup>
/** 显示全站已选线路、移除入口与开始对比按钮。无 Props 或 Emits，使用应用级对比状态。 */
import { ref, watch } from 'vue'
import { clearCompare, compareLimit, compareTours, removeCompared, setCompareDrawer } from '@/utils/compare'
import { handleImageError } from '@/utils/media'

const collapsed = ref(false)
watch(() => compareTours.value.length, length => {
  if (!length) collapsed.value = false
})
</script>

<style scoped>
.compare-bar {
  position: fixed;
  z-index: var(--z-compare-bar, 950);
  left: 50%;
  bottom: 24px;
  transform: translateX(-50%);
  width: calc(100vw - 360px);
  max-width: 680px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 12px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-pill);
  background: var(--bg-page);
  box-shadow: var(--shadow-lg);
}
.compare-bar.collapsed { width: max-content; }
.compare-bar button { font: inherit; cursor: pointer; white-space: nowrap; }
.bar-fold, .clear-slots { display: flex; align-items: center; gap: 6px; padding: 4px 6px; color: var(--brand-primary); border: 0; background: transparent; }
.bar-fold > span:first-child { font-size: 19px; line-height: 1; }
.compare-slots { display: flex; flex: 1; gap: 8px; }
.compare-slot { position: relative; width: 48px; height: 38px; border: 1px solid var(--border-light); border-radius: 5px; background: var(--bg-subtle); }
.compare-slot img { width: 100%; height: 100%; object-fit: cover; border-radius: 4px; }
.compare-slot .remove-slot { position: absolute; top: -4px; right: -4px; width: 17px; height: 17px; display: grid; place-items: center; line-height: 1; border: 1px solid var(--border-light); border-radius: 50%; background: var(--bg-page); color: var(--brand-primary); }
.start-compare { border: 0; border-radius: var(--radius-pill); background: var(--brand-primary); color: white; padding: 6px 13px; }
.clear-icon { display: none; }
@media (max-width: 680px) {
  .compare-bar { left: 16px; right: 148px; bottom: 18px; height: 44px; width: auto; transform: none; padding: 5px 7px; gap: 5px; }
  .compare-bar:not(.collapsed) { display: grid; grid-template-columns: 17px minmax(0, 1fr) 15px max-content; }
  .compare-slots { display: grid; grid-template-columns: repeat(3, minmax(0, 24px)); gap: 4px; min-width: 0; }
  .compare-slot { width: auto; height: 23px; }
  .compare-slot .remove-slot { top: -5px; right: -3px; width: 14px; height: 14px; font-size: 12px; }
  .compare-bar .start-compare { padding: 5px 7px; font-size: 12px; }
  .bar-fold, .clear-slots { padding: 2px; justify-content: center; }
  .clear-label { display: none; }
  .clear-icon { display: inline; }
}
@media (max-width: 370px) {
  .compare-bar { padding: 4px; gap: 2px; }
  .compare-slots { gap: 3px; }
  .compare-slot { height: 18px; }
  .compare-bar .start-compare { font-size: 11px; padding: 5px 4px; }
}
</style>
