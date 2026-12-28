<template>
  <div class="tour-detail-page">
    <!-- 骨架屏 -->
    <div v-if="loading" class="skeleton-page">
      <div class="skeleton-hero skeleton-shimmer"></div>
      <div class="container skeleton-body">
        <div class="skeleton-line w-40 skeleton-shimmer"></div>
        <div class="skeleton-line w-90 skeleton-shimmer"></div>
        <div class="skeleton-line w-70 skeleton-shimmer"></div>
      </div>
    </div>

    <!-- 线路详情 -->
    <div v-else-if="tour" class="detail-container">
      <!-- Hero 大图 -->
      <section class="hero-section">
        <img :src="tour.image" :alt="tour.title" class="hero-bg" @error="handleImageError" />
        <div class="hero-scrim"></div>
        <div class="hero-content container">
          <div class="hero-top-row">
            <div class="hero-badges">
              <span class="pill-badge primary">{{ tour.duration }}</span>
              <span class="pill-badge">
                <Icon name="star-filled" :size="14" color="#f59e0b" />
                {{ tour.rating.toFixed(1) }} 分
              </span>
              <span class="pill-badge">
                <Icon name="users" :size="14" />
                {{ tour.sales > 0 ? `已售 ${tour.sales} 份` : formatGroupSize(tour.groupSize, '人精品团') }}
              </span>
            </div>
            <div class="hero-actions">
              <CompareToggle :tour="tour" scene="tour_detail" variant="pill" />
              <button
                type="button"
                :class="['fav-hero-btn', { active: isTourFavorited }]"
                :aria-label="isTourFavorited ? '取消收藏线路' : '收藏线路'"
                :aria-pressed="isTourFavorited"
                @click="handleToggleFavorite"
              >
                <Icon name="heart" :size="17" :filled="isTourFavorited" />
                <span>{{ isTourFavorited ? '已加入心愿单' : '收藏线路' }}</span>
              </button>
            </div>
          </div>
          <h1 class="tour-title">{{ tour.title }}</h1>
          <div v-if="tour.tags.length > 0" class="hero-tags">
            <span v-for="tag in tour.tags" :key="tag" class="hero-tag"># {{ tag }}</span>
          </div>
        </div>
      </section>

      <!-- 主体两栏 -->
      <section class="content-section">
        <div class="container">
          <div class="detail-layout">
            <!-- 左侧详情流 -->
            <div class="detail-main">
              <!-- 亮点简介 -->
              <div class="content-block">
                <h2 class="block-title">行程亮点与简介</h2>
                <p class="tour-description">{{ tour.description }}</p>
                <div v-if="tour.highlights.length > 0" class="highlights-grid">
                  <div v-for="hl in tour.highlights" :key="hl" class="highlight-item">
                    <Icon name="check-circle" :size="18" color="#0f766e" />
                    <span>{{ hl }}</span>
                  </div>
                </div>
              </div>

              <!-- 近 6 个月价格与人气走势 -->
              <div class="chart-wrap">
                <TrendChart
                  title="近 6 个月价格与人气走势"
                  subtitle="参考过去半年不同月份的价格与报名热度变化"
                  :labels="priceTrend.labels"
                  :primary-data="priceTrend.prices"
                  primary-label="参考均价"
                  primary-prefix="¥"
                  :secondary-data="priceTrend.popularity"
                  secondary-label="人气指数"
                  secondary-unit="分"
                  :highlights="priceTrendHighlights"
                  :annotations="priceTrendAnnotations"
                />
              </div>

              <!-- 多日行程时间轴 -->
              <div class="content-block">
                <h2 class="block-title">多日行程安排</h2>
                <div v-if="itineraryList.length > 0" class="timeline">
                  <div v-for="(item, idx) in itineraryList" :key="idx" class="timeline-item">
                    <div class="timeline-marker">
                      <span class="day-badge">D{{ item.dayNumber || idx + 1 }}</span>
                      <span v-if="idx < itineraryList.length - 1" class="timeline-line"></span>
                    </div>
                    <div class="timeline-card">
                      <div class="timeline-head">
                        <span class="timeline-day-label">{{ item.day }}</span>
                        <h3>{{ item.title }}</h3>
                      </div>
                      <p class="timeline-desc">{{ item.content }}</p>
                      <div v-if="item.meals || item.accommodation" class="timeline-extras">
                        <span v-if="item.meals" class="extra-chip">🍽 餐饮：{{ item.meals }}</span>
                        <span v-if="item.accommodation" class="extra-chip">🏨 住宿：{{ item.accommodation }}</span>
                      </div>
                    </div>
                  </div>
                </div>
                <p v-else class="muted-note">行程明细将由旅行顾问根据您的出发日期确认发送。</p>
              </div>

              <!-- 费用包含与不含 -->
              <div class="content-block">
                <h2 class="block-title">费用说明</h2>
                <div class="fee-grid">
                  <div class="fee-box includes">
                    <h3><Icon name="check-circle" :size="18" color="#10b981" /> 费用包含</h3>
                    <ul v-if="tour.includes.length > 0">
                      <li v-for="(item, idx) in tour.includes" :key="idx">{{ item }}</li>
                    </ul>
                    <p v-else class="muted-note">包含行程所列住宿、当地交通、首道景点门票及领队服务。</p>
                  </div>
                  <div class="fee-box excludes">
                    <h3><Icon name="info" :size="18" color="#f97316" /> 费用不含</h3>
                    <ul v-if="tour.excludes.length > 0">
                      <li v-for="(item, idx) in tour.excludes" :key="idx">{{ item }}</li>
                    </ul>
                    <p v-else class="muted-note">不含往返大交通、单房差、个人消费及不可抗力产生的额外费用。</p>
                  </div>
                </div>
              </div>

              <!-- 在线咨询（完整保留首轮已验收 InquiryForm 及 401/草稿恢复逻辑） -->
              <div class="content-block inquiry-block">
                <div class="inquiry-block-head">
                  <div>
                    <h2 class="block-title">在线咨询</h2>
                    <p class="muted-note">对行程、团期或定制需求有疑问？提交咨询后顾问将尽快联系您。</p>
                  </div>
                </div>
                <InquiryForm
                  v-if="tourInquiryId"
                  :key="tourInquiryId"
                  source="tour_detail"
                  :source-id="tourInquiryId"
                  :source-label="tour.title"
                />
              </div>
            </div>

            <!-- 右侧悬浮预订栏 -->
            <aside class="detail-sidebar">
              <div id="booking" class="booking-card sticky-card">
                <div class="booking-price-head">
                  <div>
                    <span class="price-prefix">¥</span>
                    <span class="price-big">{{ tour.price }}</span>
                    <span class="price-unit">/ 成人起</span>
                  </div>
                  <span class="child-price-note">儿童 ¥{{ tour.childPrice }}/人</span>
                </div>

                <form class="booking-form" novalidate @submit.prevent="submitOrder">
                  <div class="field-group">
                    <label for="booking-date">出发日期 <span>*</span></label>
                    <DatePicker
                      id="booking-date"
                      v-model="bookingForm.departureDate"
                      :min="minDepartureDate"
                      aria-label="出发日期"
                      required
                    />
                  </div>

                  <div class="counter-grid">
                    <div class="counter-box">
                      <span class="counter-label">成人</span>
                      <div class="stepper">
                        <button type="button" :disabled="bookingForm.adultCount <= 1" @click="bookingForm.adultCount--">−</button>
                        <span>{{ bookingForm.adultCount }}</span>
                        <button type="button" :disabled="bookingForm.adultCount >= 20" @click="bookingForm.adultCount++">+</button>
                      </div>
                    </div>
                    <div class="counter-box">
                      <span class="counter-label">儿童</span>
                      <div class="stepper">
                        <button type="button" :disabled="bookingForm.childCount <= 0" @click="bookingForm.childCount--">−</button>
                        <span>{{ bookingForm.childCount }}</span>
                        <button type="button" :disabled="bookingForm.childCount >= 20" @click="bookingForm.childCount++">+</button>
                      </div>
                    </div>
                  </div>

                  <div class="field-group">
                    <label for="booking-contact">联系人姓名 <span>*</span></label>
                    <input
                      id="booking-contact"
                      v-model="bookingForm.contactName"
                      type="text"
                      placeholder="请输入联系人姓名"
                      maxlength="50"
                      required
                    />
                  </div>

                  <div class="field-group">
                    <label for="booking-phone">联系电话 <span>*</span></label>
                    <input
                      id="booking-phone"
                      v-model="bookingForm.contactPhone"
                      type="tel"
                      placeholder="请输入 11 位手机号"
                      maxlength="20"
                      required
                    />
                  </div>

                  <div class="field-group">
                    <label for="booking-remark">备注（选填）</label>
                    <textarea
                      id="booking-remark"
                      v-model="bookingForm.remark"
                      rows="2"
                      maxlength="300"
                      placeholder="如房间要求、忌口或接机航班号"
                    ></textarea>
                  </div>

                  <div class="price-summary">
                    <div class="summary-row">
                      <span>成人 × {{ bookingForm.adultCount }}</span>
                      <span>¥{{ adultSubtotal }}</span>
                    </div>
                    <div v-if="bookingForm.childCount > 0" class="summary-row">
                      <span>儿童 × {{ bookingForm.childCount }}</span>
                      <span>¥{{ childSubtotal }}</span>
                    </div>
                    <div class="summary-total">
                      <span>预估总价</span>
                      <strong>¥{{ estimatedTotal }}</strong>
                    </div>
                  </div>

                  <p v-if="bookingError" class="booking-error" role="alert">{{ bookingError }}</p>

                  <Button
                    type="primary"
                    size="large"
                    native-type="submit"
                    class="submit-booking-btn"
                    :loading="bookingSubmitting"
                    :disabled="bookingSubmitting"
                  >
                    {{ bookingSubmitting ? '正在提交订单...' : '立即预订' }}
                  </Button>

                  <a href="#inquiry" class="jump-inquiry-link">有疑问？先提交在线咨询 →</a>
                </form>
              </div>

            </aside>
          </div>
        </div>
      </section>
      <SimilarInspiration :key="tourId" :id="tourId" target-type="tour" />
    </div>

    <!-- 错误 / 不存在态 -->
    <div v-else class="container not-found">
      <Icon name="search" :size="56" color="#94a3b8" />
      <h2>{{ errorMessage || '未找到该旅游线路' }}</h2>
      <div class="not-found-actions">
        <Button type="primary" @click="fetchTourDetail">重新加载</Button>
        <Button @click="router.push('/tours')">返回线路列表</Button>
      </div>
    </div>

    <!-- 下单成功弹窗 -->
    <div v-if="orderSuccessModal.visible" class="modal-overlay" @click.self="closeSuccessModal">
      <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="order-success-title">
        <div class="modal-icon">
          <Icon name="check-circle" :size="48" color="#10b981" />
        </div>
        <h3 id="order-success-title">{{ orderSuccessModal.paid ? '支付成功！' : '预订成功！' }}</h3>
        <p class="modal-desc">
          {{ orderSuccessModal.paid ? '您的订单已完成模拟支付，祝您旅途愉快！' : '您的订单已创建成功，请尽快完成支付以锁定名额。' }}
        </p>
        <div class="modal-order-box">
          <div class="order-meta-row">
            <span>订单编号</span>
            <strong>{{ orderSuccessModal.orderNo }}</strong>
          </div>
          <div class="order-meta-row">
            <span>订单金额</span>
            <strong class="accent">¥{{ orderSuccessModal.totalAmount }}</strong>
          </div>
          <div class="order-meta-row">
            <span>出发日期</span>
            <strong>{{ orderSuccessModal.departureDate }}</strong>
          </div>
        </div>
        <div class="modal-actions">
          <Button
            v-if="!orderSuccessModal.paid && orderSuccessModal.orderId"
            type="primary"
            :loading="payingNow"
            @click="handleImmediatePay"
          >
            {{ payingNow ? '支付处理中...' : '立即去支付' }}
          </Button>
          <Button :type="orderSuccessModal.paid ? 'primary' : 'default'" @click="goToMyOrders">
            查看我的订单
          </Button>
          <Button type="text" @click="closeSuccessModal">留在当前页</Button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/** 线路详情组合行程、预订、咨询和相似线路。无 Props 或 Emits，路由 ID 决定当前线路。 */
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import InquiryForm from '@/components/InquiryForm.vue'
import TrendChart from '@/components/TrendChart.vue'
import CompareToggle from '@/components/CompareToggle.vue'
import SimilarInspiration from '@/components/SimilarInspiration.vue'
import { buildTourPriceTrend } from '@/utils/trends'
import { isFavorite, toggleFavorite } from '@/utils/favorites'
import {
  bookingHash,
  clearAuthSession,
  hasActiveSession,
  inquirySourceId
} from '@/router/inquiryReturn'
import { orderApi, reportRecommendationEvent, tourApi } from '@/api'
import { Button, DatePicker, Icon } from '@/components/ui'
import { Message } from '@/utils/message'
import { requestErrorMessage } from '@/utils/requestError'
import { handleImageError } from '@/utils/media'
import { addCalendarDays, formatCalendarDate, isSelectableDate } from '@/utils/calendarDate'
import {
  extractListAndTotal,
  formatGroupSize,
  normalizeItinerary,
  normalizeOrder,
  normalizeTour
} from '@/utils/normalize'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const errorMessage = ref('')
const tour = ref(null)
const extraItinerary = ref([])
const favVersion = ref(0)

