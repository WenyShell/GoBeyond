<template>
  <div class="profile-page">
    <div class="container">
      <!-- 顶部 4 张旅行统计概览卡 -->
      <section class="stats-overview">
        <button type="button" class="stat-card" @click="switchTab('orders')">
          <div class="stat-icon teal"><Icon name="document" :size="22" color="#0f766e" /></div>
          <div class="stat-meta">
            <span class="stat-label">累计订单</span>
            <strong class="stat-value">{{ orderTrend.totalCount }} <small>单</small></strong>
          </div>
        </button>

        <button type="button" class="stat-card" @click="switchTab('orders')">
          <div class="stat-icon gold"><Icon name="money" :size="22" color="#d97706" /></div>
          <div class="stat-meta">
            <span class="stat-label">累计消费</span>
            <strong class="stat-value">¥{{ orderTrend.totalSpend }}</strong>
          </div>
        </button>

        <button type="button" class="stat-card" @click="switchTab('inquiries')">
          <div class="stat-icon teal"><Icon name="message" :size="22" color="#0f766e" /></div>
          <div class="stat-meta">
            <span class="stat-label">咨询记录</span>
            <strong class="stat-value">{{ inquiries.length }} <small>条</small></strong>
          </div>
        </button>

        <button type="button" class="stat-card" @click="switchTab('favorites')">
          <div class="stat-icon rose"><Icon name="heart" :size="22" filled color="#e11d48" /></div>
          <div class="stat-meta">
            <span class="stat-label">心愿收藏</span>
            <strong class="stat-value">{{ favoritesCount }} <small>项</small></strong>
          </div>
        </button>
      </section>

      <!-- 近 6 个月消费与订单趋势双曲线图 -->
      <section class="trend-overview">
        <TrendChart
          v-if="orderTrend.hasOrders"
          title="近 6 个月消费与订单趋势"
          subtitle="按月汇总近半年订单数量与有效消费金额"
          :labels="orderTrend.labels"
          :primary-data="orderTrend.spendSeries"
          primary-label="月度消费"
          primary-prefix="¥"
          :secondary-data="orderTrend.countSeries"
          secondary-label="订单数量"
          secondary-unit="单"
        />
        <div v-else-if="!loadingOrders" class="trend-empty-card">
          <div class="trend-empty-copy">
            <h3>还没有订单记录</h3>
            <p>下单后这里会自动按月汇总近 6 个月的消费与出行次数。</p>
          </div>
          <Button type="primary" @click="router.push('/tours')">浏览在售线路</Button>
        </div>
      </section>

      <div class="profile-layout">
        <!-- 左侧用户卡片与导航 -->
        <aside class="profile-sidebar">
          <div class="user-card">
            <div class="avatar-wrapper" @click="switchTab('profile')">
              <img
                v-if="userInfo.avatar && !avatarBroken"
                :src="userInfo.avatar"
                alt="用户头像"
                class="avatar-img"
                @error="handleAvatarError"
              />
              <div v-else class="avatar-placeholder">{{ avatarInitial }}</div>
            </div>
            <h2 class="display-name">{{ userInfo.nickname || userInfo.realName || userInfo.username || '旅行家' }}</h2>
            <p class="display-sub">{{ userInfo.email || userInfo.phone || '欢迎回到 GoBeyond' }}</p>
          </div>

          <nav class="sidebar-nav" aria-label="个人中心导航">
            <button
              v-for="tab in navTabs"
              :key="tab.key"
              type="button"
              :class="['nav-btn', { active: activeTab === tab.key }]"
              @click="switchTab(tab.key)"
            >
              <Icon :name="tab.icon" :size="18" />
              <span>{{ tab.label }}</span>
              <span v-if="tab.badge > 0" class="nav-badge">{{ tab.badge }}</span>
            </button>
          </nav>
        </aside>

        <!-- 右侧内容面板 -->
        <section class="profile-main">
          <!-- Tab 1: 我的订单 -->
          <div v-if="activeTab === 'orders'" class="panel-card">
            <div class="panel-head">
              <div>
                <h2>我的订单</h2>
                <p>点击订单卡片可展开完整明细，点击线路标题直达详情页</p>
              </div>
              <Button size="small" @click="fetchOrders">刷新</Button>
            </div>

            <div class="status-pills">
              <button
                v-for="st in orderStatusTabs"
                :key="st.value"
                type="button"
                :class="['pill-btn', { active: selectedOrderStatus === st.value }]"
                @click="selectedOrderStatus = st.value"
              >
                {{ st.label }}
              </button>
            </div>

            <div v-if="loadingOrders" class="list-skeleton">
              <div v-for="i in 3" :key="i" class="order-skeleton skeleton-shimmer"></div>
            </div>

            <div v-else-if="ordersError" class="state-box">
              <Icon name="error" :size="38" color="#ef4444" />
              <p>{{ ordersError }}</p>
              <Button type="primary" size="small" @click="fetchOrders">重新加载</Button>
            </div>

            <div v-else-if="filteredOrders.length === 0" class="state-box">
              <Icon name="document" :size="40" color="#9a968c" />
              <h3>暂无相关订单</h3>
              <p>目前没有这一状态的订单，可以先看看在售线路。</p>
              <Button type="primary" @click="router.push('/tours')">查看线路</Button>
            </div>

            <div v-else class="orders-list">
              <article
                v-for="order in filteredOrders"
                :key="order.id"
                :class="['order-card', { expanded: isOrderExpanded(order.id) }]"
              >
                <div class="order-header" @click="toggleOrderExpand(order.id)">
                  <div class="order-no-wrap">
                    <span class="order-no">订单号：{{ order.orderNo }}</span>
                    <span class="order-date">{{ formatDateTime(order.createTime) }}</span>
                  </div>
                  <div class="order-head-right">
                    <span :class="['status-badge', `st-${order.status}`]">
                      {{ getOrderStatusText(order.status) }}
                    </span>
                    <Icon
                      :name="isOrderExpanded(order.id) ? 'chevron-up' : 'chevron-down'"
                      :size="16"
                      color="#94a3b8"
                    />
                  </div>
                </div>

                <div class="order-body" @click="toggleOrderExpand(order.id)">
                  <img
                    :src="order.tourImage"
                    :alt="order.tourTitle"
                    class="order-thumb"
                    @error="handleImageError"
                    @click.stop="order.tourId && router.push(`/tour/${order.tourId}`)"
                  />
                  <div class="order-info">
                    <h4
                      class="order-title"
                      :class="{ clickable: Boolean(order.tourId) }"
                      @click.stop="order.tourId && router.push(`/tour/${order.tourId}`)"
                    >
                      {{ order.tourTitle }}
                    </h4>
                    <div class="order-meta">
                      <span><Icon name="calendar" :size="14" /> 出发：{{ order.departureDate }}</span>
                      <span><Icon name="users" :size="14" /> {{ order.adultCount }}成人{{ order.childCount ? ` ${order.childCount}儿童` : '' }}</span>
                    </div>
                  </div>
                  <div class="order-price-col">
                    <span class="price-label">实付金额</span>
                    <strong class="price-val">¥{{ order.totalAmount }}</strong>
                  </div>
                </div>

                <!-- 展开完整明细 -->
                <div v-if="isOrderExpanded(order.id)" class="order-detail-drawer">
                  <div class="detail-grid">
                    <div><span>订单编号</span><strong>{{ order.orderNo }}</strong></div>
                    <div><span>出发日期</span><strong>{{ order.departureDate }}</strong></div>
                    <div><span>出行人数</span><strong>{{ order.adultCount }} 成人 / {{ order.childCount }} 儿童</strong></div>
                    <div><span>联系人</span><strong>{{ order.contactName || '-' }}</strong></div>
                    <div><span>联系电话</span><strong>{{ order.contactPhone || '-' }}</strong></div>
                    <div><span>下单时间</span><strong>{{ formatDateTime(order.createTime) }}</strong></div>
                    <div class="detail-full"><span>订单备注</span><strong>{{ order.remark || '无备注' }}</strong></div>
                  </div>
                </div>

                <div class="order-footer">
                  <button type="button" class="expand-link" @click="toggleOrderExpand(order.id)">
                    {{ isOrderExpanded(order.id) ? '收起明细' : '展开完整明细' }}
                  </button>
                  <div class="order-actions">
                    <Button
                      v-if="order.status === 0"
                      type="primary"
                      size="small"
                      :loading="actionOrderId === order.id && actionType === 'pay'"
                      :disabled="actionOrderId === order.id"
                      @click="handlePayOrder(order)"
                    >
                      模拟支付
                    </Button>
                    <Button
                      v-if="order.status === 0 || order.status === 1"
                      size="small"
                      :loading="actionOrderId === order.id && actionType === 'cancel'"
                      :disabled="actionOrderId === order.id"
                      @click="handleCancelOrder(order)"
                    >
                      取消订单
                    </Button>
                    <Button
                      v-if="order.tourId"
                      type="text"
                      size="small"
                      @click="router.push(`/tour/${order.tourId}`)"
                    >
                      查看线路
                    </Button>
                  </div>
                </div>
              </article>
            </div>
          </div>

          <!-- Tab 2: 我的咨询 -->
          <div v-else-if="activeTab === 'inquiries'" class="panel-card">
            <div class="panel-head">
              <div>
                <h2>我的咨询</h2>
                <p>点击咨询卡片可展开全文与查看旅行顾问回复详情</p>
              </div>
              <div class="head-actions">
                <Button size="small" @click="fetchInquiries">刷新</Button>
                <Button type="primary" size="small" @click="router.push('/contact#inquiry')">新建咨询</Button>
              </div>
            </div>

            <div v-if="loadingInquiries" class="list-skeleton">
              <div v-for="i in 3" :key="i" class="order-skeleton skeleton-shimmer"></div>
            </div>

            <div v-else-if="inquiriesError" class="state-box">
              <Icon name="error" :size="38" color="#ef4444" />
              <p>{{ inquiriesError }}</p>
              <Button type="primary" size="small" @click="fetchInquiries">重新加载</Button>
            </div>

            <div v-else-if="inquiries.length === 0" class="state-box">
              <Icon name="message" :size="40" color="#94a3b8" />
              <h3>暂无咨询记录</h3>
              <p>有定制行程或线路疑问？随时提交在线咨询。</p>
              <Button type="primary" @click="router.push('/contact#inquiry')">去提交咨询</Button>
            </div>

            <div v-else class="inquiries-list">
              <article
                v-for="inq in inquiries"
                :key="inq.id || inq.inquiryNo"
                :class="['inquiry-card', { expanded: isInquiryExpanded(inq.id || inq.inquiryNo) }]"
                @click="toggleInquiryExpand(inq.id || inq.inquiryNo)"
              >
                <div class="inquiry-head">
                  <div class="inquiry-id-row">
                    <span class="inquiry-no">编号：{{ inq.inquiryNo }}</span>
                    <span class="inquiry-type-tag">{{ inquiryTypes[inq.type] || inq.type || '咨询' }}</span>
                  </div>
                  <div class="order-head-right">
                    <span :class="['status-badge', inquiryStatusClass(inq.status)]">
                      {{ getInquiryStatusText(inq.status) }}
                    </span>
                    <Icon
                      :name="isInquiryExpanded(inq.id || inq.inquiryNo) ? 'chevron-up' : 'chevron-down'"
                      :size="16"
                      color="#94a3b8"
                    />
                  </div>
                </div>

                <p :class="['inquiry-content-text', { clamped: !isInquiryExpanded(inq.id || inq.inquiryNo) }]">
                  {{ inq.content }}
                </p>

                <div class="inquiry-meta-row">
                  <span v-if="inq.destination">目的地：{{ inq.destination }}</span>
                  <span v-if="inq.travelDate">预计出行：{{ inq.travelDate }}</span>
                  <span v-if="inq.peopleCount">人数：{{ inq.peopleCount }}人</span>
                  <span v-if="inq.budget">预算：{{ inq.budget }}</span>
                  <span class="inquiry-time">提交：{{ formatDateTime(inq.createTime) }}</span>
                </div>

                <!-- 翠绿高亮旅行顾问回复卡片 -->
                <div v-if="inq.replyContent || inq.reply" class="inquiry-reply-card">
                  <div class="reply-head">
                    <span class="reply-badge">
                      <Icon name="check-circle" :size="14" color="#0f766e" />
                      旅行顾问回复
                    </span>
                    <span v-if="inq.replyTime" class="reply-time">{{ formatDateTime(inq.replyTime) }}</span>
                  </div>
                  <p class="reply-body">{{ inq.replyContent || inq.reply }}</p>
                </div>
              </article>
            </div>
          </div>

          <!-- Tab 3: 我的收藏 -->
          <div v-else-if="activeTab === 'favorites'" class="panel-card">
            <div class="panel-head">
              <div>
                <h2>我的收藏</h2>
                <p>收藏过的线路与目的地会保存在这里，方便随时对比。</p>
              </div>
              <Button size="small" @click="router.push('/tours')">继续浏览</Button>
            </div>

            <div class="profile-preference-strip">
              <div class="preference-strip-copy">
                <strong>我的旅行偏好</strong>
                <span class="preference-strip-summary">{{ preferenceSummary || '暂未设置偏好，设置后首页和线路列表会更合你心意' }}</span>
              </div>
              <button type="button" class="travel-text-action" @click="openTravelPreferences">调整偏好</button>
            </div>

            <div v-if="favoritesCount === 0" class="state-box">
              <Icon name="heart" :size="42" color="#cbd5e1" />
              <h3>心愿单还是空的</h3>
              <p>在浏览目的地或旅游线路时点击心形图标，即可收藏到此处。</p>
              <div class="head-actions">
                <Button type="primary" @click="router.push('/tours')">浏览精选线路</Button>
                <Button @click="router.push('/destinations')">浏览热门目的地</Button>
              </div>
            </div>

            <div v-else class="fav-sections">
              <div v-if="favorites.tours.length > 0" class="fav-group">
                <h3 class="fav-group-title">收藏的线路（{{ favorites.tours.length }}）</h3>
                <div class="fav-grid">
                  <article
                    v-for="item in favorites.tours"
                    :key="`tour-${item.id}`"
                    class="fav-card"
                    @click="router.push(`/tour/${item.id}`)"
                  >
                    <img :src="item.image" :alt="item.title" class="fav-thumb" @error="handleImageError" />
                    <div class="fav-body">
                      <h4>{{ item.title }}</h4>
                      <span class="fav-meta">{{ item.meta }}</span>
                      <div class="fav-foot">
                        <strong class="fav-price">¥{{ item.price }}<small>起</small></strong>
                        <CompareToggle :tour="item" scene="favorites" variant="compact" />
                        <button
                          type="button"
                          class="unfav-btn"
                          @click.stop="handleRemoveFavorite('tours', item.id, item.title)"
                        >
                          取消收藏
                        </button>
                      </div>
                    </div>
                  </article>
                </div>
              </div>

              <div v-if="favorites.destinations.length > 0" class="fav-group">
                <h3 class="fav-group-title">收藏的目的地（{{ favorites.destinations.length }}）</h3>
                <div class="fav-grid">
                  <article
                    v-for="item in favorites.destinations"
                    :key="`dest-${item.id}`"
                    class="fav-card"
                    @click="router.push(`/destination/${item.id}`)"
                  >
                    <img :src="item.image" :alt="item.title" class="fav-thumb" @error="handleImageError" />
                    <div class="fav-body">
                      <h4>{{ item.title }}</h4>
                      <span class="fav-meta">{{ item.meta || '热门目的地' }}</span>
                      <div class="fav-foot">
                        <strong class="fav-price">¥{{ item.price }}<small>起</small></strong>
                        <button
                          type="button"
                          class="unfav-btn"
                          @click.stop="handleRemoveFavorite('destinations', item.id, item.title)"
                        >
                          取消收藏
                        </button>
                      </div>
                    </div>
                  </article>
                </div>
              </div>
            </div>
          </div>

          <!-- Tab 4: 个人资料 -->
          <div v-else class="panel-card">
            <div class="panel-head">
              <div>
                <h2>个人资料</h2>
                <p>换一张喜欢的头像，更新您的联系方式。</p>
              </div>
              <Button size="small" icon="settings" @click="openAiModelConfig">
                外部模型配置
              </Button>
            </div>

            <div v-if="loadingProfile" class="list-skeleton">
              <div class="order-skeleton skeleton-shimmer"></div>
            </div>

            <form v-else class="profile-form" @submit.prevent="saveProfile">
              <div class="avatar-picker-block">
                <div class="avatar-preview-col">
                  <input
                    ref="avatarInput"
                    type="file"
                    :accept="avatarFileTypes"
                    hidden
                    @change="uploadAvatar"
                  />
                  <button type="button" class="preview-circle" aria-label="更换头像" :disabled="savingProfile" @click="avatarInput.click()">
                    <img
                      v-if="profileForm.avatar && !previewBroken"
                      :src="profileForm.avatar"
                      alt=""
                      @error="previewBroken = true"
                    />
                    <span v-else class="preview-fallback">{{ avatarInitial }}</span>
                    <span class="preview-overlay" aria-hidden="true"><Icon name="camera" :size="23" /></span>
                  </button>
                  <button type="button" class="avatar-upload" :disabled="savingProfile" @click="avatarInput.click()">
                    上传图片
                  </button>
                  <small class="upload-note" role="status">{{ readingAvatar ? '正在处理图片…' : 'PNG、JPG、WebP、GIF · 2 MB 以内' }}</small>
                </div>

                <div class="preset-avatars-col">
                  <span class="preset-title">旅行主题头像</span>
                  <div class="preset-grid">
                    <button
                      v-for="preset in PRESET_AVATARS"
                      :key="preset.name"
                      type="button"
                      :class="['preset-btn', { active: profileForm.avatar === preset.url }]"
                      :aria-pressed="profileForm.avatar === preset.url"
                      :disabled="savingProfile"
                      @click="selectPresetAvatar(preset.url)"
                    >
                      <img :src="preset.url" alt="" />
                      <span>{{ preset.name }}</span>
                    </button>
                  </div>
                </div>
              </div>
              <p v-if="avatarError" class="form-error avatar-error" role="alert">{{ avatarError }}</p>

              <div class="form-grid">
                <div class="field-group">
                  <label>用户名</label>
                  <input :value="userInfo.username" type="text" disabled />
                </div>
                <div class="field-group">
                  <label for="profile-nickname">昵称 / 姓名</label>
                  <input
                    id="profile-nickname"
                    v-model="profileForm.nickname"
                    type="text"
                    maxlength="50"
                    placeholder="请输入昵称"
                  />
                </div>
                <div class="field-group">
                  <label for="profile-phone">手机号（选填）</label>
                  <input
                    id="profile-phone"
                    v-model="profileForm.phone"
                    type="tel"
                    maxlength="20"
                    placeholder="留空则不修改，填写需为有效手机号"
                  />
                </div>
                <div class="field-group">
                  <label for="profile-email">邮箱</label>
                  <input
                    id="profile-email"
                    v-model="profileForm.email"
                    type="email"
                    maxlength="100"
                    placeholder="请输入邮箱"
                  />
                </div>
              </div>

              <p v-if="profileError" class="form-error" role="alert">{{ profileError }}</p>

              <div class="form-actions">
                <Button type="primary" native-type="submit" :loading="savingProfile" :disabled="readingAvatar">
                  {{ savingProfile ? '保存中...' : '保存资料' }}
                </Button>
              </div>
            </form>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<script setup>
