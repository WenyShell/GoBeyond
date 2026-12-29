<template>
  <div class="home-page">
    <!-- 杂志感实景 Hero：左对齐克制大标题 + 完整摄影大片 + 底部利落搜索条 -->
    <section class="hero-section" aria-roledescription="carousel" aria-label="精选旅行主题">
      <div class="hero-track" :style="{ transform: `translateX(-${currentSlide * 100}%)` }">
        <div v-for="(item, idx) in carouselItems" :key="item.image || item.id" class="hero-slide">
          <img
            :src="item.image"
            :alt="item.title"
            class="hero-bg-img"
            decoding="async"
            :fetchpriority="idx === currentSlide ? 'high' : 'auto'"
            @error="handleImageError"
          />
          <div class="hero-scrim"></div>
        </div>
      </div>

      <div class="hero-overlay">
        <div class="container hero-inner">
          <div class="hero-copy">
            <h1 class="hero-title">
              <template v-for="(part, idx) in heroTitleParts" :key="idx">
                <span class="hero-title-part">{{ part }}</span>{{ idx < heroTitleParts.length - 1 ? ' ' : '' }}
              </template>
            </h1>
            <p class="hero-subtitle">{{ activeSlide.subtitle }}</p>
          </div>

          <div class="hero-bottom-bar">
            <form class="hero-search-bar" @submit.prevent="handleHeroSearch">
              <div class="hero-search-field">
                <Icon name="search" :size="18" color="#6f6c64" />
                <input
                  v-model="heroKeyword"
                  type="search"
                  placeholder="输入目的地、景点或玩法，例如九寨沟、三亚、亲子"
                  aria-label="搜索旅游线路"
                />
              </div>
              <button type="submit" class="hero-search-btn">搜索线路</button>
            </form>

            <div v-if="carouselItems.length > 1" class="hero-controls">
              <button type="button" class="hero-ctrl-btn" aria-label="上一张" @click="prevSlide">
                <Icon name="arrow-left" :size="16" />
              </button>
              <span class="hero-counter">{{ String(currentSlide + 1).padStart(2, '0') }} / {{ String(carouselItems.length).padStart(2, '0') }}</span>
              <button type="button" class="hero-ctrl-btn" aria-label="下一张" @click="nextSlide">
                <Icon name="arrow-right" :size="16" />
              </button>
            </div>
          </div>

          <div v-if="quickTags.length > 0" class="hero-quick-links">
            <span class="quick-label">热门方向：</span>
            <button
              v-for="tag in quickTags"
              :key="tag.id || tag.name"
              type="button"
              class="quick-text-link"
              @click="goToTagTours(tag)"
            >
              {{ tag.name }}
            </button>
          </div>
        </div>
      </div>
    </section>

    <!-- 热门目的地：非对称杂志拼图网格（首卡大图突出） -->
    <section class="editorial-section">
      <div class="container">
        <div class="section-head">
          <div>
            <h2 class="section-title">当季热门目的地</h2>
            <p class="section-subtitle">按季节与路况挑出的 6 个好去处，点进可看全年气温和三日动线。</p>
          </div>
          <router-link to="/destinations" class="section-more">查看全部目的地</router-link>
        </div>

        <div v-if="loading.destinations" class="mosaic-grid">
          <div v-for="i in 5" :key="i" :class="['skeleton-tile', { featured: i === 1 }]">
            <div class="skeleton-cover skeleton-shimmer"></div>
          </div>
        </div>

        <div v-else-if="featuredDestinations.length > 0" class="mosaic-grid">
          <article
            v-for="(dest, idx) in featuredDestinations.slice(0, 5)"
            :key="dest.id"
            :class="['mosaic-card', { featured: idx === 0 }]"
            @click="router.push(`/destination/${dest.id}`)"
          >
            <img :src="dest.image" :alt="dest.name" class="mosaic-img" @error="handleImageError" />
            <div class="mosaic-scrim"></div>
            <div class="mosaic-caption">
              <div class="mosaic-meta">
                <span>{{ dest.location || dest.bestTime }}</span>
                <span>{{ dest.rating.toFixed(1) }} 分</span>
              </div>
              <h3 class="mosaic-title">{{ dest.name }}</h3>
              <p v-if="idx === 0" class="mosaic-desc">{{ dest.description }}</p>
              <span class="mosaic-price">参考预算 ¥{{ dest.price }} 起</span>
            </div>
          </article>
        </div>

        <div v-else class="inline-empty">
          <p>暂时没有目的地数据。</p>
          <Button type="primary" size="small" @click="fetchDestinations">重新加载</Button>
        </div>
      </div>
    </section>

    <section class="editorial-section recommendation-section" :aria-busy="recommendationsLoading">
      <div class="container">
        <div class="section-head recommendation-head">
          <div>
            <h2 class="section-title">{{ recommendationResult.isPersonalized ? '合你心意的行程' : '当季编辑精选' }}</h2>
            <p class="section-subtitle">{{ recommendationResult.subtitle || '从眼下适合出发的线路里，挑几条慢慢看。' }}</p>
          </div>
          <div class="recommendation-actions">
            <button type="button" class="travel-text-action" @click="openTravelPreferences">调整旅行偏好</button>
            <button type="button" class="travel-text-action" :disabled="recommendationsLoading || !recommendationItems.length"
              @click="fetchRecommendations(true)">换一组</button>
          </div>
        </div>
        <div v-if="showQuickPreferences" class="recommendation-chips" aria-label="试试旅行风格">
          <button v-for="tag in recommendationChips" :key="tag" type="button" class="travel-chip"
            :aria-pressed="quickPreference === tag" @click="chooseQuickPreference(tag)">{{ tag }}</button>
        </div>
        <div v-if="recommendationsLoading" class="recommendation-layout" aria-hidden="true">
          <div v-for="slot in 3" :key="slot" class="recommendation-placeholder">
            <div></div><span></span>
          </div>
        </div>
        <div v-else-if="recommendationCards.length" class="recommendation-layout">
          <RecommendationCard v-for="item in recommendationCards" :key="item.id" :item="item" @select="reportRecommendationClick" />
        </div>
        <p v-else-if="recommendationFailed" class="recommendation-status">
          推荐暂时没能加载。<button type="button" class="travel-text-action" @click="fetchRecommendations()">重试</button>
        </p>
        <p v-else class="recommendation-status">暂时没有合适的线路，可以调整偏好再看看。</p>
      </div>
    </section>

    <!-- 在售精选线路画册 -->
    <section class="editorial-section border-top">
      <div class="container">
        <div class="section-head">
          <div>
            <h2 class="section-title">在售精选线路</h2>
            <p class="section-subtitle">每日行程、餐宿标准与费用明细全部公开，可直接按日期下单。</p>
          </div>
          <router-link to="/tours" class="section-more">查看全部线路</router-link>
        </div>

        <div v-if="loading.tours" class="album-grid">
          <div v-for="i in 6" :key="i" class="skeleton-card">
            <div class="skeleton-cover skeleton-shimmer"></div>
            <div class="skeleton-body">
              <div class="skeleton-line w-80 skeleton-shimmer"></div>
              <div class="skeleton-line w-50 skeleton-shimmer"></div>
            </div>
          </div>
        </div>

        <div v-else-if="featuredTours.length > 0" class="album-grid">
          <article
            v-for="tour in featuredTours"
            :key="tour.id"
            class="album-card"
            @click="router.push(`/tour/${tour.id}`)"
          >
            <div class="album-media">
              <img :src="tour.image" :alt="tour.title" @error="handleImageError" />
            </div>
            <div class="album-body">
              <div class="album-meta-line">
                <span>{{ tour.duration }}</span>
                <span class="meta-sep">/</span>
                <span>{{ tour.sales > 0 ? `已售 ${tour.sales} 份` : formatGroupSize(tour.groupSize, '人小团') }}</span>
                <span class="meta-rating">{{ tour.rating.toFixed(1) }} 分</span>
              </div>
              <h3 class="album-title">{{ tour.title }}</h3>
              <p class="album-desc">{{ tour.description }}</p>
              <div class="album-foot">
                <div class="price-box">
                  <span class="price-num">¥{{ tour.price }}</span>
                  <span class="price-unit">/人起</span>
                </div>
                <span class="album-link">查看行程</span>
              </div>
            </div>
          </article>
        </div>

        <div v-else class="inline-empty">
          <p>暂时没有在售线路数据。</p>
          <Button type="primary" size="small" @click="fetchTours">重新加载</Button>
        </div>
      </div>
    </section>

    <!-- 编辑式旅行理念横栏 + 旅客真实反馈（替代三栏圆底图标卡） -->
    <section class="manifesto-section">
      <div class="container">
        <div class="manifesto-head">
          <h2>我们怎么安排一趟旅行</h2>
          <p>少赶路、不进购物店、把预算花在住得舒服和吃得地道上。</p>
        </div>

        <div class="manifesto-columns">
          <div class="manifesto-item">
            <span class="manifesto-index">一</span>
            <h3>费用和退改写清楚</h3>
            <p>每条线路的包含项、不含项和取消规则都在详情页列明，不临时加收自费。</p>
          </div>
          <div class="manifesto-item">
            <span class="manifesto-index">二</span>
            <h3>控制人数，节奏放慢</h3>
            <p>以 2-12 人小团为主，留出清晨和傍晚的自由活动时间，不把行程排成赶场。</p>
          </div>
          <div class="manifesto-item">
            <span class="manifesto-index">三</span>
            <h3>顾问与领队直接对接</h3>
            <p>咨询、改期或路上遇到突发天气，09:00-21:00 均可直接联系负责您线路的顾问。</p>
          </div>
        </div>

        <div class="notes-grid">
          <blockquote v-for="review in reviews" :key="review.author" class="note-card">
            <p class="note-quote">“{{ review.quote }}”</p>
            <footer class="note-author">
              <strong>{{ review.author }}</strong>
              <span>{{ review.trip }}</span>
            </footer>
          </blockquote>
        </div>
      </div>
    </section>

    <!-- 定制咨询引导 -->
    <section class="editorial-section">
      <div class="container">
        <div class="bespoke-box">
          <div class="bespoke-copy">
            <h2>需要按自己的日期和人数定制？</h2>
            <p>告诉我们想去的地方、大概天数和预算，顾问会在工作时段整理一份具体行程和报价单。</p>
          </div>
          <div class="bespoke-actions">
            <Button type="primary" size="large" @click="router.push('/contact#inquiry')">填写咨询单</Button>
            <Button size="large" @click="router.push('/tours')">浏览全部线路</Button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