const isTourFavorited = computed(() => {
  void favVersion.value
  return tour.value ? isFavorite('tours', tour.value.id) : false
})

const syncFavorites = () => {
  favVersion.value++
}

const handleToggleFavorite = () => {
  if (tour.value?.id == null) return
  const added = toggleFavorite('tours', tour.value)
  favVersion.value++
  Message.success(added ? `已将「${tour.value.title}」加入心愿收藏` : `已取消收藏「${tour.value.title}」`)
}

const priceTrend = computed(() => buildTourPriceTrend(tour.value?.price, tour.value?.rating))

const priceTrendHighlights = computed(() => [
  { tone: 'teal', text: `性价比低谷：${priceTrend.value.lowLabel}` },
  { tone: 'gold', text: `旺季高点：${priceTrend.value.highLabel}` }
])

const priceTrendAnnotations = computed(() => [
  { index: priceTrend.value.lowIdx, label: '性价比低谷', series: 'primary', tone: 'teal' },
  { index: priceTrend.value.highIdx, label: '旺季高点', series: 'primary', tone: 'gold' }
])

const tourId = computed(() => route.name === 'TourDetail' ? inquirySourceId(route.params.id) : null)
const tourInquiryId = computed(() => inquirySourceId(route.params.id))

const itineraryList = computed(() => {
  if (tour.value?.itinerary?.length > 0) return tour.value.itinerary
  return extraItinerary.value
})

