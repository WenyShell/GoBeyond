<template>
  <div class="tours-page">
    <!-- 杂志感页头（暖白底 + 左对齐衬线标题 + 细线分隔） -->
    <section class="editorial-header">
      <div class="container">
        <h1 class="editorial-title">精选线路</h1>
        <p class="editorial-lead">按目的地、天数、预算或主题筛选当前在售线路，点击卡片可查看每日行程与报价。</p>
      </div>
    </section>

    <!-- 多维筛选栏 -->
    <section class="filter-bar-wrap">
      <div class="container">
        <div class="filter-card">
          <form class="filter-primary-row" @submit.prevent="applySearch">
            <div class="filter-search">
              <Icon name="search" :size="18" color="#64748b" />
              <input
                v-model="filters.q"
                type="search"
                placeholder="搜索线路名称、目的地或玩法关键词..."
                aria-label="搜索旅游线路"
              />
            </div>
            <div class="filter-select-wrap">
              <select v-model="filters.destinationId" aria-label="选择目的地" @change="onFilterChange">
                <option value="">全部目的地</option>
                <option v-for="dest in destinationOptions" :key="dest.id" :value="String(dest.id)">
                  {{ dest.name }}
                </option>
              </select>
            </div>
            <div class="filter-select-wrap">
              <select v-model="daysPreset" aria-label="选择天数" @change="onDaysPresetChange">
                <option value="">全部天数</option>
                <option value="1-3">1-3 天短途</option>
                <option value="4-6">4-6 天经典</option>
                <option value="7+">7 天及以上深度</option>
              </select>
            </div>
            <div class="filter-select-wrap">
              <select v-model="filters.sort" aria-label="排序方式" @change="onFilterChange">
                <option value="default">综合推荐</option>
                <option value="match">合你口味</option>
                <option value="price_asc">价格从低到高</option>
                <option value="price_desc">价格从高到低</option>
                <option value="rating">评分最高</option>
                <option value="sales">销量最高</option>
              </select>
            </div>
            <Button type="primary" native-type="submit">搜索</Button>
            <Button v-if="hasActiveFilters" @click="resetFilters">重置</Button>
          </form>

          <!-- 价格区间 & 主题标签 -->
          <div class="filter-secondary-row">
            <div class="filter-group match-actions">
              <button type="button" class="travel-text-action" :aria-pressed="filters.sort === 'match'" @click="sortByPreferences">按偏好排序</button>
              <button type="button" class="travel-text-action" @click="openTravelPreferences">调整偏好</button>
            </div>
            <div class="filter-group">
              <span class="group-label">价格区间</span>
              <div class="price-inputs">
                <input
                  v-model="filters.minPrice"
                  type="number"
                  min="0"
                  placeholder="最低 ¥"
                  aria-label="最低价格"
                  @keyup.enter="applySearch"
                />
                <span class="price-sep">-</span>
                <input
                  v-model="filters.maxPrice"
                  type="number"
                  min="0"
                  placeholder="最高 ¥"
                  aria-label="最高价格"
                  @keyup.enter="applySearch"
                />
                <button type="button" class="apply-mini-btn" @click="applySearch">确定</button>
              </div>
              <div class="price-presets">
                <button
                  v-for="preset in pricePresets"
                  :key="preset.label"
                  type="button"
                  :class="['chip-btn', { active: isPricePresetActive(preset) }]"
                  @click="selectPricePreset(preset)"
                >
                  {{ preset.label }}
                </button>
              </div>
            </div>

            <div v-if="tagOptions.length > 0" class="filter-group">
              <span class="group-label">主题玩法</span>
              <div class="tag-chips">
                <button
                  type="button"
                  :class="['chip-btn', { active: !filters.tagId }]"
                  @click="selectTag('')"
                >
                  全部
                </button>
                <button
                  v-for="tag in visibleTagOptions"
                  :key="tag.id"
                  type="button"
                  :class="['chip-btn', { active: filters.tagId === String(tag.id) }]"
                  @click="selectTag(String(tag.id))"
                >
                  {{ tag.name }}
                </button>
                <button
                  v-if="tagOptions.length > MAX_VISIBLE_TAGS"
                  type="button"
                  class="chip-toggle-btn"
                  @click="tagsExpanded = !tagsExpanded"
                >
                  {{ tagsExpanded ? '收起' : `展开全部 (${tagOptions.length})` }}
                  <Icon :name="tagsExpanded ? 'chevron-up' : 'chevron-down'" :size="13" />
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 列表主体 -->
    <section class="tours-body">
      <div class="container">
        <div class="result-meta" v-if="!loading && !errorMessage">
          <span>共找到 <strong>{{ total }}</strong> 条精选线路</span>
          <span v-if="filters.q" class="active-query">关键词：“{{ filters.q }}”</span>
        </div>

        <!-- 骨架屏 Loading -->
        <div v-if="loading" class="tours-grid">
          <div v-for="i in 6" :key="i" class="skeleton-card">
            <div class="skeleton-media skeleton-shimmer"></div>
            <div class="skeleton-body">
              <div class="skeleton-line w-80 skeleton-shimmer"></div>
              <div class="skeleton-line w-100 skeleton-shimmer"></div>
              <div class="skeleton-line w-50 skeleton-shimmer"></div>
            </div>
          </div>
        </div>

        <!-- 请求失败态 -->
        <div v-else-if="errorMessage" class="state-box error-box">
          <div class="state-icon error">
            <Icon name="error" :size="40" color="#ef4444" />
          </div>
          <h3>加载线路失败</h3>
          <p>{{ errorMessage }}</p>
          <div class="state-actions">
            <Button type="primary" @click="fetchTours">重新加载</Button>
            <Button v-if="hasActiveFilters" @click="resetFilters">重置筛选</Button>
          </div>
        </div>

        <!-- 无匹配结果空态 -->
        <div v-else-if="toursList.length === 0" class="state-box">
          <div class="state-icon">
            <Icon name="search" :size="40" color="#9a968c" />
          </div>
          <h3>没有找到符合条件的线路</h3>
          <p>可以放宽价格或天数范围，或者换一个关键词重新筛选。</p>
          <Button type="primary" @click="resetFilters">重置筛选</Button>
        </div>

        <!-- 线路卡片网格 -->
        <div v-else class="tours-grid">
          <article
            v-for="tour in toursList"
            :key="tour.id"
            class="tour-card"
            @click="goToDetail(tour.id)"
          >
            <div class="card-media">
              <img :src="tour.image" :alt="tour.title" @error="handleImageError" />
              <span class="media-badge duration-badge">{{ tour.duration }}</span>
              <CompareToggle class="card-compare" :tour="tour" scene="tours" variant="icon" />
              <button
                type="button"
                :class="['fav-card-btn', { active: isTourFav(tour.id) }]"
                :aria-label="isTourFav(tour.id) ? '取消收藏' : '收藏线路'"
                :aria-pressed="isTourFav(tour.id)"
                @click.stop="handleToggleFav(tour)"
              >
                <Icon name="heart" :size="17" :filled="isTourFav(tour.id)" />
              </button>
              <span class="media-badge rating-badge">
                <Icon name="star-filled" :size="13" color="#f59e0b" />
                {{ tour.rating.toFixed(1) }}
              </span>
            </div>

            <div class="card-body">
              <RecommendationReason :value="tour.recommendReason" :tone="tour.reasonTone" />
              <h3 class="card-title">{{ tour.title }}</h3>
              <p class="card-desc">{{ tour.description }}</p>

              <div v-if="tour.tags.length > 0" class="card-tags">
                <span v-for="tag in tour.tags.slice(0, 3)" :key="tag" class="mini-tag">{{ tag }}</span>
              </div>

              <div v-if="tour.highlights.length > 0" class="highlights-row">
                <span v-for="hl in tour.highlights.slice(0, 3)" :key="hl" class="hl-pill">
                  {{ hl }}
                </span>
              </div>

              <div class="card-footer">
                <div class="price-col">
                  <div class="price-row">
                    <span class="price-num">¥{{ tour.price }}</span>
                    <span class="price-unit">/人起</span>
                  </div>
                  <span class="sales-text">
                    {{ tour.sales > 0 ? `已售 ${tour.sales} 份` : formatGroupSize(tour.groupSize, '人团') }}
                  </span>
                </div>
                <div class="card-actions">
                  <button type="button" class="btn-outline" @click.stop="goToInquiry(tour.id)">
                    咨询
                  </button>
                  <button type="button" class="btn-solid" @click.stop="goToDetail(tour.id)">
                    查看详情
                  </button>
                </div>
              </div>
            </div>
          </article>
        </div>

        <!-- 分页 -->
        <div v-if="!loading && !errorMessage && total > pageSize" class="pagination-section">
          <Pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :total="total"
            :page-size-options="[9, 12, 18, 24]"
            show-total
            @current-change="handlePageChange"
            @size-change="handleSizeChange"
          />
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
/** 显示可筛选、分页的在售线路。无 Props 或 Emits，由当前路由同步筛选状态，订阅偏好和收藏变化。 */
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { destinationApi, tagApi, tourApi } from '@/api'
import { inquiryHash } from '@/router/inquiryReturn'
import { Button, Icon, Pagination } from '@/components/ui'
import { Message } from '@/utils/message'
import { requestErrorMessage } from '@/utils/requestError'
import { handleImageError } from '@/utils/media'
import { extractListAndTotal, formatGroupSize, normalizeDestination, normalizeTour } from '@/utils/normalize'
import { isFavorite, toggleFavorite } from '@/utils/favorites'
import CompareToggle from '@/components/CompareToggle.vue'
import RecommendationReason from '@/components/RecommendationReason.vue'
import { openTravelPreferences, preferenceParams, preferencesChanged } from '@/utils/preferences'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const errorMessage = ref('')
const toursList = ref([])
const total = ref(0)
const currentPage = ref(1)
const pageSize = ref(12)

