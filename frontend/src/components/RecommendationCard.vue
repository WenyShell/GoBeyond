<template>
  <article class="recommendation-card">
    <RouterLink v-if="item.id != null" class="recommendation-photo" tabindex="-1" aria-hidden="true"
      :to="path" @click="emit('select', item)">
      <img :src="item.image" alt="" loading="lazy" @error="handleImageError" />
    </RouterLink>
    <div class="recommendation-copy">
      <RecommendationReason :value="item.recommendReason" :tone="item.reasonTone" />
      <h3><RouterLink :to="path" @click="emit('select', item)">{{ item.title || item.name }}</RouterLink></h3>
      <p v-if="meta" class="recommendation-meta">{{ meta }}</p>
      <div v-if="item.price || compareScene" class="recommendation-footer">
        <span v-if="item.price" class="recommendation-price">¥{{ item.price.toLocaleString('zh-CN') }} 起</span>
        <CompareToggle v-if="compareScene" :tour="item" :scene="compareScene" />
      </div>
    </div>
  </article>
</template>

<script setup>
/** 展示推荐线路或目的地。item 是标准化卡片，targetType 决定链接，compareScene 决定对比入口，select 回传被点击条目。 */
import { computed } from 'vue'
import CompareToggle from './CompareToggle.vue'
import RecommendationReason from './RecommendationReason.vue'
import { handleImageError } from '@/utils/media'

const props = defineProps({
  item: { type: Object, required: true },
  targetType: { type: String, default: 'tour' },
  compareScene: String
})
const emit = defineEmits(['select'])
const path = computed(() => `/${props.targetType}/${props.item.id}`)
const meta = computed(() => props.targetType === 'tour' ? props.item.duration : props.item.location || props.item.bestTime)
</script>

<style>
.recommendation-card { min-width: 0; background: var(--bg-page); border: 1px solid var(--border-light); overflow: hidden; border-radius: var(--radius-md); }
.recommendation-photo { display: block; min-width: 0; background: var(--bg-subtle); overflow: hidden; }
.recommendation-photo img { width: 100%; height: 100%; object-fit: cover; }
.recommendation-copy { min-width: 0; padding: 13px 16px; }
.recommendation-copy h3 { font: 600 18px/1.45 var(--font-serif); overflow-wrap: anywhere; }
.recommendation-meta { color: var(--text-secondary); font-size: 13px; margin-top: 4px; }
.recommendation-footer { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-top: 6px; }
.recommendation-price { color: var(--brand-accent); font-variant-numeric: tabular-nums; font-weight: 600; }
</style>