/** 首页组织目的地、独立推荐和在售线路。无 Props 或 Emits，通过全局偏好事件刷新推荐。 */
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { Button, Icon } from '@/components/ui'
import RecommendationCard from '@/components/RecommendationCard.vue'
import { bannerApi, destinationApi, getPersonalizedRecommendations, reportRecommendationEvent, tourApi, tagApi } from '@/api'
import { FALLBACK_TRAVEL_IMAGE, handleImageError, resolveImageUrl } from '@/utils/media'
import { extractListAndTotal, formatGroupSize, normalizeDestination, normalizeTour } from '@/utils/normalize'
import { dedupeRecommendationReasons, normalizeRecommendations } from '@/utils/recommendations'
import { openTravelPreferences, preferenceGroups, preferenceParams, preferencesChanged, preferenceTag } from '@/utils/preferences'

const router = useRouter()

const heroKeyword = ref('')
const currentSlide = ref(0)
let autoPlayTimer = null

const loading = ref({
  banners: true,
  destinations: true,
  tours: true
})

const defaultBanners = [
  {
    id: 'default-1',
    image: '/images/gobeyond/banner-chuanxi.jpg',
    title: '去川西看雪山，慢慢走完 318',
    subtitle: '2-12 人纯玩小团，住进海拔适中的香格里拉镇，留足时间看海子和日落。'
  },
  {
    id: 'default-2',
    image: '/images/gobeyond/banner-dali.jpg',
    title: '大理洱海边，骑行和发呆的三天',
    subtitle: '避开扎堆打卡点，清晨逛龙龛码头，下午在喜洲稻田旁喝一杯手冲。'
  },
  {
    id: 'default-3',
    image: '/images/gobeyond/banner-jiangnan.jpg',
    title: '按自己的节奏，换一座城住几天',
    subtitle: '国内 10 余个当季目的地与在售小团，行程、住宿和费用全部透明公开。'
  }
]

