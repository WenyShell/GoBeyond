<template>
  <section v-if="items.length || loading || failed" class="similar-inspiration" :aria-busy="loading">
    <h2>{{ isTour ? '相似灵感' : '气质相近的目的地' }}</h2>
    <div v-if="loading" class="inspiration-grid" aria-hidden="true">
      <div v-for="slot in 3" :key="slot" class="inspiration-skeleton"></div>
    </div>
    <div v-else-if="items.length" class="inspiration-grid">
      <RecommendationCard v-for="item in items" :key="item.id" :item="item"
        :target-type="targetType" :compare-scene="isTour ? scene : undefined" @select="reportClick" />
    </div>
    <p v-else-if="failed">暂时没能加载。<button type="button" class="travel-text-action" @click="load">重试</button></p>
  </section>
</template>

<script setup>
/** 在详情主体下展示相似灵感。id 是当前目标，targetType 决定请求类型，无组件事件。 */
import { computed, onUnmounted, ref, watch } from 'vue'
import RecommendationCard from './RecommendationCard.vue'
import { getSimilarDestinations, getSimilarTours, reportRecommendationEvent } from '@/api'
import { normalizeDestination, normalizeTour } from '@/utils/normalize'
import { normalizeRecommendations } from '@/utils/recommendations'

const props = defineProps({
  id: { type: [String, Number], required: true },
  targetType: { type: String, required: true }
})
const isTour = computed(() => props.targetType === 'tour')
const scene = computed(() => isTour.value ? 'tour_detail' : 'destination_detail')
const items = ref([])
const loading = ref(false)
const failed = ref(false)
let sequence = 0

async function load() {
  const token = ++sequence
  const id = props.id
  const tour = isTour.value
  loading.value = true
  failed.value = false
  items.value = []
  try {
    const data = await (tour ? getSimilarTours(id) : getSimilarDestinations(id))
    if (token !== sequence) return
    items.value = normalizeRecommendations(data, tour ? normalizeTour : normalizeDestination).items
      .filter(item => String(item.id) !== String(id)).slice(0, 3)
  } catch (error) {
    if (token !== sequence) return
    // 旧部署缺端点时整段收起，已有服务的短暂错误可原地重试。
    failed.value = ![401, 403, 404, 405].includes(Number(error.response?.status ?? error.code))
  } finally {
    if (token === sequence) loading.value = false
  }
}

function reportClick(item) {
  void reportRecommendationEvent({
    targetType: props.targetType, targetId: item.id, actionType: 'click_rec',
    sourceScene: scene.value, metadata: { sourceId: props.id }
  })
}

watch(() => [props.id, props.targetType], load, { immediate: true })
onUnmounted(() => { sequence++ })
</script>

<style scoped>
.similar-inspiration { width: calc(100% - 40px); max-width: 1220px; margin: 0 auto; padding: 56px 0; border-top: 1px solid var(--border-light); }
.similar-inspiration h2 { font-size: clamp(23px, 3vw, 32px); margin-bottom: 18px; }
.similar-inspiration p { color: var(--text-secondary); }
.inspiration-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 20px; }
.inspiration-grid :deep(.recommendation-photo), .inspiration-skeleton { aspect-ratio: 4 / 3; }
.inspiration-skeleton { background: var(--bg-subtle); border-radius: var(--radius-md); }
@media (max-width: 820px) { .inspiration-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 520px) { .inspiration-grid { grid-template-columns: 1fr; } }
</style>