const destinationOptions = ref([])
const tagOptions = ref([])
const MAX_VISIBLE_TAGS = 10
const tagsExpanded = ref(false)

const visibleTagOptions = computed(() => {
  if (tagsExpanded.value || tagOptions.value.length <= MAX_VISIBLE_TAGS) {
    return tagOptions.value
  }
  const top = tagOptions.value.slice(0, MAX_VISIBLE_TAGS)
  if (filters.tagId && !top.some(t => String(t.id) === filters.tagId)) {
    const active = tagOptions.value.find(t => String(t.id) === filters.tagId)
    if (active) return [...top, active]
  }
  return top
})

const filters = reactive({
  q: '',
  destinationId: '',
  tagId: '',
  minPrice: '',
  maxPrice: '',
  minDays: '',
  maxDays: '',
  sort: 'default'
})

const daysPreset = ref('')

const pricePresets = [
  { label: '不限', min: '', max: '' },
  { label: '¥2000以下', min: '', max: '2000' },
  { label: '¥2000-5000', min: '2000', max: '5000' },
  { label: '¥5000以上', min: '5000', max: '' }
]

const hasActiveFilters = computed(() => {
  return Boolean(
    filters.q.trim() ||
    filters.destinationId ||
    filters.tagId ||
    filters.minPrice !== '' ||
    filters.maxPrice !== '' ||
    filters.minDays !== '' ||
    filters.maxDays !== '' ||
    filters.sort !== 'default'
  )
})