const carouselItems = ref([])
const featuredDestinations = ref([])
const featuredTours = ref([])
const tagsList = ref([])
const emptyRecommendations = () => ({ items: [], subtitle: '', isPersonalized: false })
const recommendationResult = ref(emptyRecommendations())
const recommendationsLoading = ref(true)
const recommendationFailed = ref(false)
const quickPreference = ref('')
const showQuickPreferences = ref(!Object.keys(preferenceParams()).length)
const recommendationChips = preferenceGroups[0].options.slice(0, 5)
const fallbackExcluded = ref([])
let recommendationRequest = 0
let homeActive = false
const recommendationItems = computed(() => {
  if (!recommendationFailed.value) return recommendationResult.value.items
  const alternatives = featuredTours.value.filter(tour => !fallbackExcluded.value.includes(String(tour.id)))
  return (alternatives.length ? alternatives : featuredTours.value).slice(0, 3)
})
const recommendationCards = computed(() => dedupeRecommendationReasons(recommendationItems.value, recommendationResult.value.subtitle))

async function fetchRecommendations(changeGroup = false) {
  const token = ++recommendationRequest
  const excludeIds = changeGroup ? recommendationItems.value.map(item => item.id) : []
  const preferences = preferenceParams()
  showQuickPreferences.value = !Object.keys(preferences).length
  if (showQuickPreferences.value && quickPreference.value) preferences.tags = [preferenceTag(quickPreference.value)]
  recommendationsLoading.value = true
  try {
    const data = await getPersonalizedRecommendations({
      limit: 3, scene: 'home', month: new Date().getMonth() + 1, excludeIds, ...preferences
    })
    // 连续点击风格或登录同步时，只提交最后一次请求的结果。
    if (token !== recommendationRequest) return
    recommendationResult.value = normalizeRecommendations(data, normalizeTour)
    recommendationResult.value.items = recommendationResult.value.items.slice(0, 3)
    recommendationFailed.value = false
  } catch {
    if (token !== recommendationRequest) return
    recommendationResult.value = emptyRecommendations()
    fallbackExcluded.value = excludeIds.map(String)
    recommendationFailed.value = true
  } finally {
    if (token === recommendationRequest) recommendationsLoading.value = false
  }
}