const bookingToday = new Date()
const minDepartureDate = formatCalendarDate(bookingToday)

const bookingForm = reactive({
  departureDate: formatCalendarDate(addCalendarDays(bookingToday, 3)),
  adultCount: 1,
  childCount: 0,
  contactName: '',
  contactPhone: '',
  remark: ''
})

const bookingSubmitting = ref(false)
const bookingError = ref('')
const payingNow = ref(false)

const orderSuccessModal = reactive({
  visible: false,
  orderId: null,
  orderNo: '',
  totalAmount: 0,
  departureDate: '',
  paid: false
})

const adultSubtotal = computed(() => Number(((tour.value?.price || 0) * bookingForm.adultCount).toFixed(2)))
const childSubtotal = computed(() => Number(((tour.value?.childPrice || 0) * bookingForm.childCount).toFixed(2)))
const estimatedTotal = computed(() => Number((adultSubtotal.value + childSubtotal.value).toFixed(2)))

const redirectToLoginForBooking = () => {
  clearAuthSession()
  const redirect = tourInquiryId.value ? `/tour/${tourInquiryId.value}${bookingHash}` : ''
  router.replace({
    name: 'Login',
    query: redirect ? { redirect } : {}
  })
}

const validateBooking = () => {
  bookingError.value = ''
  if (!bookingForm.departureDate) {
    bookingError.value = '请选择出发日期'
    return false
  }
  if (!isSelectableDate(bookingForm.departureDate, minDepartureDate)) {
    bookingError.value = '请选择今天或之后的出发日期'
    return false
  }
  if (bookingForm.adultCount < 1) {
    bookingError.value = '至少需要 1 位成人出行'
    return false
  }
  const name = bookingForm.contactName.trim()
  if (!name) {
    bookingError.value = '请填写联系人姓名'
    return false
  }
  const phone = bookingForm.contactPhone.trim()
  const digits = phone.replace(/\D/g, '').length
  if (!phone || !/^\+?[0-9 ()-]+$/.test(phone) || digits < 7 || digits > 15) {
    bookingError.value = '请输入有效的联系电话'
    return false
  }
  return true
}