const isPricePresetActive = (preset) => {
  return String(filters.minPrice) === preset.min && String(filters.maxPrice) === preset.max
}

const syncFiltersFromRoute = () => {
  const q = route.query
  filters.q = typeof q.q === 'string' ? q.q : (typeof q.keyword === 'string' ? q.keyword : '')
  filters.destinationId = typeof q.destinationId === 'string' ? q.destinationId : ''
  filters.tagId = typeof q.tagId === 'string' ? q.tagId : ''
  filters.minPrice = typeof q.minPrice === 'string' ? q.minPrice : ''
  filters.maxPrice = typeof q.maxPrice === 'string' ? q.maxPrice : ''
  filters.minDays = typeof q.minDays === 'string' ? q.minDays : ''
  filters.maxDays = typeof q.maxDays === 'string' ? q.maxDays : ''
  filters.sort = typeof q.sort === 'string' ? q.sort : 'default'
  currentPage.value = Math.max(1, parseInt(q.page, 10) || 1)
  pageSize.value = Math.max(1, parseInt(q.size, 10) || 12)

  if (filters.minDays === '1' && filters.maxDays === '3') daysPreset.value = '1-3'
  else if (filters.minDays === '4' && filters.maxDays === '6') daysPreset.value = '4-6'
  else if (filters.minDays === '7' && !filters.maxDays) daysPreset.value = '7+'
  else daysPreset.value = ''
}

