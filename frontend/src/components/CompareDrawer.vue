<template>
  <Teleport to="body">
    <Transition name="compare-drawer">
      <div v-if="compareDrawerOpen" class="compare-overlay" @click.self="close">
        <section class="compare-panel" role="dialog" aria-modal="true" aria-labelledby="compare-title"
          @keydown.tab="keepDialogFocus" @keydown.esc.stop="close">
          <header class="compare-head">
            <h2 id="compare-title">线路对比</h2>
            <div class="compare-controls">
              <label v-if="compareTours.length > 1" class="difference"><input v-model="differentOnly" type="checkbox" /> 仅看差异项</label>
              <button ref="closeButton" type="button" class="compare-close" aria-label="关闭对比" @click="close">×</button>
            </div>
          </header>
          <div class="compare-scroll" tabindex="0" aria-label="线路对比表">
            <table>
              <thead>
                <tr>
                  <th scope="col">项目</th>
                  <th v-for="tour in selected" :key="tour.id" scope="col">
                    <div class="column-card">
                      <img :src="tour.image" alt="" @error="handleImageError" />
                      <button type="button" class="column-remove" :aria-label="'移除' + tour.title"
                        @click="removeColumn(tour.id)">×</button>
                      <h3>{{ tour.title }}</h3>
                      <p v-if="tour.price != null && tour.price !== ''">¥{{ Number(tour.price).toLocaleString('zh-CN') }} 起</p>
                      <nav :aria-label="tour.title">
                        <RouterLink class="travel-text-action" :to="'/tour/' + tour.id" @click="close">查看</RouterLink>
                        <RouterLink class="travel-text-action" :to="'/tour/' + tour.id + '#booking'" @click="close">预订</RouterLink>
                      </nav>
                    </div>
                  </th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="row in rows" :key="row.key">
                  <th scope="row">{{ row.label }}</th>
                  <td v-for="(value, index) in row.values" :key="selected[index].id" :class="{ best: row.best[index] }">{{ value || '—' }}</td>
                </tr>
                <tr v-if="!rows.length"><td :colspan="selected.length + 1">目前没有可显示的差异项。</td></tr>
              </tbody>
            </table>
          </div>
          <footer class="compare-footer">
            <p v-if="busy" role="status">正在补全行程详情…</p>
            <p v-else-if="hasFailure" role="status">部分行程详情暂时无法加载。<button type="button" class="travel-text-action" @click="loadDetails(true)">重试</button></p>
            <button type="button" class="travel-text-action" @click="askAssistant">拿不定主意？让旅行助理帮你按同行人权衡</button>
          </footer>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
/** 展开对比表、按需补全线路并把所选线路交给旅行助理。无 Props 或 Emits，订阅应用级对比状态。 */
import { computed, nextTick, onUnmounted, reactive, ref, watch } from 'vue'
import { tourApi } from '@/api'
import { buildCompareRows, compareDrawerOpen, comparePrompt, compareTours, removeCompared, setCompareDrawer } from '@/utils/compare'
import { handleImageError, resolveImageUrl } from '@/utils/media'
import { keepDialogFocus } from '@/utils/dialogFocus'

const differentOnly = ref(false)
const closeButton = ref(null)
const requests = reactive(new Map())
const failures = reactive(new Set())
const details = reactive(new Map())
let returnFocus

const selected = computed(() => compareTours.value.map(tour => {
  const detail = details.get(String(tour.id))
  if (!detail) return tour
  return {
    ...tour,
    ...detail,
    price: detail.price ?? detail.adultPrice ?? tour.price,
    image: resolveImageUrl(detail.image || detail.coverImage || detail.cover_image || tour.image),
    title: detail.title || detail.name || tour.title
  }
}))
const rows = computed(() => buildCompareRows(selected.value, differentOnly.value))
const hasFailure = computed(() => compareTours.value.some(tour => failures.has(String(tour.id))))
const busy = computed(() => compareTours.value.some(tour => requests.has(String(tour.id))))

function cancelPending() {
  for (const controller of requests.values()) controller.abort()
  requests.clear()
}

function loadDetails(retry = false) {
  if (!compareDrawerOpen.value) return
  const ids = new Set(compareTours.value.map(tour => String(tour.id)))
  for (const [id, controller] of requests) {
    if (ids.has(id)) continue
    controller.abort()
    requests.delete(id)
  }
  for (const id of details.keys()) if (!ids.has(id)) details.delete(id)
  for (const id of failures) if (!ids.has(id) || retry) failures.delete(id)
  for (const id of ids) {
    if (details.has(id) || requests.has(id) || failures.has(id)) continue
    const controller = new AbortController()
    requests.set(id, controller)
    // 每列独立更新。关闭或移除后取消请求，并核对同 ID 是否已发起新请求。
    void tourApi.getTourDetail(id, { silent: true, signal: controller.signal })
      .then(data => {
        if (requests.get(id) !== controller) return
        if (!data || typeof data !== 'object' || data.id == null) throw new TypeError('未取得线路详情')
        details.set(id, data)
      })
      .catch(() => { if (requests.get(id) === controller) failures.add(id) })
      .finally(() => { if (requests.get(id) === controller) requests.delete(id) })
  }
}