const submitOrder = async () => {
  if (bookingSubmitting.value || !tour.value) return
  if (!validateBooking()) return

  if (!hasActiveSession()) {
    Message.warning('请先登录后再提交预订')
    redirectToLoginForBooking()
    return
  }

  bookingSubmitting.value = true
  bookingError.value = ''
  try {
    const payload = {
      tourId: tour.value.id,
      departureDate: bookingForm.departureDate,
      adultCount: bookingForm.adultCount,
      childCount: bookingForm.childCount,
      contactName: bookingForm.contactName.trim(),
      contactPhone: bookingForm.contactPhone.trim(),
      remark: bookingForm.remark.trim()
    }
    const res = await orderApi.createOrder(payload, { silent: true })
    const normalized = normalizeOrder(res || {})

    orderSuccessModal.orderId = normalized.id || null
    orderSuccessModal.orderNo = normalized.orderNo || `GB${Date.now()}`
    orderSuccessModal.totalAmount = normalized.totalAmount || estimatedTotal.value
    orderSuccessModal.departureDate = normalized.departureDate || bookingForm.departureDate
    orderSuccessModal.paid = normalized.status === 1
    orderSuccessModal.visible = true

    Message.success('订单创建成功！')
  } catch (error) {
    const status = error?.response?.status || error?.code
    if (status === 401) {
      Message.warning('登录已过期，请重新登录后完成预订')
      redirectToLoginForBooking()
      return
    }
    bookingError.value = requestErrorMessage(error, '提交订单失败，请稍后重试')
  } finally {
    bookingSubmitting.value = false
  }
}

