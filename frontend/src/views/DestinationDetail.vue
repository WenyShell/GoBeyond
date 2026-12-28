<template>
  <div class="destination-detail">
    <!-- 骨架屏 -->
    <div v-if="loading" class="skeleton-page">
      <div class="skeleton-hero skeleton-shimmer"></div>
      <div class="container skeleton-body">
        <div class="skeleton-line w-40 skeleton-shimmer"></div>
        <div class="skeleton-line w-90 skeleton-shimmer"></div>
        <div class="skeleton-line w-70 skeleton-shimmer"></div>
      </div>
    </div>

    <!-- 详情内容 -->
    <div v-else-if="destination" class="detail-container">
      <!-- 顶部头图区域 -->
      <section class="hero-section">
        <img :src="destination.image" :alt="destination.name" class="hero-bg" @error="handleImageError" />
        <div class="hero-scrim"></div>
        <div class="hero-content container">
          <div class="hero-top-row">
            <div class="hero-badges">
              <span class="pill-badge">
                <Icon name="star-filled" :size="14" color="#f59e0b" />
                {{ destination.rating.toFixed(1) }} 分口碑
              </span>
              <span v-if="destination.location" class="pill-badge">
                <Icon name="map-location" :size="14" />
                {{ destination.location }}
              </span>
            </div>
            <button
              type="button"
              :class="['fav-hero-btn', { active: isDestFavorited }]"
              :aria-label="isDestFavorited ? '取消收藏目的地' : '收藏目的地'"
              :aria-pressed="isDestFavorited"
              @click="handleToggleFavorite"
            >
              <Icon name="heart" :size="17" :filled="isDestFavorited" />
              <span>{{ isDestFavorited ? '已加入心愿单' : '收藏目的地' }}</span>
            </button>
          </div>
          <h1 class="destination-name">{{ destination.name }}</h1>
          <p class="hero-desc">{{ destination.description }}</p>
        </div>
      </section>

      <!-- 快速信息栏 -->
      <section class="quick-info">
        <div class="container">
          <div class="info-grid">
            <div class="info-item">
              <Icon name="calendar" :size="24" color="#0f766e" />
              <div>
                <span class="info-label">最佳季节</span>
                <strong>{{ guide.bestSeasonLabel || destination.bestTime }}</strong>
              </div>
            </div>
            <div class="info-item">
              <Icon name="timer" :size="24" color="#0f766e" />
              <div>
                <span class="info-label">建议游玩</span>
                <strong>{{ destination.duration }}</strong>
              </div>
            </div>
            <div class="info-item">
              <Icon name="money" :size="24" color="#d97706" />
              <div>
                <span class="info-label">参考预算</span>
                <strong class="price-text">¥{{ destination.price }}起</strong>
              </div>
            </div>
            <div class="info-item">
              <Icon name="compass" :size="24" color="#0f766e" />
              <div>
                <span class="info-label">在售线路</span>
                <strong>{{ relatedTours.length }} 条精选路线</strong>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- 主体两栏 -->
      <section class="content-section">
        <div class="container">
          <div class="detail-layout">
            <!-- 左侧主栏 -->
            <div class="detail-main">
              <!-- 全年气候温度 & 出游热度双曲线图 -->
              <div class="chart-wrap">
                <TrendChart
                  title="全年气候温度 &amp; 出游热度"
                  :subtitle="`${destination.name} 1-12 月平均气温与客流热度参考`"
                  :labels="MONTHS_LABELS"
                  :primary-data="guide.monthlyTemps"
                  primary-label="平均气温"
                  primary-unit="℃"
                  :secondary-data="guide.monthlyHeat"
                  secondary-label="出游热度"
                  secondary-unit="分"
                  :highlight-indices="bestMonthIndices"
                  :highlights="climateHighlights"
                />
              </div>

              <!-- 必玩地标 Top 3 -->
              <div v-if="guide.landmarks.length > 0" class="content-block">
                <div class="block-head">
                  <h2 class="block-title">必玩地标 Top {{ guide.landmarks.length }}</h2>
                </div>
                <div class="landmarks-grid">
                  <article v-for="(lm, idx) in guide.landmarks" :key="lm.name" class="landmark-card">
                    <div class="landmark-top">
                      <span class="rank-badge">0{{ idx + 1 }}</span>
                      <span class="dur-pill">{{ lm.duration }}</span>
                    </div>
                    <h3>{{ lm.name }}</h3>
                    <p>{{ lm.highlight }}</p>
                  </article>
                </div>
              </div>

              <!-- 专属深度攻略（3 日精华动线 / 地道美食 Top 3 / 专属避坑贴士） -->
              <div class="content-block">
                <h2 class="block-title">{{ destination.name }}专属深度攻略</h2>
                <div class="tab-header">
                  <button
                    v-for="tab in tabs"
                    :key="tab.name"
                    type="button"
                    class="tab-btn"
                    :class="{ active: activeTab === tab.name }"
                    @click="activeTab = tab.name"
                  >
                    {{ tab.label }}
                  </button>
                </div>

                <!-- 3 日精华动线 -->
                <div v-if="activeTab === 'itinerary'" class="guide-list">
                  <div v-for="day in guide.itinerary3Days" :key="day.day" class="guide-day-card">
                    <div class="day-head">
                      <span class="day-pill">{{ day.day }}</span>
                      <h4>{{ day.title }}</h4>
                    </div>
                    <p class="day-route">
                      <Icon name="compass" :size="14" color="#0f766e" />
                      <span>{{ day.route }}</span>
                    </p>
                    <p class="day-detail">{{ day.detail }}</p>
                  </div>
                </div>

                <!-- 地道美食 Top 3 -->
                <div v-else-if="activeTab === 'food'" class="food-grid">
                  <article v-for="food in guide.foods" :key="food.name" class="food-card">
                    <div class="food-head">
                      <h4>{{ food.name }}</h4>
                      <span class="district-pill">
                        <Icon name="map-location" :size="12" />
                        {{ food.district }}
                      </span>
                    </div>
                    <p>{{ food.flavor }}</p>
                  </article>
                </div>

                <!-- 专属避坑贴士 -->
                <div v-else class="pitfall-grid">
                  <article v-for="item in guide.avoidPitfalls" :key="item.title" class="pitfall-card">
                    <h4>
                      <Icon name="shield" :size="16" color="#d97706" />
                      <span>{{ item.title }}</span>
                    </h4>
                    <p>{{ item.tip }}</p>
                  </article>
                </div>
              </div>

              <!-- 该目的地关联在售线路 -->
              <div class="content-block">
                <div class="block-head">
                  <h2 class="block-title">该目的地精选在售线路</h2>
                  <router-link :to="`/tours?destinationId=${destination.id}`" class="block-more">
                    查看全部 →
                  </router-link>
                </div>

                <div v-if="loadingTours" class="related-tours-grid">
                  <div v-for="i in 2" :key="i" class="tour-skeleton">
                    <div class="skeleton-cover skeleton-shimmer"></div>
                    <div class="skeleton-pad">
                      <div class="skeleton-line w-70 skeleton-shimmer"></div>
                      <div class="skeleton-line w-40 skeleton-shimmer"></div>
                    </div>
                  </div>
                </div>

                <div v-else-if="relatedTours.length > 0" class="related-tours-grid">
                  <article
                    v-for="tour in relatedTours"
                    :key="tour.id"
                    class="tour-card"
                    @click="router.push(`/tour/${tour.id}`)"
                  >
                    <div class="tour-thumb">
                      <img :src="tour.image" :alt="tour.title" @error="handleImageError" />
                      <span class="tour-dur">{{ tour.duration }}</span>
                    </div>
                    <div class="tour-body">
                      <h3>{{ tour.title }}</h3>
                      <p>{{ tour.description }}</p>
                      <div class="tour-foot">
                        <span class="tour-price">¥{{ tour.price }}<small>/人起</small></span>
                        <span class="tour-go">立即预订 →</span>
                      </div>
                    </div>
                  </article>
                </div>

                <div v-else class="inline-empty">
                  <p>当前目的地暂无在售跟团线路，欢迎在右侧提交专属定制咨询。</p>
                  <Button size="small" @click="router.push('/tours')">浏览全部线路</Button>
                </div>
              </div>
            </div>

            <!-- 右侧边栏：保留在线咨询 + 相关目的地 -->
            <aside class="detail-sidebar">
              <div class="sidebar-card">
                <div class="sidebar-head">
                  <div>
                    <h3>目的地专属咨询</h3>
                    <p class="sidebar-sub">顾问 1 对 1 免费定制行程</p>
                  </div>
                  <div class="price-tag">
                    <span class="price-value">¥{{ destination.price }}</span>
                    <span class="price-unit">起</span>
                  </div>
                </div>
                <InquiryForm
                  v-if="destinationInquiryId"
                  :key="destinationInquiryId"
                  source="destination_detail"
                  :source-id="destinationInquiryId"
                  :source-label="destination.name"
                  :destination="destination.name"
                />
              </div>

            </aside>
          </div>
        </div>
      </section>
      <SimilarInspiration :key="destinationId" :id="destinationId" target-type="destination" />
    </div>

    <!-- 错误 / 不存在态 -->
    <div v-else class="container not-found">
      <Icon name="search" :size="56" color="#94a3b8" />
      <h2>{{ errorMessage || '未找到该目的地' }}</h2>
      <div class="not-found-actions">
        <Button type="primary" @click="fetchDestinationDetail">重新加载</Button>
        <Button @click="router.push('/destinations')">返回目的地列表</Button>
      </div>
    </div>
  </div>