function close() {
  setCompareDrawer(false)
}

function removeColumn(id) {
  removeCompared(id)
  if (compareDrawerOpen.value) closeButton.value?.focus()
}

function askAssistant() {
  const prompt = comparePrompt(selected.value)
  returnFocus = null
  close()
  window.dispatchEvent(new CustomEvent('open-ai-assistant', { detail: { prompt } }))
}

watch(compareDrawerOpen, async open => {
  if (open) {
    returnFocus = document.activeElement
    differentOnly.value = false
    loadDetails(true)
    await nextTick()
    closeButton.value?.focus()
  } else {
    cancelPending()
    returnFocus?.focus()
  }
})
watch(compareTours, () => loadDetails())
onUnmounted(() => {
  cancelPending()
  setCompareDrawer(false)
})
</script>

<style scoped>
.compare-overlay { position: fixed; inset: 0; z-index: var(--z-compare-drawer, 2400); background: rgb(28 27 24 / 42%); display: flex; align-items: flex-end; justify-content: center; }
.compare-panel { background: var(--bg-page); width: min(100%, 1120px); height: min(84vh, 760px); height: min(84dvh, 760px); border-radius: 14px 14px 0 0; display: flex; flex-direction: column; overflow: hidden; }
.compare-head, .compare-footer { padding: 13px 24px; }
.compare-head, .compare-controls { display: flex; align-items: center; justify-content: space-between; gap: 14px; }
.compare-head { border-bottom: 1px solid var(--border-light); }
.compare-head h2 { font-size: 24px; }
.compare-close { background: transparent; border: 0; color: var(--text-regular); font-size: 24px; cursor: pointer; padding: 0 6px; }
.difference { color: var(--text-regular); display: flex; align-items: center; gap: 5px; cursor: pointer; }
.difference input { accent-color: var(--brand-primary); }
.compare-scroll { flex: 1; overflow: auto; overscroll-behavior: contain; }
table { border-spacing: 0; width: 100%; text-align: left; }
th, td { padding: 11px 16px; border-bottom: 1px solid var(--border-light); vertical-align: top; min-width: 145px; }
thead th { position: sticky; top: 0; z-index: 1; background: var(--bg-page); }
th:first-child { min-width: 100px; width: 13%; }
tbody th { font-weight: 500; background: var(--bg-subtle); }
td.best { background: var(--brand-accent-soft); color: var(--brand-accent); font-weight: 600; }
.column-card { position: relative; }
.column-card img { width: 86px; height: 56px; border-radius: 4px; object-fit: cover; }
.column-card h3 { font: 600 15px/1.4 var(--font-serif); margin-top: 5px; }
.column-card p { color: var(--brand-accent); font-size: 13px; }
.column-card nav { display: flex; gap: 12px; font-size: 12px; font-weight: 400; margin-top: 4px; }
.column-remove { position: absolute; top: 0; right: 0; border: 0; background: transparent; color: var(--text-regular); cursor: pointer; padding: 2px 6px; }
.compare-footer { border-top: 1px solid var(--border-light); padding-bottom: max(13px, env(safe-area-inset-bottom)); }
.compare-footer p { color: var(--text-secondary); font-size: 12px; }
.compare-drawer-enter-active, .compare-drawer-leave-active { transition: opacity .24s ease; }
.compare-drawer-enter-active .compare-panel, .compare-drawer-leave-active .compare-panel { transition: transform .24s var(--ease-out); }
.compare-drawer-enter-from, .compare-drawer-leave-to { opacity: 0; }
.compare-drawer-enter-from .compare-panel, .compare-drawer-leave-to .compare-panel { transform: translateY(100%); }
@media (max-width: 680px) {
  .compare-head, .compare-footer { padding-inline: 14px; }
  th, td { padding: 8px 10px; min-width: 125px; }
  th:first-child { min-width: 76px; position: sticky; left: 0; z-index: 1; }
  thead th:first-child { z-index: 2; }
}
@media (prefers-reduced-motion: reduce) {
  .compare-drawer-enter-active, .compare-drawer-leave-active, .compare-drawer-enter-active .compare-panel, .compare-drawer-leave-active .compare-panel { transition: none; }
}
</style>