const buildRouteQuery = () => {
  const query = {}
  if (filters.q.trim()) query.q = filters.q.trim()
  if (filters.destinationId) query.destinationId = filters.destinationId
  if (filters.tagId) query.tagId = filters.tagId
  if (filters.minPrice !== '') query.minPrice = String(filters.minPrice)
  if (filters.maxPrice !== '') query.maxPrice = String(filters.maxPrice)
  if (filters.minDays !== '') query.minDays = String(filters.minDays)
  if (filters.maxDays !== '') query.maxDays = String(filters.maxDays)
  if (filters.sort && filters.sort !== 'default') query.sort = filters.sort
  if (currentPage.value > 1) query.page = String(currentPage.value)
  if (pageSize.value !== 12) query.size = String(pageSize.value)
  return query
}

const pushFiltersToUrl = () => {
  router.push({ path: '/tours', query: buildRouteQuery() })
}

const fetchFilterMeta = async () => {
  const [destRes, tagRes] = await Promise.allSettled([
    destinationApi.getDestinations({ page: 1, size: 100 }, { silent: true }),
    tagApi.getTags({ silent: true })
  ])

  if (destRes.status === 'fulfilled') {
    const { list } = extractListAndTotal(destRes.value)
    destinationOptions.value = list.map(normalizeDestination)
  }
  if (tagRes.status === 'fulfilled') {
    const { list } = extractListAndTotal(tagRes.value)
    tagOptions.value = list
      .filter(t => t && (t.id || t.name))
      .map(t => (typeof t === 'string' ? { id: t, name: t } : { id: t.id, name: t.name || t.label }))
  }
}

let listRequest
const fetchTours = async () => {
  listRequest?.abort()
  const controller = new AbortController()
  listRequest = controller
  loading.value = true
  errorMessage.value = ''
  try {
    const params = {
      page: currentPage.value,
      size: pageSize.value
    }
    if (filters.q.trim()) {
      params.q = filters.q.trim()
      params.keyword = filters.q.trim()
    }
    if (filters.destinationId) params.destinationId = Number(filters.destinationId) || filters.destinationId
    if (filters.tagId) params.tagId = Number(filters.tagId) || filters.tagId
    if (filters.minPrice !== '' && Number(filters.minPrice) >= 0) params.minPrice = Number(filters.minPrice)
    if (filters.maxPrice !== '' && Number(filters.maxPrice) >= 0) params.maxPrice = Number(filters.maxPrice)
    if (filters.minDays !== '' && Number(filters.minDays) > 0) params.minDays = Number(filters.minDays)
    if (filters.maxDays !== '' && Number(filters.maxDays) > 0) params.maxDays = Number(filters.maxDays)
    if (filters.sort && filters.sort !== 'default') params.sort = filters.sort

    const config = { silent: true, signal: controller.signal }
    let data
    if (params.sort === 'match') {
      try {
        data = await tourApi.getTours({ ...preferenceParams(), ...params }, config)
      } catch (error) {
        // 旧部署可能拒绝新排序。保留页码、关键词和既有筛选条件。
        const status = Number(error.response?.status ?? error.code)
        if (controller.signal.aborted || ![400, 404, 422, 501].includes(status)) throw error
        const { sort, ...existingFilters } = params
        data = await tourApi.getTours(existingFilters, config)
      }
    } else {
      data = await tourApi.getTours(params, config)
    }
    if (controller.signal.aborted) return
    const { list, total: serverTotal } = extractListAndTotal(data)
    toursList.value = list.map(normalizeTour)
    total.value = serverTotal
  } catch (error) {
    if (controller.signal.aborted) return
    console.error('获取旅游线路失败:', error)
    errorMessage.value = requestErrorMessage(error, '网络连接异常，请点击重试')
    toursList.value = []
    total.value = 0
  } finally {
    if (!controller.signal.aborted) loading.value = false
  }
}

