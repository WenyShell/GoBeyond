<template>
  <div class="destinations-page">
    <section class="editorial-header">
      <div class="container">
        <h1 class="editorial-title">目的地</h1>
        <p class="editorial-lead">每个目的地页面都整理了 1-12 月平均气温、三日精华动线、本地吃住参考与在售线路。</p>
      </div>
    </section>

    <section class="filter-bar-wrap">
      <div class="container">
        <div class="filter-card">
          <form class="filter-row" @submit.prevent="handleSearch">
            <div class="filter-search">
              <Icon name="search" :size="18" color="#64748b" />
              <input
                v-model="searchQuery"
                type="search"
                placeholder="搜索目的地名称、地区或亮点..."
                aria-label="搜索目的地"
              />
            </div>
            <select v-model="selectedTag" class="filter-select" aria-label="选择主题标签" @change="handleFilter">
              <option value="">全部标签</option>
              <option v-for="tag in tagOptions" :key="tag.name" :value="tag.name">{{ tag.name }}</option>
            </select>
            <select v-model="sortBy" class="filter-select" aria-label="排序方式" @change="handleSort">
              <option value="rating">评分最高</option>
              <option value="priceAsc">价格从低到高</option>
              <option value="priceDesc">价格从高到低</option>
            </select>
            <Button type="primary" native-type="submit">搜索</Button>
            <Button v-if="searchQuery || selectedTag || sortBy !== 'rating'" @click="resetFilters">重置</Button>
          </form>
        </div>
      </div>
    </section>

    <section class="destinations-body">
      <div class="container">
        <!-- 骨架屏 -->
        <div v-if="loading" class="dest-grid">
          <div v-for="i in 8" :key="i" class="skeleton-card">
            <div class="skeleton-media skeleton-shimmer"></div>
            <div class="skeleton-body">
              <div class="skeleton-line w-60 skeleton-shimmer"></div>
              <div class="skeleton-line w-90 skeleton-shimmer"></div>
            </div>
          </div>
        </div>

        <!-- 错误态 -->
        <div v-else-if="errorMessage" class="state-box">
          <Icon name="error" :size="44" color="#ef4444" />
          <h3>加载目的地失败</h3>
          <p>{{ errorMessage }}</p>
          <Button type="primary" @click="fetchDestinations">重新加载</Button>
        </div>

        <!-- 空态 -->
        <div v-else-if="filteredDestinations.length === 0" class="state-box">
          <Icon name="search" :size="44" color="#94a3b8" />
          <h3>未找到匹配的目的地</h3>
          <p>请尝试清空关键词或重置筛选条件。</p>
          <Button type="primary" @click="resetFilters">重置筛选</Button>
        </div>

        <!-- 列表 -->
        <div v-else class="dest-grid">
          <article
            v-for="dest in paginatedDestinations"
            :key="dest.id"
            class="dest-card"
            @click="goToDetail(dest.id)"
          >
            <div class="card-media">
              <img :src="dest.image" :alt="dest.name" @error="handleImageError" />
              <button
                type="button"
                :class="['fav-card-btn', { active: isDestFav(dest.id) }]"
                :aria-label="isDestFav(dest.id) ? '取消收藏' : '收藏目的地'"
                :aria-pressed="isDestFav(dest.id)"
                @click.stop="handleToggleFav(dest)"
              >
                <Icon name="heart" :size="17" :filled="isDestFav(dest.id)" />
              </button>
              <span class="media-badge rating-badge">
                <Icon name="star-filled" :size="13" color="#f59e0b" />
                {{ dest.rating.toFixed(1) }}
              </span>
              <span v-if="dest.bestTime" class="media-badge time-badge">{{ dest.bestTime }}</span>
            </div>
            <div class="card-body">
              <div class="card-top">
                <h3 class="card-title">{{ dest.name }}</h3>
                <span v-if="dest.location" class="card-loc">
                  <Icon name="map-location" :size="13" />
                  {{ dest.location }}
                </span>
              </div>
              <p class="card-desc">{{ dest.description }}</p>
              <div v-if="dest.tags.length" class="card-tags">
                <span v-for="tag in dest.tags.slice(0, 3)" :key="tag" class="mini-tag">{{ tag }}</span>
              </div>
              <div class="card-footer">
                <div class="price-box">
                  <span class="price-num">¥{{ dest.price }}</span>
                  <span class="price-unit">起</span>
                </div>
                <span class="card-link">查看攻略与线路 →</span>
              </div>
            </div>
          </article>
        </div>

        <div v-if="!loading && !errorMessage && filteredDestinations.length > pageSize" class="pagination-section">
          <Pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :total="filteredDestinations.length"
            :page-size-options="[12, 24, 36]"
            show-total
          />
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { destinationApi, tagApi } from '@/api'
import { Button, Icon, Pagination } from '@/components/ui'
import { Message } from '@/utils/message'
import { requestErrorMessage } from '@/utils/requestError'
import { handleImageError } from '@/utils/media'
import { extractListAndTotal, normalizeDestination } from '@/utils/normalize'
import { isFavorite, toggleFavorite } from '@/utils/favorites'

const router = useRouter()

const searchQuery = ref('')
const selectedTag = ref('')
const sortBy = ref('rating')
const currentPage = ref(1)
const pageSize = ref(12)

const loading = ref(false)
const errorMessage = ref('')
const destinationsList = ref([])
const tagOptions = ref([])