/** 个人中心展示订单、咨询、心愿收藏与账号资料。无 Props 或 Emits，标签页由路由同步。 */
import { accountStorage } from '@/utils/session'
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, Icon } from '@/components/ui'
import TrendChart from '@/components/TrendChart.vue'
import CompareToggle from '@/components/CompareToggle.vue'
import { openTravelPreferences, preferencesChanged, readPreferences, summarizePreferences } from '@/utils/preferences'
import { inquiryApi, orderApi, userApi } from '@/api'
import { Message, MessageBox } from '@/utils/message'
import { requestErrorMessage, requestErrorStatus } from '@/utils/requestError'
import { clearAuthSession } from '@/router/inquiryReturn'
import { handleImageError } from '@/utils/media'
import {
  extractListAndTotal,
  formatDateTime,
  normalizeInquiry,
  normalizeOrder
} from '@/utils/normalize'
import { inquiryTypes } from '@/utils/inquiry'
import { aggregateUserOrderTrend } from '@/utils/trends'
import { getFavorites, removeFavorite } from '@/utils/favorites'
import { avatarFileTypes, readAvatarFile, syncProfileAvatar, validateAvatarFile } from '@/utils/avatar'

const route = useRoute()
const router = useRouter()

const validTabs = ['orders', 'inquiries', 'favorites', 'profile']
const activeTab = ref('orders')