const applySearch = () => {
  currentPage.value = 1
  pushFiltersToUrl()
}

const onFilterChange = () => {
  currentPage.value = 1
  pushFiltersToUrl()
}

const sortByPreferences = () => {
  if (filters.sort === 'match') return
  filters.sort = 'match'
  onFilterChange()
}

const reloadTourPreferences = () => {
  if (filters.sort === 'match' && currentPage.value > 1) onFilterChange()
  else void fetchTours()
}

const onDaysPresetChange = () => {
  if (daysPreset.value === '1-3') {
    filters.minDays = '1'
    filters.maxDays = '3'
  } else if (daysPreset.value === '4-6') {
    filters.minDays = '4'
    filters.maxDays = '6'
  } else if (daysPreset.value === '7+') {
    filters.minDays = '7'
    filters.maxDays = ''
  } else {
    filters.minDays = ''
    filters.maxDays = ''
  }
  currentPage.value = 1
  pushFiltersToUrl()
}

const selectPricePreset = (preset) => {
  filters.minPrice = preset.min
  filters.maxPrice = preset.max
  currentPage.value = 1
  pushFiltersToUrl()
}

const selectTag = (tagId) => {
  filters.tagId = tagId
  currentPage.value = 1
  pushFiltersToUrl()
}

const resetFilters = () => {
  filters.q = ''
  filters.destinationId = ''
  filters.tagId = ''
  filters.minPrice = ''
  filters.maxPrice = ''
  filters.minDays = ''
  filters.maxDays = ''
  filters.sort = 'default'
  daysPreset.value = ''
  currentPage.value = 1
  router.push({ path: '/tours' })
}

const handlePageChange = (page) => {
  currentPage.value = page
  pushFiltersToUrl()
}

const handleSizeChange = (size) => {
  pageSize.value = size
  currentPage.value = 1
  pushFiltersToUrl()
}

const goToDetail = (id) => {
  router.push(`/tour/${id}`)
}

const goToInquiry = (id) => {
  router.push({ name: 'TourDetail', params: { id }, hash: inquiryHash })
}

const favVersion = ref(0)
const syncFavs = () => { favVersion.value++ }
const isTourFav = (id) => {
  void favVersion.value
  return isFavorite('tours', id)
}
const handleToggleFav = (tour) => {
  if (tour?.id == null) return
  const added = toggleFavorite('tours', tour)
  favVersion.value++
  Message.success(added ? `已收藏「${tour.title}」` : `已取消收藏「${tour.title}」`)
}

watch(
  () => route.query,
  () => {
    syncFiltersFromRoute()
    fetchTours()
  },
  { immediate: true }
)

onMounted(() => {
  fetchFilterMeta()
  window.addEventListener(preferencesChanged, reloadTourPreferences)
  window.addEventListener('favorites-changed', syncFavs)
  window.addEventListener('auth-changed', syncFavs)
})

onUnmounted(() => {
  listRequest?.abort()
  window.removeEventListener(preferencesChanged, reloadTourPreferences)
  window.removeEventListener('favorites-changed', syncFavs)
  window.removeEventListener('auth-changed', syncFavs)
})
</script>

<style scoped>
.tours-page {
  min-height: 100vh;
}

.editorial-header {
  padding: 44px 0 28px;
  border-bottom: 1px solid #e6e2d8;
  background: #faf9f6;
}

.editorial-title {
  font-family: var(--font-serif);
  font-size: 2.2rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 8px;
}

.editorial-lead {
  font-size: 0.96rem;
  color: #6f6c64;
  max-width: 640px;
}

/* 筛选卡片 */
.filter-bar-wrap {
  padding-top: 24px;
}

.filter-card {
  background: #ffffff;
  border-radius: 10px;
  padding: 20px 22px;
  border: 1px solid #e6e2d8;
}

.filter-primary-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
}