const filteredDestinations = computed(() => {
  let result = [...destinationsList.value]

  if (searchQuery.value.trim()) {
    const q = searchQuery.value.trim().toLowerCase()
    result = result.filter(d =>
      d.name.toLowerCase().includes(q) ||
      d.description.toLowerCase().includes(q) ||
      d.location.toLowerCase().includes(q)
    )
  }

  if (selectedTag.value) {
    result = result.filter(d => d.tags.includes(selectedTag.value))
  }

  result.sort((a, b) => {
    if (sortBy.value === 'priceAsc') return a.price - b.price
    if (sortBy.value === 'priceDesc') return b.price - a.price
    return b.rating - a.rating
  })

  return result
})

const paginatedDestinations = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value
  return filteredDestinations.value.slice(start, start + pageSize.value)
})

const fetchDestinations = async () => {
  loading.value = true
  errorMessage.value = ''
  try {
    const data = await destinationApi.getDestinations({ page: 1, size: 100 }, { silent: true })
    const { list } = extractListAndTotal(data)
    destinationsList.value = list.map(normalizeDestination)
  } catch (error) {
    console.error('获取目的地失败:', error)
    errorMessage.value = requestErrorMessage(error, '网络异常，请稍后重试')
    destinationsList.value = []
  } finally {
    loading.value = false
  }
}

const fetchTags = async () => {
  try {
    const data = await tagApi.getTags({ silent: true })
    const { list } = extractListAndTotal(data)
    tagOptions.value = list
      .map(t => (typeof t === 'string' ? { name: t } : { name: t.name || t.label }))
      .filter(t => t.name)
  } catch {
    tagOptions.value = []
  }
}

const handleSearch = () => {
  currentPage.value = 1
}

const handleFilter = () => {
  currentPage.value = 1
}

const handleSort = () => {
  currentPage.value = 1
}

const resetFilters = () => {
  searchQuery.value = ''
  selectedTag.value = ''
  sortBy.value = 'rating'
  currentPage.value = 1
}

const goToDetail = (id) => {
  router.push(`/destination/${id}`)
}

const favVersion = ref(0)
const syncFavs = () => { favVersion.value++ }
const isDestFav = (id) => {
  void favVersion.value
  return isFavorite('destinations', id)
}
const handleToggleFav = (dest) => {
  if (dest?.id == null) return
  const added = toggleFavorite('destinations', dest)
  favVersion.value++
  Message.success(added ? `已收藏「${dest.name}」` : `已取消收藏「${dest.name}」`)
}

onMounted(() => {
  fetchDestinations()
  fetchTags()
  window.addEventListener('favorites-changed', syncFavs)
  window.addEventListener('auth-changed', syncFavs)
})

onUnmounted(() => {
  window.removeEventListener('favorites-changed', syncFavs)
  window.removeEventListener('auth-changed', syncFavs)
})
</script>

<style scoped>
.destinations-page {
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

.filter-bar-wrap {
  padding-top: 24px;
}

.filter-card {
  background: #ffffff;
  border-radius: 10px;
  padding: 18px 22px;
  border: 1px solid #e6e2d8;
}

.filter-row {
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
  min-width: 0;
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
}

.filter-select {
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
}

.filter-select:focus {
  border-color: var(--brand-primary);
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.12);
}

.destinations-body {
  padding: 36px 0 60px;
}

.dest-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 24px;
}

.dest-card {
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

.dest-card:hover {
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

.dest-card:hover .card-media img {
  transform: scale(1.06);
}

.media-badge {
  position: absolute;
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  font-size: 0.78rem;
  font-weight: 600;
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

.time-badge {
  top: 12px;
  left: 12px;
  background: rgba(27, 67, 50, 0.88);
  color: #faf9f6;
}

.card-body {
  padding: 20px;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.card-top {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 8px;
}

.card-title {
  font-size: 1.18rem;
  font-weight: 700;
  color: var(--text-primary);
}

.card-loc {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 0.8rem;
  color: var(--text-secondary);
}

.card-desc {
  font-size: 0.9rem;
  color: var(--text-secondary);
  line-height: 1.55;
  margin-bottom: 14px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  flex: 1;
}

.card-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 14px;
}

.mini-tag {
  font-size: 0.76rem;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  background: var(--brand-primary-soft);
  color: var(--brand-primary);
}

.card-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 14px;
  border-top: 1px solid var(--border-lighter);
}

.price-num {
  font-size: 1.35rem;
  font-weight: 800;
  color: var(--brand-accent);
}

.price-unit {
  font-size: 0.82rem;
  color: var(--text-secondary);
  margin-left: 2px;
}

.card-link {
  font-size: 0.86rem;
  font-weight: 600;
  color: var(--brand-primary);
}

.skeleton-card {
  background: #fff;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid var(--border-light);
}

.skeleton-media { aspect-ratio: 16 / 10; }
.skeleton-body { padding: 20px; display: flex; flex-direction: column; gap: 10px; }
.skeleton-line { height: 16px; border-radius: 6px; }
.w-60 { width: 60%; }
.w-90 { width: 90%; }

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

.state-box p { color: var(--text-secondary); }

.pagination-section {
  display: flex;
  justify-content: center;
  margin-top: 36px;
}

@media (max-width: 1024px) {
  .dest-grid { grid-template-columns: repeat(2, 1fr); }
}

@media (max-width: 680px) {
  .dest-grid { grid-template-columns: 1fr; }
  .filter-search { flex-basis: 100%; }
  .filter-select { flex: 1 1 0; min-width: 0; }
}
</style>