const handleImmediatePay = async () => {
  if (payingNow.value || !orderSuccessModal.orderId) return
  payingNow.value = true
  try {
    await orderApi.payOrder(orderSuccessModal.orderId, { silent: true })
    orderSuccessModal.paid = true
    Message.success('模拟支付成功！')
  } catch (error) {
    const status = error?.response?.status || error?.code
    if (status === 401) {
      closeSuccessModal()
      redirectToLoginForBooking()
      return
    }
    Message.error(requestErrorMessage(error, '支付失败，请前往我的订单重试'))
  } finally {
    payingNow.value = false
  }
}

const goToMyOrders = () => {
  closeSuccessModal()
  router.push({ path: '/profile', query: { tab: 'orders' } })
}

const closeSuccessModal = () => {
  orderSuccessModal.visible = false
}

let detailRequest

const fetchItinerary = async (id, signal) => {
  try {
    const data = await tourApi.getTourItinerary(id, { signal })
    if (signal.aborted) return
    const { list } = extractListAndTotal(data)
    extraItinerary.value = normalizeItinerary(list.length ? list : data)
  } catch {
    if (!signal.aborted) extraItinerary.value = []
  }
}

const fetchTourDetail = async () => {
  detailRequest?.abort()
  const id = tourId.value
  if (!id) {
    tour.value = null
    loading.value = false
    return
  }
  const controller = new AbortController()
  detailRequest = controller
  const { signal } = controller
  loading.value = true
  errorMessage.value = ''
  extraItinerary.value = []
  try {
    const data = await tourApi.getTourDetail(id, { silent: true, signal })
    if (signal.aborted) return
    tour.value = data?.id != null ? normalizeTour(data) : null
    if (tour.value && !tour.value.itinerary.length) await fetchItinerary(id, signal)
  } catch (error) {
    if (signal.aborted) return
    errorMessage.value = requestErrorMessage(error, '加载旅游产品详情失败')
    tour.value = null
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

// 详情路由复用同一个组件，ID 变化只上报一次浏览，并取消旧线路请求。
watch(tourId, id => {
  if (id) void reportRecommendationEvent({
    targetType: 'tour', targetId: id, actionType: 'view', sourceScene: 'tour_detail'
  })
  void fetchTourDetail()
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
.tour-detail-page {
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
}

.hero-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(15, 23, 42, 0.22) 0%, rgba(15, 23, 42, 0.82) 100%);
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

.hero-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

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

.chart-wrap {
  margin-bottom: 24px;
}

.pill-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.16);
  backdrop-filter: blur(8px);
  font-size: 0.85rem;
  font-weight: 600;
}

.pill-badge.primary {
  background: rgba(15, 118, 110, 0.92);
}

.tour-title {
  font-size: clamp(1.9rem, 3.8vw, 3rem);
  font-weight: 800;
  margin-bottom: 12px;
  line-height: 1.22;
}

.hero-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.hero-tag {
  font-size: 0.84rem;
  color: #ccfbf1;
  background: rgba(15, 118, 110, 0.38);
  padding: 4px 12px;
  border-radius: var(--radius-pill);
}

/* 主体布局 */
.content-section {
  padding: 36px 0 64px;
}

.detail-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.65fr) minmax(340px, 1fr);
  gap: 28px;
  align-items: start;
}