function chooseQuickPreference(tag) {
  quickPreference.value = quickPreference.value === tag ? '' : tag
  void fetchRecommendations()
}

function refreshSavedPreferences() {
  quickPreference.value = ''
  void fetchRecommendations()
}

function reportRecommendationClick(item) {
  if (recommendationFailed.value) return
  void reportRecommendationEvent({
    targetType: 'tour', targetId: item.id, actionType: 'click_rec', sourceScene: 'home'
  })
}

const activeSlide = computed(() => carouselItems.value[currentSlide.value] || defaultBanners[0])

// 中文标题按语义短语（空格与标点）切分并保持短语不拆词，避免“星球”等词被拦腰换行。
const heroTitleParts = computed(() => {
  const title = String(activeSlide.value?.title || '').trim()
  if (!title) return []
  const parts = title.match(/[^\s，,。！!？?；;：:、]+[，,。！!？?；;：:、]?/g) || [title]
  return parts.map(part => part.trim()).filter(Boolean)
})

const quickTags = computed(() => {
  if (tagsList.value.length > 0) {
    return tagsList.value.slice(0, 6)
  }
  return [
    { id: null, name: '自然风光' },
    { id: null, name: '海岛度假' },
    { id: null, name: '亲子游' },
    { id: null, name: '人文历史' },
    { id: null, name: '轻奢小团' }
  ]
})

const reviews = [
  {
    quote: '川西九寨沟 5 天节奏很舒服，领队熟悉小众机位，也会提前提醒高反注意事项，爸妈一路没觉得累。',
    author: '林女士',
    trip: '九寨沟 5 日小团'
  },
  {
    quote: '在网站直接选日期下单很顺畅，三亚海景房和接送机衔接得准时，不用自己操心交通。',
    author: '周先生',
    trip: '三亚海岛 4 日游'
  },
  {
    quote: '我们一家六口提交了定制咨询，顾问当天给了两套方案，餐食和住宿都按老人孩子的习惯调好了。',
    author: '陈女士',
    trip: '丽江大理家庭定制'
  }
]

const fetchBanners = async () => {
  try {
    loading.value.banners = true
    const data = await bannerApi.getBanners()
    const { list } = extractListAndTotal(data)
    if (list.length > 0) {
      carouselItems.value = list.map((item, idx) => ({
        id: item.id ?? idx,
        image: resolveImageUrl(item.image || item.imageUrl || item.coverImage || FALLBACK_TRAVEL_IMAGE),
        title: item.title || defaultBanners[idx % defaultBanners.length].title,
        subtitle: item.subtitle || item.description || defaultBanners[idx % defaultBanners.length].subtitle
      }))
      // 轮播数量变化后把索引收回到合法范围，避免停留在空白幻灯片。
      if (currentSlide.value >= carouselItems.value.length) currentSlide.value = 0
    } else {
      carouselItems.value = [...defaultBanners]
    }
  } catch {
    carouselItems.value = [...defaultBanners]
  } finally {
    loading.value.banners = false
  }
}