</template>

<script setup>
/** 目的地详情组合旅行指南、在售线路、咨询和相似目的地。无 Props 或 Emits，路由 ID 决定当前目的地。 */
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import InquiryForm from '@/components/InquiryForm.vue'
import TrendChart from '@/components/TrendChart.vue'
import SimilarInspiration from '@/components/SimilarInspiration.vue'
import { inquirySourceId } from '@/router/inquiryReturn'
import { destinationApi, reportRecommendationEvent, tourApi } from '@/api'
import { Button, Icon } from '@/components/ui'
import { Message } from '@/utils/message'
import { requestErrorMessage } from '@/utils/requestError'
import { handleImageError } from '@/utils/media'
import { extractListAndTotal, normalizeDestination, normalizeTour } from '@/utils/normalize'
import { getDestinationGuide, MONTHS_LABELS } from '@/data/destinationGuides'
import { isFavorite, toggleFavorite } from '@/utils/favorites'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const loadingTours = ref(false)
const errorMessage = ref('')
const activeTab = ref('itinerary')

const tabs = [
  { name: 'itinerary', label: '3 日精华动线' },
  { name: 'food', label: '地道美食 Top 3' },
  { name: 'tips', label: '专属避坑贴士' }
]

const destinationId = computed(() => route.name === 'DestinationDetail' ? inquirySourceId(route.params.id) : null)
const destinationInquiryId = computed(() => inquirySourceId(route.params.id))