.content-block {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 26px;
  margin-bottom: 22px;
}

.block-title {
  font-family: var(--font-serif);
  font-size: 1.32rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 16px;
}

.tour-description {
  font-size: 1rem;
  line-height: 1.8;
  color: var(--text-regular);
  margin-bottom: 18px;
}

.highlights-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.highlight-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  background: var(--brand-primary-soft);
  border-radius: var(--radius-sm);
  color: var(--text-primary);
  font-weight: 500;
}

/* 多日行程时间轴 */
.timeline {
  display: flex;
  flex-direction: column;
}

.timeline-item {
  display: flex;
  gap: 18px;
}

.timeline-marker {
  display: flex;
  flex-direction: column;
  align-items: center;
  flex-shrink: 0;
}

.day-badge {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: #1b4332;
  color: #faf9f6;
  font-weight: 700;
  font-size: 0.84rem;
  display: flex;
  align-items: center;
  justify-content: center;
}

.timeline-line {
  width: 2px;
  flex: 1;
  min-height: 28px;
  background: #d8d3c8;
  margin: 6px 0;
}

.timeline-card {
  flex: 1;
  background: var(--bg-page);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 18px 20px;
  margin-bottom: 18px;
}

.timeline-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.timeline-day-label {
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--brand-primary);
  background: var(--brand-primary-soft);
  padding: 2px 10px;
  border-radius: var(--radius-pill);
}

.timeline-head h3 {
  font-size: 1.05rem;
  color: var(--text-primary);
}

.timeline-desc {
  color: var(--text-regular);
  font-size: 0.94rem;
  line-height: 1.7;
  white-space: pre-line;
}

.timeline-extras {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--border-light);
}

.extra-chip {
  font-size: 0.82rem;
  color: var(--text-secondary);
}

/* 费用说明 */
.fee-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 18px;
}

.fee-box {
  background: var(--bg-page);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 20px;
}

.fee-box h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 1.05rem;
  margin-bottom: 12px;
}

.fee-box ul {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.fee-box li {
  position: relative;
  padding-left: 18px;
  font-size: 0.92rem;
  color: var(--text-regular);
}

.fee-box.includes li::before {
  content: '✓';
  position: absolute;
  left: 0;
  color: var(--success-color);
  font-weight: 700;
}

.fee-box.excludes li::before {
  content: '×';
  position: absolute;
  left: 0;
  color: var(--brand-accent);
  font-weight: 700;
}

.muted-note {
  font-size: 0.9rem;
  color: var(--text-secondary);
}

.inquiry-block-head {
  margin-bottom: 16px;
}

.inquiry-block-head .block-title {
  margin-bottom: 6px;
}

/* 右侧悬浮预订栏 */
.sticky-card {
  position: sticky;
  top: 88px;
}

.booking-card,
.sidebar-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 24px;
  margin-bottom: 22px;
}