.filter-search {
  flex: 1 1 240px;
  display: flex;
  align-items: center;
  gap: 8px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 0 13px;
  height: 44px;
  transition: border-color 0.2s, box-shadow 0.2s, background-color 0.2s;
}

.filter-search:focus-within {
  border-color: var(--brand-primary);
  background: #fff;
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.12);
}

.filter-search input {
  flex: 1;
  border: none;
  background: transparent;
  outline: none;
  font-size: 0.92rem;
  color: var(--text-primary);
  min-width: 0;
}

.filter-select-wrap select {
  height: 44px;
  min-width: 132px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 0 34px 0 13px;
  background-color: #fff;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='15' height='15' viewBox='0 0 24 24' fill='none' stroke='%2364748b' stroke-width='2' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='M6 9l6 6 6-6'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 11px center;
  background-size: 15px;
  appearance: none;
  -webkit-appearance: none;
  color: var(--text-regular);
  font-size: 0.9rem;
  outline: none;
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.filter-select-wrap select:hover {
  border-color: #cbd5e1;
}

.filter-select-wrap select:focus {
  border-color: var(--brand-primary);
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.12);
}

.filter-secondary-row {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid var(--border-lighter);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.filter-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.group-label {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--text-secondary);
  min-width: 64px;
}

.price-inputs {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.price-inputs input {
  width: 92px;
  height: 44px;
  border: 1px solid var(--border-light);
  border-radius: 6px;
  padding: 0 8px;
  font-size: 0.84rem;
  outline: none;
}

.price-inputs input:focus {
  border-color: var(--brand-primary);
}

.price-sep {
  color: var(--text-muted);
}

.apply-mini-btn {
  height: 44px;
  min-width: 44px;
  padding: 0 14px;
  border-radius: 6px;
  border: 1px solid var(--brand-primary);
  background: var(--brand-primary-soft);
  color: var(--brand-primary);
  font-size: 0.82rem;
  font-weight: 600;
  cursor: pointer;
}

.price-presets,
.tag-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.chip-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  min-width: 44px;
  border: 1px solid var(--border-light);
  background: var(--bg-page);
  color: var(--text-regular);
  padding: 8px 14px;
  border-radius: var(--radius-pill);
  font-size: 0.82rem;
  cursor: pointer;
  transition: all 0.2s;
}

.chip-btn:hover {
  border-color: var(--brand-primary);
  color: var(--brand-primary);
}

.chip-btn.active {
  background: var(--brand-primary);
  border-color: var(--brand-primary);
  color: #fff;
  font-weight: 600;
}

.chip-toggle-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 44px;
  border: 1px dashed #d8d3c8;
  background: #ffffff;
  color: #1b4332;
  padding: 8px 14px;
  border-radius: 6px;
  font-size: 0.82rem;
  font-weight: 500;
  cursor: pointer;
}

.chip-toggle-btn:hover {
  background: #eef5f0;
  border-color: #1b4332;
}

/* 列表体 */
.tours-body {
  padding: 32px 0 60px;
}

.result-meta {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 20px;
  font-size: 0.92rem;
  color: var(--text-secondary);
}

.result-meta strong {
  color: var(--brand-primary);
}

.active-query {
  background: var(--brand-primary-soft);
  color: var(--brand-primary);
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  font-size: 0.84rem;
}

.tours-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 24px;
}

.tour-card {
  background: #fff;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid var(--border-light);
  box-shadow: var(--shadow-xs);
  cursor: pointer;
  display: flex;
  flex-direction: column;
  transition: transform 0.25s var(--ease-out), box-shadow 0.25s var(--ease-out);
}

.tour-card:hover {
  transform: translateY(-5px);
  box-shadow: var(--shadow-lg);
}

.card-media {
  position: relative;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  background: var(--bg-subtle);
}

.card-media img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.45s var(--ease-out);
}

.tour-card:hover .card-media img {
  transform: scale(1.06);
}

.media-badge {
  position: absolute;
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  font-size: 0.78rem;
  font-weight: 600;
}

.duration-badge {
  top: 12px;
  left: 12px;
  background: rgba(27, 67, 50, 0.88);
  color: #faf9f6;
}