const destination = ref(null)
const relatedTours = ref([])
const favVersion = ref(0)

const guide = computed(() => getDestinationGuide(destination.value?.name, destination.value || {}))

const bestMonthIndices = computed(() => {
  return (guide.value.bestMonths || []).map(m => m - 1).filter(i => i >= 0 && i < 12)
})

const climateHighlights = computed(() => {
  const temps = guide.value.monthlyTemps || []
  const minT = temps.length ? Math.min(...temps) : 0
  const maxT = temps.length ? Math.max(...temps) : 25
  return [
    { tone: 'teal', text: `最佳出游季：${guide.value.bestSeasonLabel}` },
    { tone: 'gold', text: `全年气温区间：${minT}℃ ~ ${maxT}℃` }
  ]
})

const isDestFavorited = computed(() => {
  void favVersion.value
  return destination.value ? isFavorite('destinations', destination.value.id) : false
})

const syncFavorites = () => {
  favVersion.value++
}

const handleToggleFavorite = () => {
  if (destination.value?.id == null) return
  const added = toggleFavorite('destinations', destination.value)
  favVersion.value++
  Message.success(added ? `已将「${destination.value.name}」加入心愿收藏` : `已取消收藏「${destination.value.name}」`)
}

let detailRequest

const fetchDestinationTours = async (id, signal) => {
  loadingTours.value = true
  try {
    const data = await tourApi.getTours({ destinationId: id, page: 1, size: 6 }, { silent: true, signal })
    if (signal.aborted) return
    const { list } = extractListAndTotal(data)
    relatedTours.value = list.map(normalizeTour)
  } catch {
    if (!signal.aborted) relatedTours.value = []
  } finally {
    if (!signal.aborted) loadingTours.value = false
  }
}