const fetchDestinations = async () => {
  try {
    loading.value.destinations = true
    let data
    try {
      data = await destinationApi.getHotDestinations(6, { silent: true })
    } catch {
      data = await destinationApi.getDestinations({ page: 1, size: 6 }, { silent: true })
    }
    const { list } = extractListAndTotal(data)
    featuredDestinations.value = list.slice(0, 6).map(normalizeDestination)
  } catch (error) {
    console.error('获取目的地失败:', error)
    featuredDestinations.value = []
  } finally {
    loading.value.destinations = false
  }
}

const fetchTours = async () => {
  try {
    loading.value.tours = true
    let data
    try {
      data = await tourApi.getFeaturedTours(6, { silent: true })
    } catch {
      data = await tourApi.getTours({ page: 1, size: 6 }, { silent: true })
    }
    const { list } = extractListAndTotal(data)
    featuredTours.value = list.slice(0, 6).map(normalizeTour)
  } catch (error) {
    console.error('获取旅游产品失败:', error)
    featuredTours.value = []
  } finally {
    loading.value.tours = false
  }
}

const fetchTags = async () => {
  try {
    const data = await tagApi.getTags()
    const { list } = extractListAndTotal(data)
    tagsList.value = list
      .map(t => (typeof t === 'string' ? { id: null, name: t } : { id: t.id, name: t.name || t.label }))
      .filter(t => t.name)
  } catch {
    tagsList.value = []
  }
}

const startAutoPlay = () => {
  stopAutoPlay()
  if (carouselItems.value.length > 1) {
    autoPlayTimer = setInterval(() => nextSlide(), 6500)
  }
}

const stopAutoPlay = () => {
  if (autoPlayTimer) {
    clearInterval(autoPlayTimer)
    autoPlayTimer = null
  }
}

const nextSlide = () => {
  if (carouselItems.value.length > 0) {
    currentSlide.value = (currentSlide.value + 1) % carouselItems.value.length
  }
}

const prevSlide = () => {
  if (carouselItems.value.length > 0) {
    currentSlide.value = (currentSlide.value - 1 + carouselItems.value.length) % carouselItems.value.length
  }
}

const handleHeroSearch = () => {
  const q = heroKeyword.value.trim()
  router.push({ path: '/tours', query: q ? { q } : {} })
}

const goToTagTours = (tag) => {
  if (tag.id) {
    router.push({ path: '/tours', query: { tagId: String(tag.id) } })
  } else if (tag.name) {
    router.push({ path: '/tours', query: { q: tag.name } })
  } else {
    router.push('/tours')
  }
}

onMounted(async () => {
  homeActive = true
  window.addEventListener(preferencesChanged, refreshSavedPreferences)
  void fetchRecommendations()
  await Promise.all([fetchBanners(), fetchDestinations(), fetchTours(), fetchTags()])
  if (homeActive) startAutoPlay()
})

onUnmounted(() => {
  homeActive = false
  recommendationRequest++
  stopAutoPlay()
  window.removeEventListener(preferencesChanged, refreshSavedPreferences)
})
</script>

<style scoped>
.home-page {
  min-height: 100vh;
}

/* 杂志感实景 Hero */
.hero-section {
  position: relative;
  height: 560px;
  overflow: hidden;
  background: #18231d;
}

.hero-track {
  display: flex;
  height: 100%;
  transition: transform 0.7s var(--ease-out);
}

.hero-slide {
  flex: 0 0 100%;
  height: 100%;
  position: relative;
}

.hero-bg-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.hero-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(24, 35, 29, 0.16) 0%,
    rgba(24, 35, 29, 0.42) 52%,
    rgba(24, 35, 29, 0.78) 100%
  );
}

.hero-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: flex-end;
  padding-bottom: 44px;
  z-index: 2;
}

.hero-inner {
  width: 100%;
  color: #faf9f6;
}

.hero-copy {
  max-width: 720px;
  margin-bottom: 28px;
}

.hero-title {
  font-family: var(--font-serif);
  font-size: clamp(2rem, 3.6vw, 3rem);
  font-weight: 600;
  line-height: 1.24;
  margin-bottom: 10px;
  text-wrap: balance;
  word-break: keep-all;
  text-shadow: 0 2px 14px rgba(0, 0, 0, 0.28);
}

.hero-title-part {
  display: inline-block;
  white-space: nowrap;
}

.hero-subtitle {
  font-size: 1rem;
  color: rgba(250, 249, 246, 0.9);
  line-height: 1.7;
  max-width: 600px;
}

.hero-bottom-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}