.rating-badge {
  bottom: 12px;
  right: 12px;
  background: rgba(15, 23, 42, 0.72);
  color: #fff;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.fav-card-btn {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 1.5px solid rgba(250, 249, 246, 0.85);
  background: rgba(20, 34, 27, 0.76);
  backdrop-filter: blur(6px);
  color: #faf9f6;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  z-index: 2;
  transition: background-color 0.2s, color 0.2s, border-color 0.2s;
}

.card-compare { position: absolute; top: 10px; right: 58px; z-index: 2; }
.match-actions { gap: 14px; }
.match-actions [aria-pressed="true"] { font-weight: 600; }

.fav-card-btn:hover:not(.active),
.fav-card-btn:focus-visible:not(.active) {
  background: #faf9f6;
  color: #1b4332;
  border-color: #faf9f6;
}

.fav-card-btn.active,
.fav-card-btn.active:hover {
  background: #1b4332;
  color: #faf9f6;
  border-color: #1b4332;
}

.fav-card-btn:focus-visible {
  outline: 3px solid #1b4332;
  outline-offset: 2px;
  box-shadow: 0 0 0 5px #faf9f6;
}

.card-body {
  padding: 20px;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.card-title {
  font-size: 1.12rem;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 8px;
  line-height: 1.38;
}

.card-desc {
  font-size: 0.88rem;
  color: var(--text-secondary);
  line-height: 1.55;
  margin-bottom: 12px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  flex: 1;
}

.card-tags,
.highlights-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}

.mini-tag {
  font-size: 0.75rem;
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  background: var(--brand-primary-soft);
  color: var(--brand-primary);
  font-weight: 500;
}

.hl-pill {
  font-size: 0.75rem;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--bg-subtle);
  color: var(--text-secondary);
}

.card-footer {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  padding-top: 14px;
  margin-top: auto;
  border-top: 1px solid var(--border-lighter);
  gap: 10px;
}

.price-num {
  font-size: 1.38rem;
  font-weight: 800;
  color: var(--brand-accent);
}

.price-unit {
  font-size: 0.8rem;
  color: var(--text-secondary);
  margin-left: 2px;
}

.sales-text {
  display: block;
  font-size: 0.78rem;
  color: var(--text-muted);
}

.card-actions {
  display: flex;
  gap: 8px;
}

.btn-outline {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  border: 1px solid var(--border-base);
  background: #fff;
  color: var(--text-regular);
  padding: 8px 14px;
  border-radius: var(--radius-pill);
  font-size: 0.82rem;
  font-weight: 600;
  cursor: pointer;
}

.btn-outline:hover {
  border-color: var(--brand-primary);
  color: var(--brand-primary);
}

.btn-solid {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  min-height: 44px;
  border: none;
  background: var(--brand-gradient);
  color: #fff;
  padding: 8px 16px;
  border-radius: var(--radius-pill);
  font-size: 0.82rem;
  font-weight: 600;
  cursor: pointer;
}

/* 骨架屏 & 空/错态 */
.skeleton-card {
  background: #fff;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid var(--border-light);
}

.skeleton-media {
  aspect-ratio: 16 / 10;
}

.skeleton-body {
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.skeleton-line {
  height: 16px;
  border-radius: 6px;
}

.w-50 { width: 50%; }
.w-80 { width: 80%; }
.w-100 { width: 100%; }

.state-box {
  background: #fff;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-lg);
  padding: 64px 24px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.state-icon {
  width: 72px;
  height: 72px;
  border-radius: 50%;
  background: var(--bg-subtle);
  display: flex;
  align-items: center;
  justify-content: center;
}

.state-icon.error {
  background: #fef2f2;
}

.state-box h3 {
  font-size: 1.2rem;
  color: var(--text-primary);
}

.state-box p {
  color: var(--text-secondary);
  max-width: 420px;
}

.state-actions {
  display: flex;
  gap: 12px;
  margin-top: 8px;
}

.pagination-section {
  display: flex;
  justify-content: center;
  margin-top: 40px;
}

@media (max-width: 1024px) {
  .tours-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 680px) {
  .tours-grid {
    grid-template-columns: 1fr;
  }
  .banner-title {
    font-size: 1.9rem;
  }
}
</style>