const fetchDestinationDetail = async () => {
  detailRequest?.abort()
  const id = destinationId.value
  if (!id) {
    destination.value = null
    loading.value = false
    return
  }
  const controller = new AbortController()
  detailRequest = controller
  const { signal } = controller
  loading.value = true
  loadingTours.value = false
  relatedTours.value = []
  errorMessage.value = ''
  try {
    const data = await destinationApi.getDestinationDetail(id, { silent: true, signal })
    if (signal.aborted) return
    destination.value = data?.id != null ? normalizeDestination(data) : null
    // 线路列表独立展示加载态，不挡住目的地正文或相似画册。
    if (destination.value) void fetchDestinationTours(id, signal)
  } catch (error) {
    if (signal.aborted) return
    errorMessage.value = requestErrorMessage(error, '加载目的地详情失败')
    destination.value = null
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

// 同组件跳转时重置标签页和请求，旧目的地不能覆盖新内容。
watch(destinationId, id => {
  activeTab.value = 'itinerary'
  if (id) void reportRecommendationEvent({
    targetType: 'destination', targetId: id, actionType: 'view', sourceScene: 'destination_detail'
  })
  void fetchDestinationDetail()
}, { immediate: true })

onMounted(() => {
  window.addEventListener('favorites-changed', syncFavorites)
  window.addEventListener('auth-changed', syncFavorites)
})

onUnmounted(() => {
  detailRequest?.abort()
  window.removeEventListener('favorites-changed', syncFavorites)
  window.removeEventListener('auth-changed', syncFavorites)
})
</script>

<style scoped>
.destination-detail {
  min-height: 100vh;
}

.skeleton-hero { height: 420px; }
.skeleton-body { padding: 40px 24px; display: flex; flex-direction: column; gap: 14px; }
.skeleton-line { height: 18px; border-radius: 6px; }
.w-40 { width: 40%; }
.w-70 { width: 70%; }
.w-90 { width: 90%; }

/* 顶部头图区域 */
.hero-section {
  position: relative;
  height: 440px;
  overflow: hidden;
  display: flex;
  align-items: flex-end;
  padding-bottom: 48px;
  background: #0f172a;
}

.hero-bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  /* 横图在 440px 头图中会被上下裁切，略抬高取景让山体/建筑/湖面主体留在画面中部。 */
  object-position: center 42%;
}

.hero-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(15, 23, 42, 0.2) 0%, rgba(15, 23, 42, 0.82) 100%);
}

.hero-content {
  position: relative;
  z-index: 2;
  color: #fff;
}

.hero-top-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.hero-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.pill-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.16);
  backdrop-filter: blur(8px);
  font-size: 0.86rem;
  font-weight: 600;
}

.fav-hero-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  min-height: 44px;
  padding: 8px 18px;
  border-radius: 9999px;
  border: 1.5px solid rgba(250, 249, 246, 0.85);
  background: rgba(20, 34, 27, 0.76);
  backdrop-filter: blur(8px);
  color: #faf9f6;
  font-size: 0.86rem;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.2s ease, color 0.2s ease, border-color 0.2s ease;
}

.fav-hero-btn:hover:not(.active),
.fav-hero-btn:focus-visible:not(.active) {
  background: #faf9f6;
  color: #1b4332;
  border-color: #faf9f6;
}

.fav-hero-btn.active,
.fav-hero-btn.active:hover {
  background: #1b4332;
  color: #faf9f6;
  border-color: #1b4332;
}

.fav-hero-btn:focus-visible {
  outline: 3px solid #1b4332;
  outline-offset: 2px;
  box-shadow: 0 0 0 5px #faf9f6;
}