.hero-search-bar {
  display: flex;
  align-items: center;
  background: #ffffff;
  border-radius: 8px;
  padding: 5px 5px 5px 16px;
  width: 100%;
  max-width: 580px;
  gap: 10px;
  box-shadow: 0 8px 24px rgba(24, 35, 29, 0.24);
}

.hero-search-field {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.hero-search-field input {
  flex: 1;
  border: none;
  outline: none;
  font-size: 0.94rem;
  color: #1c1b18;
  min-width: 0;
  background: transparent;
}

.hero-search-btn {
  border: none;
  background: #1b4332;
  color: #faf9f6;
  min-height: 44px;
  padding: 11px 22px;
  border-radius: 6px;
  font-size: 0.92rem;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 0.2s;
}

.hero-search-btn:hover,
.hero-search-btn:focus-visible {
  background: #2d6a4f;
}

.hero-search-btn:focus-visible,
.hero-ctrl-btn:focus-visible,
.quick-text-link:focus-visible {
  outline: 3px solid #faf9f6;
  outline-offset: 2px;
}

.hero-controls {
  display: flex;
  align-items: center;
  gap: 10px;
}

.hero-ctrl-btn {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 1px solid rgba(250, 249, 246, 0.6);
  background: rgba(24, 35, 29, 0.55);
  color: #faf9f6;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background-color 0.2s, border-color 0.2s;
}

.hero-ctrl-btn:hover {
  background: rgba(250, 249, 246, 0.22);
  border-color: #faf9f6;
}

.hero-counter {
  min-width: 4.2em;
  text-align: center;
  font-size: 0.84rem;
  color: #faf9f6;
  letter-spacing: 0.08em;
  font-variant-numeric: tabular-nums;
}

.hero-quick-links {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  margin-top: 16px;
  font-size: 0.86rem;
}

.quick-label {
  color: rgba(250, 249, 246, 0.72);
}

.quick-text-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  border: none;
  background: transparent;
  color: rgba(250, 249, 246, 0.92);
  font-size: 0.86rem;
  cursor: pointer;
  padding: 0 0 2px;
  border-bottom: 1px solid rgba(250, 249, 246, 0.35);
  transition: border-color 0.2s;
}

.quick-text-link:hover {
  border-bottom-color: #faf9f6;
}

/* 通用杂志区块 */
.editorial-section {
  padding: 68px 0;
}

.editorial-section.border-top {
  border-top: 1px solid #e6e2d8;
}

.section-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 20px;
  margin-bottom: 32px;
}

.section-title {
  font-family: var(--font-serif);
  font-size: 1.85rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 6px;
}

.section-subtitle {
  font-size: 0.94rem;
  color: #6f6c64;
}

.section-more {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 2px;
  color: #1b4332;
  font-size: 0.9rem;
  font-weight: 500;
  text-decoration: underline;
  text-decoration-color: #1b4332;
  text-decoration-thickness: 1px;
  text-underline-offset: 6px;
  white-space: nowrap;
  border-radius: 6px;
  transition: color 0.2s, text-decoration-color 0.2s;
}

.section-more:hover,
.section-more:focus-visible {
  color: #2d6a4f;
  text-decoration-color: #2d6a4f;
}

.section-more:focus-visible {
  outline: 2px solid #1b4332;
  outline-offset: 2px;
}