.booking-price-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  padding-bottom: 16px;
  margin-bottom: 18px;
  border-bottom: 1px solid var(--border-lighter);
}

.price-prefix {
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--brand-accent);
}

.price-big {
  font-size: 2rem;
  font-weight: 800;
  color: var(--brand-accent);
}

.price-unit {
  font-size: 0.85rem;
  color: var(--text-secondary);
  margin-left: 4px;
}

.child-price-note {
  font-size: 0.82rem;
  color: var(--text-secondary);
  background: var(--brand-accent-soft);
  color: var(--brand-accent);
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  font-weight: 600;
}

.booking-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.field-group label {
  display: block;
  font-size: 0.86rem;
  font-weight: 600;
  color: var(--text-regular);
  margin-bottom: 6px;
}

.field-group label span {
  color: var(--danger-color);
}

.field-group input,
.field-group textarea {
  width: 100%;
  border: 1px solid var(--border-base);
  border-radius: var(--radius-sm);
  padding: 9px 12px;
  font: inherit;
  font-size: 0.92rem;
  color: var(--text-primary);
  outline: none;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.field-group input:focus,
.field-group textarea:focus {
  border-color: var(--brand-primary);
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.12);
}

.counter-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.counter-box {
  background: var(--bg-page);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
  padding: 10px 12px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.counter-label {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-regular);
}

.stepper {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.stepper button {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  border: 1px solid var(--border-base);
  background: #fff;
  cursor: pointer;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.stepper button:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.price-summary {
  background: var(--bg-page);
  border-radius: var(--radius-sm);
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.summary-row {
  display: flex;
  justify-content: space-between;
  font-size: 0.86rem;
  color: var(--text-secondary);
}

.summary-total {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  padding-top: 8px;
  margin-top: 4px;
  border-top: 1px solid var(--border-light);
  font-weight: 700;
}

.summary-total strong {
  font-size: 1.45rem;
  color: var(--brand-accent);
}

.booking-error {
  padding: 9px 12px;
  border-radius: var(--radius-sm);
  background: #fef2f2;
  color: #b91c1c;
  font-size: 0.86rem;
}

.submit-booking-btn {
  width: 100%;
  border-radius: var(--radius-pill);
}

.jump-inquiry-link {
  display: block;
  text-align: center;
  font-size: 0.86rem;
  color: var(--brand-primary);
  font-weight: 600;
  margin-top: 2px;
}

/* 侧栏相关推荐 */
.side-list-title {
  font-size: 1.08rem;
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
  font-size: 0.92rem;
  margin-bottom: 2px;
}

.related-dur {
  display: block;
  font-size: 0.78rem;
  color: var(--text-secondary);
}

.related-price {
  font-size: 0.88rem;
  font-weight: 700;
  color: var(--brand-accent);
}

/* 弹窗 */
.modal-overlay {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.56);
  backdrop-filter: blur(4px);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2000;
  padding: 20px;
}

.modal-card {
  background: #fff;
  border-radius: var(--radius-lg);
  padding: 32px 28px;
  width: 100%;
  max-width: 440px;
  text-align: center;
  box-shadow: var(--shadow-lg);
}

.modal-icon {
  margin-bottom: 12px;
}

.modal-card h3 {
  font-size: 1.4rem;
  font-weight: 800;
  margin-bottom: 8px;
}

.modal-desc {
  color: var(--text-secondary);
  font-size: 0.92rem;
  margin-bottom: 20px;
}

.modal-order-box {
  background: var(--bg-page);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 14px 16px;
  margin-bottom: 22px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.order-meta-row {
  display: flex;
  justify-content: space-between;
  font-size: 0.9rem;
}

.order-meta-row span { color: var(--text-secondary); }
.order-meta-row strong.accent { color: var(--brand-accent); font-size: 1.08rem; }

.modal-actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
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
  .detail-layout { grid-template-columns: 1fr; }
  .sticky-card { position: static; }
}

@media (max-width: 640px) {
  .highlights-grid,
  .fee-grid {
    grid-template-columns: 1fr;
  }
}
</style>