.destination-name {
  font-size: clamp(2rem, 4vw, 3.2rem);
  font-weight: 800;
  margin-bottom: 10px;
}

.hero-desc {
  max-width: 720px;
  font-size: 1.04rem;
  color: rgba(255, 255, 255, 0.9);
}

/* 快速信息 */
.quick-info {
  background: #fff;
  border-bottom: 1px solid rgba(15, 23, 42, 0.06);
  padding: 20px 0;
}

.info-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.info-item {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 18px;
  background: var(--bg-page);
  border-radius: var(--radius-md);
}

.info-label {
  display: block;
  font-size: 0.78rem;
  color: var(--text-secondary);
}

.info-item strong {
  font-size: 0.96rem;
  color: var(--text-primary);
}

.price-text {
  color: #d97706 !important;
}

/* 主体布局 */
.content-section {
  padding: 36px 0 64px;
}

.detail-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.7fr) minmax(320px, 1fr);
  gap: 28px;
  align-items: start;
}

.chart-wrap {
  margin-bottom: 24px;
}

.content-block {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 26px;
  margin-bottom: 22px;
}

.block-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18px;
}

.block-title {
  font-family: var(--font-serif);
  font-size: 1.32rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 16px;
}

.block-head .block-title {
  margin-bottom: 0;
}

.block-kicker {
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.16em;
  color: #0f766e;
  background: #f0fdfa;
  padding: 4px 10px;
  border-radius: 9999px;
}

.block-more {
  color: var(--brand-primary);
  font-weight: 600;
  font-size: 0.9rem;
}

/* 必玩地标 Top 3 */
.landmarks-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

.landmark-card {
  background: #f8fafc;
  border: 1px solid rgba(15, 23, 42, 0.06);
  border-radius: 14px;
  padding: 18px;
  transition: transform 0.2s, box-shadow 0.2s;
}

.landmark-card:hover {
  transform: translateY(-3px);
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.06);
  background: #ffffff;
}

.landmark-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.rank-badge {
  font-size: 0.8rem;
  font-weight: 800;
  color: #0f766e;
  background: #ccfbf1;
  padding: 2px 9px;
  border-radius: 9999px;
}

.dur-pill {
  font-size: 0.76rem;
  color: #64748b;
}

.landmark-card h3 {
  font-size: 1rem;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 6px;
  line-height: 1.35;
}

.landmark-card p {
  font-size: 0.85rem;
  color: #475569;
  line-height: 1.6;
}

/* 攻略 Tabs */
.tab-header {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 20px;
  border-bottom: 1px solid #f1f5f9;
  padding-bottom: 14px;
}

.tab-btn {
  border: 1px solid #e2e8f0;
  background: #f8fafc;
  color: #475569;
  padding: 8px 18px;
  border-radius: 9999px;
  font-size: 0.88rem;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s;
}

.tab-btn.active {
  background: #1b4332;
  border-color: #1b4332;
  color: #faf9f6;
}

.guide-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.guide-day-card {
  padding: 18px 20px;
  background: #faf9f6;
  border: 1px solid #e6e2d8;
  border-left: 3px solid #1b4332;
  border-radius: 0 8px 8px 0;
}

.day-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.day-pill {
  font-size: 0.76rem;
  font-weight: 600;
  color: #faf9f6;
  background: #1b4332;
  padding: 2px 10px;
  border-radius: 4px;
}

.day-head h4 {
  font-size: 1.02rem;
  color: #0f172a;
}

.day-route {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 0.85rem;
  font-weight: 600;
  color: #0f766e;
  margin-bottom: 8px;
}

.day-detail {
  font-size: 0.9rem;
  color: #475569;
  line-height: 1.7;
}

/* 美食 & 避坑 */
.food-grid,
.pitfall-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14px;
}

.food-card,
.pitfall-card {
  padding: 18px;
  background: #f8fafc;
  border: 1px solid rgba(15, 23, 42, 0.06);
  border-radius: 14px;
}

.food-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}

.food-card h4,
.pitfall-card h4 {
  font-size: 0.98rem;
  font-weight: 700;
  color: #0f172a;
}