.recommendation-section { background: var(--bg-subtle); border-block: 1px solid var(--border-light); }
.recommendation-head { margin-bottom: 19px; }
.recommendation-actions, .recommendation-chips { display: flex; flex-wrap: wrap; gap: 8px 16px; }
.recommendation-actions { flex-shrink: 0; }
.recommendation-actions button:disabled { color: var(--text-secondary); cursor: default; opacity: .7; }
.recommendation-chips { margin-bottom: 19px; gap: 8px; }
.recommendation-layout { display: grid; grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr); grid-template-rows: repeat(2, minmax(0, 1fr)); gap: 20px; }
.recommendation-layout > :first-child { grid-row: span 2; display: grid; grid-template-rows: minmax(0, 1fr) auto; }
.recommendation-layout > :first-child :deep(.recommendation-photo), .recommendation-layout > :first-child.recommendation-placeholder > div { aspect-ratio: 16 / 9; }
.recommendation-layout > :not(:first-child) { display: grid; grid-template-columns: minmax(0, 39%) minmax(0, 1fr); }
.recommendation-layout > :not(:first-child) :deep(.recommendation-photo), .recommendation-layout > :not(:first-child).recommendation-placeholder > div { min-height: 135px; }
.recommendation-layout > :not(:first-child) :deep(.recommendation-copy) { display: flex; flex-direction: column; justify-content: center; padding: 14px 16px; }
.recommendation-layout > :not(:first-child) :deep(h3) { font-size: 17px; line-height: 1.42; letter-spacing: -0.01em; text-wrap: balance; }
.recommendation-layout > :first-child :deep(h3) { font-size: clamp(19px, 2vw, 24px); }
.recommendation-placeholder { background: var(--bg-page); border: 1px solid var(--border-light); border-radius: var(--radius-md); overflow: hidden; }
.recommendation-placeholder > div { background: var(--border-light); }
.recommendation-placeholder span { width: 62%; height: 13px; border-radius: 4px; background: var(--bg-subtle); margin: 24px 16px; }
.recommendation-layout > :first-child.recommendation-placeholder { padding-bottom: 44px; }
.recommendation-status { color: var(--text-secondary); }
@media (max-width: 1024px) {
  .recommendation-layout { grid-template-columns: repeat(2, minmax(0, 1fr)); grid-template-rows: auto; }
  .recommendation-layout > :first-child { grid-row: auto; grid-column: 1 / -1; }
  .recommendation-layout > :first-child :deep(.recommendation-photo), .recommendation-layout > :first-child.recommendation-placeholder > div { aspect-ratio: 5 / 2; }
  .recommendation-layout > :not(:first-child) { grid-template-columns: minmax(0, 40%) minmax(0, 1fr); }
}
@media (max-width: 680px) {
  .recommendation-layout { grid-template-columns: minmax(0, 1fr); }
  .recommendation-layout > :first-child :deep(.recommendation-photo), .recommendation-layout > :first-child.recommendation-placeholder > div { aspect-ratio: 16 / 9; }
}

/* 非对称杂志拼图网格 */
.mosaic-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  grid-auto-rows: 230px;
  gap: 18px;
}

.mosaic-card {
  position: relative;
  border-radius: 10px;
  overflow: hidden;
  cursor: pointer;
  background: #e6e2d8;
  border: 1px solid #e6e2d8;
}

.mosaic-card.featured {
  grid-column: span 2;
  grid-row: span 2;
}

.mosaic-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.55s var(--ease-out);
}

.mosaic-card:hover .mosaic-img {
  transform: scale(1.04);
}

.mosaic-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(28, 27, 24, 0.04) 35%, rgba(28, 27, 24, 0.78) 100%);
}

.mosaic-caption {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 20px 22px;
  color: #faf9f6;
}

.mosaic-meta {
  display: flex;
  justify-content: space-between;
  font-size: 0.78rem;
  color: rgba(250, 249, 246, 0.84);
  margin-bottom: 4px;
}

.mosaic-title {
  font-family: var(--font-serif);
  font-size: 1.25rem;
  font-weight: 600;
  margin-bottom: 4px;
}

.mosaic-card.featured .mosaic-title {
  font-size: 1.7rem;
  margin-bottom: 8px;
}

.mosaic-desc {
  font-size: 0.9rem;
  color: rgba(250, 249, 246, 0.88);
  line-height: 1.6;
  margin-bottom: 10px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.mosaic-price {
  font-size: 0.84rem;
  color: #f3d5b5;
  font-weight: 500;
}

/* 干净画册线路卡片 */
.album-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 24px;
}

.album-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  overflow: hidden;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  transition: border-color 0.2s ease, transform 0.2s ease;
}

.album-card:hover {
  border-color: #c8c2b4;
  transform: translateY(-2px);
}

.album-media {
  aspect-ratio: 4 / 3;
  overflow: hidden;
  background: #f3f1eb;
}

.album-media img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.5s var(--ease-out);
}

.album-card:hover .album-media img {
  transform: scale(1.04);
}