const makeSvgAvatar = (bg1, bg2, svgInner) => {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 80 80"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="${bg1}"/><stop offset="100%" stop-color="${bg2}"/></linearGradient></defs><rect width="80" height="80" rx="40" fill="url(#g)"/>${svgInner}</svg>`
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const PRESET_AVATARS = [
  {
    name: '雪山晨光',
    url: makeSvgAvatar('#0f766e', '#134e4a', '<circle cx="56" cy="24" r="7" fill="#fbbf24"/><path d="M12 58 L34 28 L46 44 L54 34 L68 58 Z" fill="#ffffff" opacity="0.92"/><path d="M27 37 L34 28 L40 36 L34 34 Z" fill="#99f6e4"/>')
  },
  {
    name: '碧海帆影',
    url: makeSvgAvatar('#0284c7', '#0f766e', '<circle cx="54" cy="24" r="6" fill="#fde68a"/><path d="M38 22 L38 48 L56 48 Z" fill="#ffffff"/><path d="M24 50 L58 50 L52 57 L30 57 Z" fill="#f59e0b"/><path d="M14 60 Q28 55 40 60 T66 60" stroke="#99f6e4" stroke-width="3" fill="none" stroke-linecap="round"/>')
  },
  {
    name: '林间露营',
    url: makeSvgAvatar('#065f46', '#047857', '<circle cx="56" cy="22" r="5" fill="#fef08a"/><path d="M22 56 L40 28 L58 56 Z" fill="#f59e0b"/><path d="M35 56 L40 42 L45 56 Z" fill="#0f172a" opacity="0.65"/><path d="M12 58 H68" stroke="#a7f3d0" stroke-width="3" stroke-linecap="round"/>')
  },
  {
    name: '古镇灯火',
    url: makeSvgAvatar('#1e293b', '#0f766e', '<path d="M18 34 Q40 20 62 34" stroke="#f59e0b" stroke-width="4" fill="none" stroke-linecap="round"/><rect x="24" y="34" width="32" height="20" rx="3" fill="#ffffff" opacity="0.9"/><rect x="35" y="40" width="10" height="14" rx="2" fill="#d97706"/><path d="M14 58 Q40 52 66 58" stroke="#5eead4" stroke-width="3" fill="none" stroke-linecap="round"/>')
  },
  {
    name: '云端气球',
    url: makeSvgAvatar('#0d9488', '#f59e0b', '<circle cx="40" cy="34" r="15" fill="#ffffff" opacity="0.95"/><path d="M40 19 C32 25 32 43 40 49 C48 43 48 25 40 19 Z" fill="#0f766e" opacity="0.35"/><rect x="35" y="53" width="10" height="7" rx="2" fill="#92400e"/><path d="M36 49 L37 53 M44 49 L43 53" stroke="#ffffff" stroke-width="1.5"/>')
  },
  {
    name: '落日椰风',
    url: makeSvgAvatar('#d97706', '#0f766e', '<circle cx="40" cy="40" r="14" fill="#fde68a"/><path d="M10 54 H70" stroke="#ffffff" stroke-width="3" stroke-linecap="round"/><path d="M18 62 Q40 57 62 62" stroke="#99f6e4" stroke-width="3" fill="none" stroke-linecap="round"/>')
  }
]

const orderStatusTabs = [
  { value: 'all', label: '全部' },
  { value: 0, label: '待支付' },
  { value: 1, label: '已支付' },
  { value: 2, label: '已确认' },
  { value: 3, label: '已完成' },
  { value: 4, label: '已取消' }
]

const selectedOrderStatus = ref('all')

const loadingProfile = ref(false)
const savingProfile = ref(false)
const profileError = ref('')
const avatarBroken = ref(false)
const previewBroken = ref(false)
const avatarInput = ref(null)
const avatarError = ref('')
const readingAvatar = ref(false)
let avatarSelection = 0

const userInfo = reactive({
  id: null,
  username: accountStorage.getItem('username') || '',
  nickname: '',
  realName: '',
  email: '',
  phone: '',
  avatar: ''
})

const profileForm = reactive({
  nickname: '',
  phone: '',
  email: '',
  avatar: ''
})

const orders = ref([])
const loadingOrders = ref(false)
const ordersError = ref('')
const actionOrderId = ref(null)
const actionType = ref('')
const expandedOrders = ref(new Set())

const inquiries = ref([])
const loadingInquiries = ref(false)
const inquiriesError = ref('')
const expandedInquiries = ref(new Set())

const favorites = ref(getFavorites())
const favoritesCount = computed(() => favorites.value.tours.length + favorites.value.destinations.length)
const preferenceSummary = ref(summarizePreferences(readPreferences()))

const orderTrend = computed(() => aggregateUserOrderTrend(orders.value))

const navTabs = computed(() => [
  { key: 'orders', label: '我的订单', icon: 'document', badge: orders.value.length },
  { key: 'inquiries', label: '我的咨询', icon: 'message', badge: inquiries.value.length },
  { key: 'favorites', label: '我的收藏', icon: 'heart', badge: favoritesCount.value },
  { key: 'profile', label: '个人资料', icon: 'user', badge: 0 }
])

const avatarInitial = computed(() => {
  const name = (userInfo.nickname || userInfo.realName || userInfo.username || '旅').trim()
  return name.charAt(0).toUpperCase()
})

const filteredOrders = computed(() => {
  if (selectedOrderStatus.value === 'all') return orders.value
  return orders.value.filter(o => o.status === selectedOrderStatus.value)
})

const syncFavorites = () => {
  favorites.value = getFavorites()
}

const syncPreferenceSummary = () => {
  preferenceSummary.value = summarizePreferences(readPreferences())
}

const handleRemoveFavorite = (type, id, title) => {
  favorites.value = removeFavorite(type, id)
  Message.success(`已取消收藏「${title}」`)
}

const isOrderExpanded = (id) => expandedOrders.value.has(id)
const toggleOrderExpand = (id) => {
  const next = new Set(expandedOrders.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  expandedOrders.value = next
}

const isInquiryExpanded = (key) => expandedInquiries.value.has(key)
const toggleInquiryExpand = (key) => {
  const next = new Set(expandedInquiries.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  expandedInquiries.value = next
}

const handleAuthExpired = () => {
  clearAuthSession()
  const redirect = `/profile?tab=${activeTab.value}`
  router.replace({ name: 'Login', query: { redirect } })
}

const isUnauthorized = (error) => requestErrorStatus(error) === 401

const getOrderStatusText = (status) => {
  const map = { 0: '待支付', 1: '已支付', 2: '已确认', 3: '已完成', 4: '已取消', 5: '已退款' }
  return map[status] || '处理中'
}

const getInquiryStatusText = (status) => {
  const s = String(status ?? '').toLowerCase()
  const map = {
    '0': '待处理', pending: '待处理', new: '待处理',
    '1': '跟进中', processing: '跟进中', contacted: '已联系',
    '2': '已完成', replied: '已回复', resolved: '已完成', closed: '已关闭'
  }
  return map[s] || '已提交'
}

const inquiryStatusClass = (status) => {
  const s = String(status ?? '').toLowerCase()
  if (['2', 'replied', 'resolved'].includes(s)) return 'st-3'
  if (['1', 'processing', 'contacted'].includes(s)) return 'st-1'
  if (s === 'closed') return 'st-4'
  return 'st-0'
}

const switchTab = (tab) => {
  if (!validTabs.includes(tab)) return
  activeTab.value = tab
  if (route.query.tab !== tab) {
    router.replace({ path: '/profile', query: { tab } })
  }
}

const fetchProfile = async () => {
  const username = userInfo.username
  loadingProfile.value = true
  try {
    const res = await userApi.getUserInfo({ silent: true })
    if (res && typeof res === 'object') {
      Object.assign(userInfo, res)
      avatarBroken.value = false
      previewBroken.value = false
      profileForm.nickname = res.nickname || res.realName || ''
      profileForm.phone = res.phone || ''
      profileForm.email = res.email || ''
      profileForm.avatar = res.avatar || ''
      syncProfileAvatar(username, profileForm.avatar)
    }
  } catch (error) {
    if (isUnauthorized(error)) {
      handleAuthExpired()
      return
    }
    console.error('获取个人资料失败:', error)
  } finally {
    loadingProfile.value = false
  }
}

const fetchOrders = async () => {
  loadingOrders.value = true
  ordersError.value = ''
  try {
    const res = await orderApi.getMyOrders({}, { silent: true })
    const { list } = extractListAndTotal(res)
    orders.value = list.map(normalizeOrder)
  } catch (error) {
    if (isUnauthorized(error)) {
      handleAuthExpired()
      return
    }
    ordersError.value = requestErrorMessage(error, '获取订单列表失败，请重试')
    orders.value = []
  } finally {
    loadingOrders.value = false
  }
}

const fetchInquiries = async () => {
  loadingInquiries.value = true
  inquiriesError.value = ''
  try {
    const res = await inquiryApi.getMyInquiries({}, { silent: true })
    const { list } = extractListAndTotal(res)
    inquiries.value = list.map(normalizeInquiry)
  } catch (error) {
    if (isUnauthorized(error)) {
      handleAuthExpired()
      return
    }
    inquiriesError.value = requestErrorMessage(error, '获取咨询记录失败，请重试')
    inquiries.value = []
  } finally {
    loadingInquiries.value = false
  }
}

const handlePayOrder = async (order) => {
  if (actionOrderId.value) return
  actionOrderId.value = order.id
  actionType.value = 'pay'
  try {
    await orderApi.payOrder(order.id, { silent: true })
    Message.success(`订单 ${order.orderNo} 模拟支付成功！`)
    await fetchOrders()
  } catch (error) {
    if (isUnauthorized(error)) {
      handleAuthExpired()
      return
    }
    Message.error(requestErrorMessage(error, '支付失败，请稍后重试'))
  } finally {
    actionOrderId.value = null
    actionType.value = ''
  }
}

const handleCancelOrder = async (order) => {
  if (actionOrderId.value) return
  let confirmed = false
  try {
    await MessageBox.confirm(
      `取消后订单 ${order.orderNo} 将不再保留名额，确定要取消吗？`,
      '取消订单',
      { confirmButtonText: '确认取消', cancelButtonText: '再想想' }
    )
    confirmed = true
  } catch {
    // 关闭弹窗、按 Esc 或点击取消都视为放弃取消订单。
  }
  if (!confirmed) return
  actionOrderId.value = order.id
  actionType.value = 'cancel'
  try {
    await orderApi.cancelOrder(order.id, { silent: true })
    Message.success('订单已取消')
    await fetchOrders()
  } catch (error) {
    if (isUnauthorized(error)) {
      handleAuthExpired()
      return
    }
    Message.error(requestErrorMessage(error, '取消订单失败'))
  } finally {
    actionOrderId.value = null
    actionType.value = ''
  }
}

const handleAvatarError = () => {
  avatarBroken.value = true
}

const selectPresetAvatar = (url) => {
  avatarSelection++
  readingAvatar.value = false
  avatarError.value = ''
  profileForm.avatar = url
  previewBroken.value = false
}

const uploadAvatar = async (event) => {
  const file = event.target.files[0]
  event.target.value = ''
  if (!file || savingProfile.value) return

  const selection = ++avatarSelection
  avatarError.value = validateAvatarFile(file)
  readingAvatar.value = !avatarError.value
  if (!readingAvatar.value) return

  try {
    const avatar = await readAvatarFile(file)
    if (selection !== avatarSelection) return
    profileForm.avatar = avatar
    previewBroken.value = false
  } catch {
    if (selection === avatarSelection) avatarError.value = '读取图片失败，请重试或换一张。'
  } finally {
    if (selection === avatarSelection) readingAvatar.value = false
  }
}

const openAiModelConfig = () => {
  window.dispatchEvent(new CustomEvent('open-ai-assistant', { detail: { view: 'config' } }))
}

const saveProfile = async () => {
  if (savingProfile.value || readingAvatar.value) return
  profileError.value = ''

  const nickname = profileForm.nickname.trim()
  const phone = profileForm.phone.trim()
  const email = profileForm.email.trim()
  const avatar = profileForm.avatar.trim()

  if (phone && !/^1[3-9]\d{9}$/.test(phone)) {
    profileError.value = '请输入有效的 11 位手机号码，或留空不修改。'
    return
  }
  if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    profileError.value = '请输入有效的邮箱地址。'
    return
  }

  // 空或纯空白手机号省略不发，杜绝发送空串 ""
  const payload = {}
  if (nickname) {
    payload.nickname = nickname
    payload.realName = nickname
  }
  if (phone) payload.phone = phone
  if (email) payload.email = email
  if (avatar) payload.avatar = avatar

  savingProfile.value = true
  const username = userInfo.username
  try {
    const updated = await userApi.updateUserInfo(payload, { silent: true })
    Object.assign(userInfo, payload)
    if (updated && typeof updated === 'object') {
      Object.assign(userInfo, updated)
    }
    avatarBroken.value = false
    profileForm.avatar = userInfo.avatar || ''
    previewBroken.value = false
    syncProfileAvatar(username, profileForm.avatar)
    Message.success('个人资料已保存')
  } catch (error) {
    if (isUnauthorized(error)) {
      handleAuthExpired()
      return
    }
    profileError.value = requestErrorMessage(error, '保存资料失败，请稍后重试')
  } finally {
    savingProfile.value = false
  }
}

watch(
  () => route.query.tab,
  (tab) => {
    if (typeof tab === 'string' && validTabs.includes(tab)) {
      activeTab.value = tab
    } else if (!tab) {
      activeTab.value = 'orders'
    }
  },
  { immediate: true }
)

onMounted(() => {
  Promise.all([fetchProfile(), fetchOrders(), fetchInquiries()])
  syncFavorites()
  syncPreferenceSummary()
  window.addEventListener('favorites-changed', syncFavorites)
  window.addEventListener('auth-changed', syncFavorites)
  window.addEventListener('auth-changed', syncPreferenceSummary)
  window.addEventListener(preferencesChanged, syncPreferenceSummary)
})

onUnmounted(() => {
  window.removeEventListener('favorites-changed', syncFavorites)
  window.removeEventListener('auth-changed', syncFavorites)
  window.removeEventListener('auth-changed', syncPreferenceSummary)
  window.removeEventListener(preferencesChanged, syncPreferenceSummary)
})
</script>

<style scoped>
.profile-page {
  padding: 32px 0 72px;
  min-height: calc(100vh - var(--header-height));
}

/* 顶部 4 张旅行统计概览卡 */
.stats-overview {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 18px;
  margin-bottom: 22px;
}

.stat-card {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
  padding: 18px 20px;
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  cursor: pointer;
  text-align: left;
  transition: border-color 0.2s ease;
}

.stat-card:hover {
  border-color: #1b4332;
}

.stat-icon {
  width: 44px;
  height: 44px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.stat-icon.teal { background: #eef5f0; }
.stat-icon.gold { background: #fbf3ea; }
.stat-icon.rose { background: #fdf2f2; }

.stat-meta {
  min-width: 0;
}

.stat-label {
  display: block;
  font-size: 0.82rem;
  color: #64748b;
  margin-bottom: 2px;
}

.stat-value {
  display: block;
  font-size: 1.45rem;
  font-weight: 800;
  line-height: 1.25;
  color: #0f172a;
  overflow-wrap: anywhere;
}

.stat-value small {
  font-size: 0.82rem;
  font-weight: 500;
  color: #64748b;
}

/* 趋势图区域 */
.trend-overview {
  margin-bottom: 24px;
}

.trend-empty-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 22px 26px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 20px;
  flex-wrap: wrap;
}

.empty-kicker {
  display: inline-block;
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.16em;
  color: #0f766e;
  margin-bottom: 4px;
}

.trend-empty-copy h3 {
  font-size: 1.15rem;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 4px;
}

.trend-empty-copy p {
  font-size: 0.88rem;
  color: #64748b;
}

/* 主布局 */
.profile-layout {
  display: grid;
  grid-template-columns: 270px minmax(0, 1fr);
  gap: 24px;
  align-items: start;
}

.profile-sidebar,
.profile-main {
  min-width: 0;
}

.profile-sidebar {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 24px 18px;
}

.user-card {
  text-align: center;
  padding-bottom: 20px;
  border-bottom: 1px solid #f1f5f9;
}

.avatar-wrapper {
  width: 82px;
  height: 82px;
  margin: 0 auto 12px;
  border-radius: 50%;
  overflow: hidden;
  cursor: pointer;
  border: 1px solid #e6e2d8;
}

.avatar-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.avatar-placeholder {
  width: 100%;
  height: 100%;
  background: var(--brand-gradient);
  color: #fff;
  font-size: 1.9rem;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
}

.display-name {
  font-size: 1.12rem;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 4px;
}

.display-sub {
  font-size: 0.84rem;
  color: #64748b;
  word-break: break-all;
}

.sidebar-nav {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: 16px;
}

.nav-btn {
  display: flex;
  align-items: center;
  gap: 11px;
  min-height: 44px;
  padding: 12px 14px;
  border-radius: 12px;
  border: none;
  background: transparent;
  color: #475569;
  font-size: 0.94rem;
  font-weight: 600;
  cursor: pointer;
  text-align: left;
  transition: all 0.2s;
}

.nav-btn:hover {
  background: #f0fdfa;
  color: #0f766e;
}

.nav-btn.active {
  background: #1b4332;
  color: #faf9f6;
}

.nav-badge {
  margin-left: auto;
  font-size: 0.75rem;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 9999px;
  background: rgba(15, 23, 42, 0.08);
}

.nav-btn.active .nav-badge {
  background: rgba(255, 255, 255, 0.22);
  color: #ffffff;
}

/* 右侧面板 */
.panel-card {
  min-width: 0;
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 26px;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  min-width: 0;
  padding-bottom: 18px;
  margin-bottom: 20px;
  border-bottom: 1px solid #f1f5f9;
}

.panel-head > div:not(.head-actions) {
  min-width: 0;
}

.panel-head h2 {
  font-size: 1.32rem;
  font-weight: 800;
  margin-bottom: 4px;
}

.panel-head p {
  font-size: 0.88rem;
  color: #64748b;
}

.head-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  flex-shrink: 0;
}

.status-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 20px;
}

.pill-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  min-width: 44px;
  border: 1px solid #e2e8f0;
  background: #f8fafc;
  color: #475569;
  padding: 8px 16px;
  border-radius: 9999px;
  font-size: 0.84rem;
  cursor: pointer;
  transition: all 0.2s;
}

.pill-btn.active {
  background: #1b4332;
  border-color: #1b4332;
  color: #faf9f6;
  font-weight: 500;
}

.list-skeleton { display: flex; flex-direction: column; gap: 14px; }
.order-skeleton { height: 124px; border-radius: 14px; }

.state-box {
  text-align: center;
  padding: 52px 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.state-box p { color: #64748b; }

/* 订单卡片与可展开明细 */
.orders-list,
.inquiries-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.order-card,
.inquiry-card {
  min-width: 0;
  border: 1px solid #e2e8f0;
  border-radius: 14px;
  overflow: hidden;
  background: #ffffff;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.order-card:hover,
.inquiry-card:hover {
  border-color: #cbd5e1;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.05);
}

.order-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  padding: 12px 18px;
  background: #f8fafc;
  border-bottom: 1px solid #f1f5f9;
  gap: 8px 12px;
  min-width: 0;
  cursor: pointer;
}

.order-no-wrap { display: flex; align-items: center; gap: 4px 14px; flex-wrap: wrap; flex: 1 1 180px; min-width: 0; }
.order-no { font-weight: 700; color: #0f172a; font-size: 0.88rem; overflow-wrap: anywhere; }
.order-date { font-size: 0.8rem; color: #94a3b8; }

.order-head-right {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  margin-left: auto;
}

.status-badge {
  padding: 3px 10px;
  border-radius: 9999px;
  font-size: 0.76rem;
  font-weight: 700;
}

.status-badge.st-0 { background: #fffbeb; color: #b45309; }
.status-badge.st-1 { background: #eff6ff; color: #1d4ed8; }
.status-badge.st-2 { background: #f0fdfa; color: #0f766e; }
.status-badge.st-3 { background: #ecfdf5; color: #047857; }
.status-badge.st-4 { background: #f1f5f9; color: #64748b; }
.status-badge.st-5 { background: #fef2f2; color: #b91c1c; }

.order-body {
  display: flex;
  gap: 18px;
  padding: 16px 18px;
  align-items: center;
  min-width: 0;
  cursor: pointer;
}

.order-thumb {
  width: 118px;
  height: 84px;
  border-radius: 10px;
  object-fit: cover;
  flex-shrink: 0;
}

.order-info { flex: 1; min-width: 0; }
.order-title { font-size: 1.02rem; font-weight: 700; margin-bottom: 8px; color: #0f172a; }
.order-title.clickable:hover { color: #0f766e; text-decoration: underline; }

.order-meta { display: flex; flex-wrap: wrap; gap: 12px; font-size: 0.84rem; color: #64748b; }
.order-meta span { display: inline-flex; align-items: center; gap: 4px; }

.order-price-col { text-align: right; flex-shrink: 0; }
.price-label { display: block; font-size: 0.74rem; color: #94a3b8; }
.price-val { font-size: 1.3rem; font-weight: 800; color: #d97706; }

.order-detail-drawer {
  padding: 14px 18px;
  background: #f8fafc;
  border-top: 1px dashed #e2e8f0;
}

.detail-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px 16px;
  font-size: 0.84rem;
}

.detail-grid span {
  display: block;
  color: #94a3b8;
  font-size: 0.76rem;
  margin-bottom: 2px;
}

.detail-grid strong {
  color: #334155;
  font-weight: 600;
}

.detail-full {
  grid-column: 1 / -1;
}

.order-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 11px 18px;
  background: #fafafa;
  border-top: 1px solid #f1f5f9;
  gap: 12px;
  flex-wrap: wrap;
}

.expand-link {
  border: none;
  background: transparent;
  color: #0f766e;
  font-size: 0.83rem;
  font-weight: 600;
  cursor: pointer;
}

.order-actions { display: flex; align-items: center; gap: 8px; }

/* 咨询卡片与翠绿顾问回复 */
.inquiry-card {
  padding: 18px 20px;
  cursor: pointer;
}

.inquiry-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
  flex-wrap: wrap;
  min-width: 0;
}

.inquiry-id-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; min-width: 0; }
.inquiry-no { font-weight: 700; color: #0f172a; font-size: 0.9rem; overflow-wrap: anywhere; }
.inquiry-type-tag {
  font-size: 0.76rem;
  padding: 2px 10px;
  border-radius: 9999px;
  background: #f0fdfa;
  color: #0f766e;
  font-weight: 600;
}

.inquiry-content-text {
  color: #334155;
  font-size: 0.92rem;
  line-height: 1.65;
  margin-bottom: 12px;
  white-space: pre-line;
  overflow-wrap: anywhere;
}

.inquiry-content-text.clamped {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.inquiry-meta-row {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 0.8rem;
  color: #64748b;
}

.inquiry-time { margin-left: auto; color: #94a3b8; }

.inquiry-reply-card {
  margin-top: 14px;
  padding: 14px 16px;
  border-radius: 12px;
  background: linear-gradient(135deg, #f0fdfa 0%, #ecfdf5 100%);
  border: 1px solid #a7f3d0;
}

.reply-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 6px;
}

.reply-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 0.82rem;
  font-weight: 700;
  color: #0f766e;
}

.reply-time {
  font-size: 0.76rem;
  color: #047857;
}

.reply-body {
  font-size: 0.9rem;
  color: #064e3b;
  line-height: 1.65;
  white-space: pre-line;
}

/* 我的收藏 */
.fav-group {
  margin-bottom: 24px;
}

.fav-group:last-child {
  margin-bottom: 0;
}

.fav-group-title {
  font-size: 1rem;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 14px;
}

.fav-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.fav-card {
  border: 1px solid #e2e8f0;
  border-radius: 14px;
  overflow: hidden;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  transition: transform 0.2s, box-shadow 0.2s;
}

.fav-card:hover {
  transform: translateY(-3px);
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.08);
}

.fav-thumb {
  width: 100%;
  aspect-ratio: 16 / 9;
  object-fit: cover;
}

.fav-body {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  flex: 1;
}

.fav-body h4 {
  font-size: 0.98rem;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 4px;
}

.fav-meta {
  font-size: 0.8rem;
  color: #64748b;
  margin-bottom: 12px;
}

.fav-foot {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  justify-content: space-between;
  align-items: center;
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid #f1f5f9;
}

.profile-preference-strip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 15px;
  margin-bottom: 18px;
  background: var(--bg-subtle);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-sm);
}

.preference-strip-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.preference-strip-summary {
  font-size: 0.84rem;
  color: var(--text-secondary);
}

.fav-price {
  font-size: 1.15rem;
  font-weight: 800;
  color: #d97706;
}

.fav-price small {
  font-size: 0.76rem;
  font-weight: 400;
  color: #64748b;
}

.unfav-btn {
  border: 1px solid #fecdd3;
  background: #fff1f2;
  color: #be123c;
  padding: 4px 11px;
  border-radius: 9999px;
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
}

.unfav-btn:hover {
  background: #ffe4e6;
}

/* 个人资料与预设头像 */
.profile-form { max-width: 700px; }

.avatar-picker-block {
  display: flex;
  gap: 24px;
  align-items: center;
  padding: 18px 20px;
  background: #faf9f6;
  border: 1px solid #e6e2d8;
  border-radius: 12px;
  margin-bottom: 22px;
}

.avatar-preview-col {
  display: flex;
  align-items: center;
  flex-direction: column;
  gap: 8px;
  text-align: center;
  flex-shrink: 0;
}

.preview-circle {
  position: relative;
  width: 76px;
  height: 76px;
  border-radius: 50%;
  overflow: hidden;
  border: 1px solid #2d6a4f;
  padding: 0;
  background: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.preview-circle img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.preview-fallback {
  font-size: 1.6rem;
  font-weight: 800;
  color: #1b4332;
}

.preview-overlay {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgba(27, 67, 50, 0.78);
  color: #fff;
  opacity: 0;
}

.preview-circle:hover .preview-overlay,
.preview-circle:focus-visible .preview-overlay {
  opacity: 1;
}

.avatar-upload {
  border: 1px solid #1b4332;
  border-radius: 6px;
  padding: 7px 14px;
  background: #1b4332;
  color: #fff;
  font: inherit;
  font-size: 0.84rem;
  cursor: pointer;
}

.avatar-upload:hover { background: #2d6a4f; }

.avatar-picker-block button:focus-visible {
  outline: 2px solid #b86b35;
  outline-offset: 2px;
}

.avatar-picker-block button:disabled { opacity: 0.6; cursor: not-allowed; }

.upload-note {
  max-width: 145px;
  color: #625d51;
  font-size: 0.73rem;
}

.preset-avatars-col {
  flex: 1;
}

.preset-title {
  display: block;
  font-size: 0.84rem;
  font-weight: 600;
  color: #1b4332;
  margin-bottom: 10px;
}

.preset-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(58px, 1fr));
  gap: 10px;
}

.preset-btn {
  border: 1px solid #e6e2d8;
  background: #ffffff;
  border-radius: 12px;
  padding: 6px 4px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  transition: all 0.2s;
}

.preset-btn img {
  width: 42px;
  height: 42px;
  border-radius: 50%;
}

.preset-btn span {
  font-size: 0.72rem;
  color: #475569;
  white-space: nowrap;
}

.preset-btn:hover {
  border-color: #b86b35;
}

.preset-btn.active {
  border-color: #2d6a4f;
  background: #edf4ef;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 18px;
}

.field-group label {
  display: block;
  font-size: 0.84rem;
  font-weight: 600;
  color: #1b4332;
  margin-bottom: 6px;
}

.field-group input {
  width: 100%;
  height: 42px;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 0 13px;
  font: inherit;
  color: #0f172a;
  outline: none;
}

.field-group input:disabled {
  background: #faf9f6;
  color: #706958;
  cursor: not-allowed;
}

.field-group input:focus:not(:disabled) {
  border-color: #2d6a4f;
  box-shadow: 0 0 0 3px rgba(27, 67, 50, 0.12);
}

.form-error {
  margin-top: 14px;
  padding: 10px 14px;
  border-radius: 10px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: 0.86rem;
}

.form-actions { margin-top: 22px; }
.avatar-error { margin: -10px 0 18px; }

@media (max-width: 1024px) {
  .stats-overview { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .profile-layout { grid-template-columns: minmax(0, 1fr); }
}

@media (max-width: 680px) {
  .fav-grid,
  .form-grid,
  .detail-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .profile-page { padding: 12px 0 48px; }
  .profile-page > .container {
    display: flex;
    flex-direction: column;
  }
  .stats-overview {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px;
    margin-bottom: 12px;
    order: 1;
  }
  .profile-layout {
    gap: 12px;
    order: 2;
  }
  .trend-overview {
    margin-top: 12px;
    margin-bottom: 0;
    order: 3;
  }
  .trend-empty-card {
    padding: 14px 16px;
    gap: 10px;
  }
  .stat-card {
    gap: 8px;
    padding: 10px 12px;
  }
  .stat-icon {
    width: 34px;
    height: 34px;
  }
  .stat-value {
    font-size: 1.08rem;
  }
  .stat-label {
    font-size: 0.74rem;
  }
  .profile-sidebar {
    padding: 12px;
  }
  .user-card {
    display: grid;
    grid-template-columns: 44px minmax(0, 1fr);
    grid-template-rows: auto auto;
    column-gap: 10px;
    align-items: center;
    text-align: left;
    padding-bottom: 10px;
  }
  .avatar-wrapper {
    grid-row: 1 / 3;
    width: 44px;
    height: 44px;
    margin: 0;
  }
  .avatar-placeholder {
    font-size: 1.15rem;
  }
  .display-name {
    font-size: 0.96rem;
    margin-bottom: 1px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .display-sub {
    font-size: 0.76rem;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .sidebar-nav {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 6px;
    padding-top: 10px;
  }
  .nav-btn {
    padding: 8px 10px;
    gap: 6px;
    font-size: 0.84rem;
    border-radius: 10px;
    min-width: 0;
  }
  .nav-btn span:not(.nav-badge) {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .panel-card {
    padding: 14px 12px;
  }
  .panel-head {
    flex-wrap: wrap;
    padding-bottom: 12px;
    margin-bottom: 12px;
  }
  .panel-head h2 {
    font-size: 1.15rem;
  }
  .status-pills {
    gap: 6px;
    margin-bottom: 14px;
  }
  .pill-btn {
    padding: 6px 12px;
  }
  .order-header {
    padding: 10px 12px;
  }
  .order-body {
    flex-direction: column;
    align-items: flex-start;
    padding: 12px;
  }
  .order-thumb {
    width: 100%;
    height: 150px;
  }
  .order-price-col {
    text-align: left;
  }
  .order-footer {
    padding: 10px 12px;
  }
  .inquiry-card {
    padding: 14px 12px;
  }
  .inquiry-time {
    margin-left: 0;
  }
  .avatar-picker-block {
    flex-direction: column;
    align-items: stretch;
    padding: 14px;
  }
  .preset-grid {
    grid-template-columns: repeat(3, 1fr);
  }
  .detail-grid {
    gap: 10px 12px;
  }
  .expand-link,
  .unfav-btn,
  .avatar-upload {
    min-height: 44px;
    min-width: 44px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
  }
  .profile-preference-strip {
    flex-wrap: wrap;
  }
}

@media (max-width: 380px) {
  .stats-overview {
    gap: 8px;
  }
  .stat-card {
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
    padding: 10px;
  }
  .stat-value {
    font-size: 1.05rem;
  }
}
</style>