.pitfall-card h4 {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-bottom: 8px;
}

.district-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 0.75rem;
  font-weight: 600;
  color: #b45309;
  background: #fffbeb;
  padding: 3px 9px;
  border-radius: 9999px;
}

.food-card p,
.pitfall-card p {
  font-size: 0.86rem;
  color: #475569;
  line-height: 1.65;
}

/* 关联在售线路 */
.related-tours-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 18px;
}

.tour-card {
  border: 1px solid rgba(15, 23, 42, 0.06);
  border-radius: 14px;
  overflow: hidden;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  transition: transform 0.2s, box-shadow 0.2s;
}

.tour-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--shadow-md);
}

.tour-thumb {
  position: relative;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  background: var(--bg-subtle);
}

.tour-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.tour-dur {
  position: absolute;
  top: 10px;
  left: 10px;
  background: rgba(15, 118, 110, 0.9);
  color: #fff;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  font-size: 0.76rem;
  font-weight: 600;
}

.tour-body {
  padding: 16px;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.tour-body h3 {
  font-size: 1rem;
  font-weight: 700;
  margin-bottom: 6px;
  line-height: 1.35;
}

.tour-body p {
  font-size: 0.85rem;
  color: var(--text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  margin-bottom: 12px;
  flex: 1;
}

.tour-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 10px;
  border-top: 1px solid var(--border-lighter);
}

.tour-price {
  font-size: 1.2rem;
  font-weight: 800;
  color: #d97706;
}

.tour-price small {
  font-size: 0.76rem;
  font-weight: 400;
  color: var(--text-secondary);
}

.tour-go {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--brand-primary);
}

.tour-skeleton {
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  overflow: hidden;
}

.skeleton-cover { aspect-ratio: 16 / 10; }
.skeleton-pad { padding: 14px; display: flex; flex-direction: column; gap: 8px; }

.inline-empty {
  text-align: center;
  padding: 28px 16px;
  background: var(--bg-page);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

/* 侧栏 */
.sidebar-card {
  background: #fff;
  border: 1px solid rgba(15, 23, 42, 0.06);
  border-radius: 18px;
  padding: 24px;
  margin-bottom: 24px;
  box-shadow: 0 6px 22px rgba(15, 23, 42, 0.04);
}

.sidebar-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  padding-bottom: 16px;
  margin-bottom: 18px;
  border-bottom: 1px solid var(--border-lighter);
}

.sidebar-head h3 {
  font-size: 1.2rem;
  font-weight: 700;
}

.sidebar-sub {
  font-size: 0.84rem;
  color: var(--text-secondary);
}

.price-value {
  font-size: 1.4rem;
  font-weight: 800;
  color: #d97706;
}

.price-unit {
  font-size: 0.82rem;
  color: var(--text-secondary);
}

.side-list-title {
  font-size: 1.1rem;
  font-weight: 700;
  margin-bottom: 14px;
}

.related-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid var(--border-lighter);
  cursor: pointer;
}

.related-item:last-child { border-bottom: none; }

.related-item img {
  width: 68px;
  height: 52px;
  border-radius: var(--radius-sm);
  object-fit: cover;
  flex-shrink: 0;
}

.related-info h4 {
  font-size: 0.95rem;
  margin-bottom: 4px;
}

.related-info span {
  font-size: 0.88rem;
  font-weight: 700;
  color: #d97706;
}

.not-found {
  padding: 90px 24px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
}

.not-found-actions {
  display: flex;
  gap: 12px;
}

@media (max-width: 960px) {
  .info-grid { grid-template-columns: repeat(2, 1fr); }
  .detail-layout { grid-template-columns: 1fr; }
  .landmarks-grid { grid-template-columns: 1fr; }
}

@media (max-width: 640px) {
  .related-tours-grid,
  .food-grid,
  .pitfall-grid {
    grid-template-columns: 1fr;
  }
  .hero-section {
    height: 360px;
    padding-bottom: 32px;
  }
  .hero-desc {
    font-size: 0.94rem;
    display: -webkit-box;
    -webkit-line-clamp: 3;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }
}
</style>