.album-body {
  padding: 18px 20px 20px;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.album-meta-line {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 0.8rem;
  color: #6f6c64;
  margin-bottom: 8px;
}

.meta-sep { color: #d8d3c8; }

.meta-rating {
  margin-left: auto;
  color: #b86b35;
  font-weight: 600;
}

.album-title {
  font-family: var(--font-serif);
  font-size: 1.12rem;
  font-weight: 600;
  color: #1c1b18;
  line-height: 1.4;
  margin-bottom: 8px;
}

.album-desc {
  font-size: 0.88rem;
  color: #6f6c64;
  line-height: 1.65;
  margin-bottom: 16px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  flex: 1;
}

.album-foot {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  padding-top: 14px;
  border-top: 1px solid #efece4;
}

.price-num {
  font-size: 1.25rem;
  font-weight: 700;
  color: #b86b35;
}

.price-unit {
  font-size: 0.8rem;
  color: #6f6c64;
  margin-left: 2px;
}

.album-link {
  font-size: 0.85rem;
  font-weight: 500;
  color: #1b4332;
}

/* 编辑式旅行理念横栏 */
.manifesto-section {
  background: #f3f1eb;
  border-top: 1px solid #e6e2d8;
  border-bottom: 1px solid #e6e2d8;
  padding: 68px 0;
}

.manifesto-head {
  max-width: 600px;
  margin-bottom: 36px;
}

.manifesto-head h2 {
  font-family: var(--font-serif);
  font-size: 1.8rem;
  color: #1c1b18;
  margin-bottom: 8px;
}

.manifesto-head p {
  font-size: 0.96rem;
  color: #6f6c64;
}

.manifesto-columns {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 28px;
  padding-bottom: 40px;
  margin-bottom: 40px;
  border-bottom: 1px solid #e6e2d8;
}

.manifesto-index {
  display: inline-block;
  font-family: var(--font-serif);
  font-size: 0.88rem;
  color: #b86b35;
  margin-bottom: 8px;
}

.manifesto-item h3 {
  font-family: var(--font-serif);
  font-size: 1.1rem;
  color: #1c1b18;
  margin-bottom: 8px;
}

.manifesto-item p {
  font-size: 0.9rem;
  color: #4a4842;
  line-height: 1.75;
}

.notes-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 22px;
}

.note-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 8px;
  padding: 22px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 16px;
}

.note-quote {
  font-size: 0.92rem;
  color: #4a4842;
  line-height: 1.75;
}

.note-author {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  font-size: 0.82rem;
  padding-top: 12px;
  border-top: 1px solid #efece4;
}

.note-author strong { color: #1c1b18; }
.note-author span { color: #6f6c64; }

/* 定制咨询引导 */
.bespoke-box {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 36px 40px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 28px;
}

.bespoke-copy h2 {
  font-family: var(--font-serif);
  font-size: 1.55rem;
  color: #1c1b18;
  margin-bottom: 8px;
}

.bespoke-copy p {
  font-size: 0.94rem;
  color: #6f6c64;
  max-width: 540px;
}

.bespoke-actions {
  display: flex;
  gap: 12px;
  flex-shrink: 0;
}

/* 骨架屏 & 空态 */
.skeleton-tile {
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid #e6e2d8;
}
.skeleton-tile.featured { grid-column: span 2; grid-row: span 2; }
.skeleton-tile .skeleton-cover { width: 100%; height: 100%; }

.skeleton-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  overflow: hidden;
}
.skeleton-card .skeleton-cover { aspect-ratio: 4 / 3; }
.skeleton-body { padding: 18px; display: flex; flex-direction: column; gap: 10px; }
.skeleton-line { height: 16px; border-radius: 4px; }
.w-50 { width: 50%; }
.w-80 { width: 80%; }

.inline-empty {
  text-align: center;
  padding: 40px 20px;
  color: #6f6c64;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

@media (max-width: 1024px) {
  .mosaic-grid {
    grid-template-columns: repeat(2, 1fr);
    grid-auto-rows: 220px;
  }
  .mosaic-card.featured {
    grid-column: span 2;
    grid-row: span 1;
  }
  .album-grid,
  .manifesto-columns,
  .notes-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .bespoke-box {
    flex-direction: column;
    align-items: flex-start;
    padding: 28px;
  }
}

@media (max-width: 680px) {
  .hero-section { height: auto; min-height: 500px; }
  .hero-overlay { position: relative; padding: 220px 0 28px; }
  .hero-track { position: absolute; inset: 0; }
  .hero-title { font-size: clamp(1.4rem, 7vw, 2.1rem); }
  .hero-subtitle { font-size: 0.92rem; }
  .hero-quick-links { gap: 10px 14px; }
  .quick-text-link { padding: 8px 0; }
  .hero-search-bar {
    flex-direction: column;
    padding: 10px;
  }
  .hero-search-field,
  .hero-search-btn { width: 100%; }
  .mosaic-grid,
  .album-grid,
  .manifesto-columns,
  .notes-grid {
    grid-template-columns: 1fr;
  }
  .mosaic-card.featured { grid-column: span 1; }
  .section-head {
    flex-direction: column;
    align-items: flex-start;
  }
}

@media (prefers-reduced-motion: reduce) {
  .hero-track { transition: none; }
  .quick-text-link { transition: none; }
}
</style>
