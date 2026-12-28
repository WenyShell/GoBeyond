<template>
  <div class="ai-assistant-root">
    <!-- 右下角克制悬浮入口 -->
    <button
      v-if="!isOpen"
      type="button"
      class="ai-launcher"
      aria-label="打开旅行助理"
      @click="openPanel('chat')"
    >
      <Icon name="compass" :size="18" color="#faf9f6" />
      <span>旅行助理</span>
    </button>

    <!-- 对话与配置抽屉（挂载至 body 顶层，避免与悬浮入口共享低层级 stacking context） -->
    <Teleport to="body">
      <transition name="drawer-slide">
        <section
          v-if="isOpen"
          :class="['ai-drawer', { 'is-wide': isWide }]"
          role="dialog"
          aria-label="去远方旅行助理"
        >
        <!-- 顶栏 -->
        <header class="drawer-header">
          <div class="header-left">
            <h2 class="drawer-title">去远方 · 旅行助理</h2>
            <span :class="['engine-badge', engineInfo.isExternal ? 'external' : 'local']">
              <span class="engine-dot"></span>
              {{ engineBadgeText }}
            </span>
          </div>

          <div class="header-actions">
            <button
              type="button"
              class="icon-btn desktop-only"
              :title="isWide ? '切换标准宽度' : '切换宽屏阅读'"
              :aria-label="isWide ? '切换标准宽度' : '切换宽屏阅读'"
              @click="isWide = !isWide"
            >
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                <path v-if="!isWide" d="M15 3h6v6M9 21H3v-6M21 3l-7 7M3 21l7-7" />
                <path v-else d="M4 14h6v6M20 10h-6V4M14 10l7-7M10 14l-7 7" />
              </svg>
            </button>

            <button
              v-if="isAdmin"
              type="button"
              :class="['icon-btn', { active: activeView === 'config' }]"
              :title="activeView === 'config' ? '返回对话' : '外部模型配置'"
              :aria-label="activeView === 'config' ? '返回对话' : '外部模型配置'"
              @click="toggleConfigView"
            >
              <Icon name="settings" :size="16" />
            </button>

            <button
              v-if="activeView === 'chat'"
              type="button"
              class="icon-btn"
              title="清空对话"
              aria-label="清空对话"
              @click="handleClearSession"
            >
              <Icon name="refresh" :size="16" />
            </button>

            <button
              type="button"
              class="icon-btn"
              title="关闭"
              aria-label="关闭旅行助理"
              @click="isOpen = false"
            >
              <Icon name="close" :size="16" />
            </button>
          </div>
        </header>

        <!-- 视图一：对话主区域 -->
        <template v-if="activeView === 'chat'">
          <div ref="messagesRef" class="chat-scroll">
            <!-- 首屏引导 -->
            <div v-if="messages.length === 0" class="welcome-box">
              <p class="welcome-lead">
                我可以帮你按预算和天数筛线路、对比不同目的地报价、查询本人订单与咨询进度，也可以直接整理预订单或定制咨询单。
              </p>
              <div class="starter-list">
                <button
                  v-for="prompt in starterPrompts"
                  :key="prompt"
                  type="button"
                  class="starter-btn"
                  @click="sendMessage(prompt)"
                >
                  <span>{{ prompt }}</span>
                  <Icon name="arrow-right" :size="14" color="#6f6c64" />
                </button>
              </div>
            </div>

            <!-- 对话消息流 -->
            <div v-else class="message-list">
              <div
                v-for="msg in messages"
                :key="msg.id"
                :class="['msg-row', `role-${msg.role}`]"
              >
                <div v-if="msg.pending" class="ai-live-step" role="status">
                  <span class="typing-dot" aria-hidden="true"></span>
                  {{ msg.currentStep || '正在整理回复…' }}
                </div>
                <details v-else-if="msg.displaySteps?.length" class="ai-step-details">
                  <summary>查看处理步骤（{{ msg.displaySteps.length }}）</summary>
                  <ol>
                    <li v-for="(step, index) in msg.displaySteps" :key="index">{{ formatToolStep(step) }}</li>
                  </ol>
                </details>

                <div v-if="msg.content" :class="['msg-bubble', { 'is-error': msg.isError }]">
                  <div v-if="msg.role === 'assistant' && !msg.isError" class="ai-markdown" v-html="renderAssistantMarkdown(msg.content)"></div>
                  <p v-else class="msg-text">{{ msg.content }}</p>
                </div>

                <!-- 结构化富卡片区 -->
                <div v-if="msg.cards && msg.cards.length > 0" class="cards-stack">
                  <template v-for="(card, cIdx) in msg.cards" :key="`${msg.id}-c-${cIdx}`">
                    <!-- 1. 推荐线路卡片（tour_list） -->
                    <div v-if="card.type === 'tour_list'" class="rich-card">
                      <div class="rich-card-head">
                        <strong>{{ card.payload.title || '推荐线路' }}</strong>
                        <span class="rich-meta">{{ getCardTours(card.payload).length }} 条</span>
                      </div>
                      <div class="mini-tour-list">
                        <article
                          v-for="tour in getCardTours(card.payload)"
                          :key="tour.id || tour.title"
                          class="mini-tour-item"
                        >
                          <img
                            :src="resolveImageUrl(tour.image || tour.coverImage)"
                            :alt="tour.title"
                            class="mini-tour-img"
                            @error="handleImageError"
                          />
                          <div class="mini-tour-info">
                            <h4>{{ tour.title || tour.name }}</h4>
                            <RecommendationReason :value="tour.recommendReason" quiet />
                            <div v-if="tour.matchTags?.length" class="mini-match-tags">
                              <span v-for="tag in tour.matchTags" :key="tag">{{ tag }}</span>
                            </div>
                            <div class="mini-tour-meta">
                              <span>{{ tour.duration || (tour.days ? `${tour.days}天` : '多日游') }}</span>
                              <span>{{ Number(tour.rating || 4.8).toFixed(1) }} 分</span>
                              <strong class="mini-price">¥{{ tour.price }}起</strong>
                            </div>
                            <div class="mini-tour-actions">
                              <button type="button" class="mini-btn outline" @click="goToPath(`/tour/${tour.id}`)">
                                看详情
                              </button>
                              <button
                                type="button"
                                class="mini-btn primary"
                                @click="sendMessage(`帮我预订「${tour.title || tour.name}」，2 个成人`)"
                              >
                                帮我预订
                              </button>
                              <button v-if="tour.id != null" type="button" class="mini-tour-favorite"
                                :aria-label="isTourFavorite(tour.id) ? '取消收藏' : '收藏线路'"
                                :title="isTourFavorite(tour.id) ? '取消收藏' : '收藏线路'"
                                :aria-pressed="isTourFavorite(tour.id)" @click="toggleTourFavorite(tour)">
                                <Icon name="heart" :size="15" :filled="isTourFavorite(tour.id)" />
                              </button>
                            </div>
                          </div>
                        </article>
                      </div>
                    </div>

                    <!-- 2. 线路对比卡片（tour_compare） -->
                    <div v-else-if="card.type === 'tour_compare'" class="rich-card">
                      <div class="rich-card-head">
                        <strong>{{ card.payload.title || '线路对比' }}</strong>
                      </div>
                      <div class="compare-table-wrap">
                        <table class="compare-table">
                          <thead>
                            <tr>
                              <th>线路</th>
                              <th>天数</th>
                              <th>价格</th>
                              <th>评分</th>
                              <th>成团</th>
                            </tr>
                          </thead>
                          <tbody>
                            <tr
                              v-for="tour in getCardTours(card.payload)"
                              :key="tour.id || tour.title"
                              class="compare-row"
                              @click="tour.id && goToPath(`/tour/${tour.id}`)"
                            >
                              <td class="compare-title">{{ tour.title || tour.name }}</td>
                              <td>{{ tour.duration || (tour.days ? `${tour.days}天` : '-') }}</td>
                              <td class="compare-price">¥{{ tour.price }}</td>
                              <td>{{ Number(tour.rating || 4.8).toFixed(1) }}</td>
                              <td>{{ formatGroupSize(tour.groupSize, '人团') }}</td>
                            </tr>
                          </tbody>
                        </table>
                      </div>
                    </div>

                    <!-- 3. order_draft（两步生单第一步） -->
                    <div v-else-if="card.type === 'order_draft'" class="rich-card draft-card">
                      <div class="rich-card-head">
                        <strong>预订单确认</strong>
                        <span v-if="card.confirmed" class="done-tag">已提交</span>
                      </div>
                      <p class="draft-title">{{ card.form.tourTitle }}</p>
                      <div class="draft-grid">
                        <div class="draft-date">
                          <label :for="`order-date-${msg.id}-${cIdx}`">出发日期</label>
                          <DatePicker
                            :id="`order-date-${msg.id}-${cIdx}`"
                            v-model="card.form.departureDate"
                            aria-label="出发日期"
                            :disabled="card.confirmed || card.submitting"
                          />
                        </div>
                        <label>
                          成人 / 儿童
                          <div class="inline-pair">
                            <input v-model.number="card.form.adultCount" type="number" min="1" max="20" :disabled="card.confirmed || card.submitting" />
                            <span>成人</span>
                            <input v-model.number="card.form.childCount" type="number" min="0" max="20" :disabled="card.confirmed || card.submitting" />
                            <span>儿童</span>
                          </div>
                        </label>
                        <label>
                          联系人
                          <input v-model="card.form.contactName" type="text" placeholder="姓名" :disabled="card.confirmed || card.submitting" />
                        </label>
                        <label>
                          联系电话
                          <input v-model="card.form.contactPhone" type="tel" placeholder="11 位手机号" :disabled="card.confirmed || card.submitting" />
                        </label>
                        <label class="full">
                          备注（选填）
                          <input v-model="card.form.remark" type="text" placeholder="房型、忌口或其他说明" :disabled="card.confirmed || card.submitting" />
                        </label>
                      </div>
                      <div class="draft-footer">
                        <div class="draft-total">
                          <span>核算总价</span>
                          <strong>¥{{ computeDraftTotal(card) }}</strong>
                        </div>
                        <Button
                          v-if="!card.confirmed"
                          type="primary"
                          size="small"
                          :loading="card.submitting"
                          :disabled="card.submitting"
                          @click="handleConfirmOrder(card)"
                        >
                          {{ card.submitting ? '生成中...' : '确认生成预订单' }}
                        </Button>
                      </div>
                      <p v-if="card.error" class="card-error">{{ card.error }}</p>
                    </div>

                    <div v-else-if="card.type === 'custom_itinerary'" class="rich-card plan-card">
                      <h3 class="plan-title">{{ card.payload.title }}</h3>
                      <dl class="plan-overview">
                        <div v-if="card.payload.days">
                          <dt>行程</dt><dd>{{ card.payload.days }} 天</dd>
                        </div>
                        <div v-if="card.payload.peopleCount">
                          <dt>人数</dt><dd>{{ card.payload.peopleCount }} 人</dd>
                        </div>
                        <div v-if="card.payload.totalBudget != null">
                          <dt>总预算</dt><dd>{{ formatItineraryBudget(card.payload.totalBudget) }}</dd>
                        </div>
                      </dl>
                      <dl v-if="card.payload.budgetBreakdown.length" class="plan-budget">
                        <div v-for="(item, index) in card.payload.budgetBreakdown" :key="index">
                          <dt>{{ item.label }}</dt>
                          <dd>{{ formatItineraryBudget(item.amount) }}</dd>
                        </div>
                      </dl>
                      <details v-for="(day, index) in card.payload.dailyPlan" :key="index" class="plan-day">
                        <summary>
                          <span>第 {{ day.day }} 天</span>
                          <strong v-if="day.title">{{ day.title }}</strong>
                        </summary>
                        <dl v-if="day.activities.length" class="plan-activities">
                          <div v-for="activity in day.activities" :key="activity.label">
                            <dt>{{ activity.label }}</dt>
                            <dd>{{ activity.text }}</dd>
                          </div>
                        </dl>
                      </details>
                      <div class="plan-actions">
                        <button type="button" class="mini-btn outline" @click="copyItinerary(card)">复制行程</button>
                        <button type="button" class="mini-btn primary" @click="openItineraryInquiry(msg, card)">
                          {{ card.inquiryDraft ? '查看定制咨询单' : '转为定制咨询单' }}
                        </button>
                      </div>
                    </div>

                    <div v-else-if="card.type === 'packing_checklist'" class="rich-card packing-card">
                      <div class="rich-card-head">
                        <h3>{{ card.payload.title || '打包清单' }}</h3>
                        <span v-if="packingTotal(card)" class="rich-meta" aria-live="polite">
                          已备 {{ packingChecked(card) }} / {{ packingTotal(card) }} 件
                        </span>
                      </div>
                      <template v-if="packingTotal(card)">
                        <progress :value="packingChecked(card)" :max="packingTotal(card)" aria-label="打包进度"></progress>
                        <fieldset v-for="(group, index) in card.payload.groups" :key="index" class="packing-group">
                          <legend>{{ group.label }}</legend>
                          <label v-for="item in group.items" :key="item.key" class="packing-item">
                            <input
                              type="checkbox"
                              :checked="card.checkedItems.includes(item.key)"
                              @change="togglePackingItem(card, item.key, $event.target.checked)"
                            />
                            <span>{{ item.text }}</span>
                          </label>
                        </fieldset>
                      </template>
                      <p v-else class="empty-inline">这份清单还没有物品。</p>
                    </div>

                    <!-- 4. 咨询草稿卡片（inquiry_draft） -->
                    <div v-else-if="card.type === 'inquiry_draft'" :id="`inquiry-draft-${msg.id}-${cIdx}`" class="rich-card draft-card">
                      <div class="rich-card-head">
                        <strong>咨询单确认</strong>
                        <span v-if="card.confirmed" class="done-tag">已提交</span>
                      </div>
                      <div class="draft-grid">
                        <label>
                          目的地 / 线路
                          <input v-model="card.form.destination" type="text" placeholder="目的地或线路名" :disabled="card.confirmed || card.submitting" />
                        </label>
                        <label>
                          咨询类型
                          <select v-model="card.form.type" :disabled="card.confirmed || card.submitting">
                            <option v-for="(label, val) in inquiryTypes" :key="val" :value="val">{{ label }}</option>
                          </select>
                        </label>
                        <label>
                          联系人
                          <input v-model="card.form.name" type="text" placeholder="姓名" :disabled="card.confirmed || card.submitting" />
                        </label>
                        <label>
                          联系电话
                          <input v-model="card.form.phone" type="tel" placeholder="联系电话" :disabled="card.confirmed || card.submitting" />
                        </label>
                        <label class="full">
                          咨询内容
                          <textarea v-model="card.form.content" rows="2" :disabled="card.confirmed || card.submitting"></textarea>
                        </label>
                      </div>
                      <div class="draft-footer">
                        <span class="draft-hint">提交后可在个人中心查看顾问回复</span>
                        <Button
                          v-if="!card.confirmed"
                          type="primary"
                          size="small"
                          :loading="card.submitting"
                          :disabled="card.submitting"
                          @click="handleConfirmInquiry(card)"
                        >
                          {{ card.submitting ? '提交中...' : '确认提交咨询单' }}
                        </Button>
                      </div>
                      <p v-if="card.error" class="card-error">{{ card.error }}</p>
                    </div>

                    <!-- 5. 预订单回执卡片（order_receipt） -->
                    <div v-else-if="card.type === 'order_receipt'" class="rich-card receipt-card">
                      <div class="receipt-head">
                        <Icon name="check-circle" :size="18" color="#1b4332" />
                        <strong>预订单已生成</strong>
                      </div>
                      <div class="receipt-rows">
                        <div><span>订单号</span><strong>{{ card.payload.orderNo || card.payload.order_no || '-' }}</strong></div>
                        <div v-if="card.payload.tourTitle"><span>线路</span><strong>{{ card.payload.tourTitle }}</strong></div>
                        <div v-if="card.payload.totalAmount != null"><span>金额</span><strong class="receipt-price">¥{{ card.payload.totalAmount }}</strong></div>
                        <div v-if="card.payload.statusText || card.payload.status != null"><span>状态</span><strong>{{ card.payload.statusText || '待支付' }}</strong></div>
                      </div>
                      <button type="button" class="receipt-link" @click="goToPath('/profile?tab=orders')">
                        去个人中心查看订单
                      </button>
                    </div>

                    <!-- 6. 咨询单回执卡片（inquiry_receipt） -->
                    <div v-else-if="card.type === 'inquiry_receipt'" class="rich-card receipt-card">
                      <div class="receipt-head">
                        <Icon name="check-circle" :size="18" color="#1b4332" />
                        <strong>咨询单已提交</strong>
                      </div>
                      <div class="receipt-rows">
                        <div><span>咨询编号</span><strong>{{ card.payload.inquiryNo || card.payload.inquiry_no || '-' }}</strong></div>
                        <div v-if="card.payload.statusText || card.payload.status"><span>状态</span><strong>{{ card.payload.statusText || '待顾问跟进' }}</strong></div>
                      </div>
                      <button type="button" class="receipt-link" @click="goToPath('/profile?tab=inquiries')">
                        去个人中心查看咨询
                      </button>
                    </div>

                    <!-- 7. 我的近期记录卡片（my_records） -->
                    <div v-else-if="card.type === 'my_records'" class="rich-card">
                      <div class="rich-card-head">
                        <strong>我的近期记录</strong>
                        <button type="button" class="link-mini" @click="goToPath('/profile?tab=orders')">查看全部</button>
                      </div>
                      <div v-if="getCardOrders(card.payload).length > 0" class="record-section">
                        <span class="record-subhead">最近订单</span>
                        <div
                          v-for="ord in getCardOrders(card.payload)"
                          :key="ord.orderNo || ord.id"
                          class="record-row"
                          @click="goToPath('/profile?tab=orders')"
                        >
                          <div class="record-main">
                            <strong>{{ ord.tourTitle || ord.orderNo }}</strong>
                            <span>{{ ord.departureDate || '' }} · ¥{{ ord.totalAmount }}</span>
                          </div>
                          <span class="record-status">{{ ord.statusText || formatOrderStatus(ord.status) }}</span>
                        </div>
                      </div>
                      <div v-if="getCardInquiries(card.payload).length > 0" class="record-section">
                        <span class="record-subhead">最近咨询</span>
                        <div
                          v-for="inq in getCardInquiries(card.payload)"
                          :key="inq.inquiryNo || inq.id"
                          class="record-row"
                          @click="goToPath('/profile?tab=inquiries')"
                        >
                          <div class="record-main">
                            <strong>{{ inq.inquiryNo || '咨询记录' }}</strong>
                            <span>{{ inq.content || inq.destination || '' }}</span>
                          </div>
                          <span class="record-status">{{ inq.statusText || inq.status || '已提交' }}</span>
                        </div>
                      </div>
                      <p v-if="getCardOrders(card.payload).length === 0 && getCardInquiries(card.payload).length === 0" class="empty-inline">
                        当前还没有订单或咨询记录。
                      </p>
                    </div>

                    <!-- 8. 登录引导卡片（auth_required） -->
                    <div v-else-if="card.type === 'auth_required'" class="rich-card auth-card">
                      <p>{{ card.payload.message || '这项操作需要先登录您的账号。' }}</p>
                      <Button type="primary" size="small" @click="goToLogin">前往登录</Button>
                    </div>
                  </template>
                </div>
                <div v-if="msg.id === latestAssistant?.id && !msg.pending && !sending && latestSuggestions.length" class="follow-up-list" aria-label="接着聊">
                  <template v-for="(suggestion, index) in latestSuggestions" :key="index">
                    <RouterLink v-if="suggestion.destination" :to="suggestion.destination" class="follow-up" @click="isOpen = false">
                      {{ suggestion.label }}
                      <Icon name="arrow-right" :size="12" />
                    </RouterLink>
                    <button v-else type="button" class="follow-up" @click="sendMessage(suggestion.prompt)">
                      {{ suggestion.label }}
                    </button>
                  </template>
                </div>
              </div>
            </div>
          </div>

          <!-- 底部输入栏 -->
          <form class="chat-composer" @submit.prevent="handleSubmitInput">
            <p v-if="incomingPrompt" class="pending-compare-prompt">
              <button type="button" class="travel-text-action" :disabled="!canInsertPrompt"
                @click="insertComparePrompt">插入线路对比问题</button>
            </p>
            <p v-if="speechState !== 'idle'" class="speech-status" role="status">
              {{ speechState === 'listening' ? '正在聆听… 点击麦克风停止' : '正在开启麦克风…' }}
            </p>
            <textarea
              ref="composerInputRef"
              v-model="composerText"
              rows="1"
              placeholder="问问目的地、预算、日期或订单…"
              aria-label="输入旅行问题"
              :disabled="sending"
              @compositionstart="composingDraft = true"
              @compositionend="finishDraftComposition"
              @keydown.enter.exact="handleComposerEnter"
            ></textarea>
            <button
              type="button"
              :class="['speech-btn', { 'is-listening': speechState === 'listening' }]"
              :title="speechButtonLabel"
              :aria-label="speechButtonLabel"
              :aria-pressed="speechState !== 'idle'"
              :disabled="sending"
              @click="toggleSpeech"
            >
              <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" aria-hidden="true">
                <rect x="9" y="3" width="6" height="12" rx="3" />
                <path d="M5 11v1a7 7 0 0 0 14 0v-1M12 19v3m-3 0h6" />
              </svg>
            </button>
            <button v-if="sending" type="button" class="send-btn stop-btn" @click="cancelReply">停止</button>
            <button v-else type="submit" class="send-btn" :disabled="!inputText.trim()">发送</button>
          </form>
        </template>

        <!-- 视图二：内嵌外部模型配置面板（仅管理员可见） -->
        <div v-else-if="isAdmin" class="config-scroll">
          <div class="config-head-row">
            <div>
              <h3>外部模型配置</h3>
              <p>接入兼容 OpenAI 协议的模型服务后，助理会启用大模型推理；未配置时自动以本地数据模式运行。</p>
            </div>
            <button type="button" class="link-mini" @click="activeView = 'chat'">返回对话</button>
          </div>

          <!-- 服务商快捷预设 -->
          <div class="preset-block">
            <span class="field-title">常用服务商预设</span>
            <div class="provider-grid">
              <button
                v-for="preset in PROVIDER_PRESETS"
                :key="preset.key"
                type="button"
                :class="['provider-btn', { active: selectedProvider === preset.key }]"
                @click="applyProviderPreset(preset)"
              >
                {{ preset.label }}
              </button>
            </div>
          </div>

          <form class="config-form" @submit.prevent="handleSaveConfig">
            <label class="cfg-field">
              <span>Base URL</span>
              <input v-model="configForm.baseUrl" type="url" placeholder="例如 https://api.deepseek.com" />
            </label>

            <label class="cfg-field">
              <span>API Key</span>
              <input
                v-model="configForm.apiKey"
                type="password"
                autocomplete="off"
                :placeholder="configMeta.maskedApiKey ? `已配置（${configMeta.maskedApiKey}），留空则保留原 Key` : '请输入 API Key'"
              />
            </label>

            <label class="cfg-field">
              <span>Model 名称</span>
              <input v-model="configForm.model" type="text" placeholder="例如 deepseek-chat / qwen-plus" />
            </label>

            <div class="cfg-row-2">
              <label class="cfg-field">
                <span>Temperature（{{ configForm.temperature }}）</span>
                <div class="slider-row">
                  <input v-model.number="configForm.temperature" type="range" min="0" max="2" step="0.1" />
                  <input v-model.number="configForm.temperature" type="number" min="0" max="2" step="0.1" class="num-mini" />
                </div>
              </label>

              <label class="cfg-field">
                <span>Max Tokens</span>
                <input v-model.number="configForm.maxTokens" type="number" min="128" max="16384" step="128" />
              </label>
            </div>

            <div v-if="testResult.text" :class="['test-banner', testResult.ok ? 'ok' : 'fail']">
              {{ testResult.text }}
            </div>

            <div class="config-actions">
              <Button type="primary" native-type="submit" :loading="configBusy.save" :disabled="anyConfigBusy">
                {{ configBusy.save ? '保存中...' : '保存配置' }}
              </Button>
              <Button :loading="configBusy.test" :disabled="anyConfigBusy" @click="handleTestConfig">
                {{ configBusy.test ? '测试中...' : '测试连通性' }}
              </Button>
              <Button type="text" :loading="configBusy.reset" :disabled="anyConfigBusy" @click="handleResetConfig">
                恢复默认
              </Button>
            </div>
          </form>
        </div>
        </section>
      </transition>
    </Teleport>
  </div>
</template>

<script setup>
/** 旅行助理处理对话、富卡片、语音和配置。无 Props 或 Emits，全局事件可打开面板或带入对比问题。 */
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { aiApi } from '@/api'
import RecommendationReason from '@/components/RecommendationReason.vue'
import { Button, DatePicker, Icon } from '@/components/ui'
import { Message } from '@/utils/message'
import { handleImageError, resolveImageUrl } from '@/utils/media'
import { formatGroupSize } from '@/utils/normalize'
import {
  computeOrderDraftTotal,
  formatItineraryBudget,
  itineraryToText,
  normalizeAiCard,
  savePackingChecks
} from '@/utils/aiCards'
import { resolveAiPageLink } from '@/utils/aiNavigation'
import { isUnauthorized } from '@/utils/chatStream'
import { isCanceledRequest, requestErrorMessage, requestErrorStatus } from '@/utils/requestError'
import { renderAssistantMarkdown } from '@/utils/markdown'
import { createSpeechInput } from '@/utils/speechInput'
import { inquiryTypes } from '@/utils/inquiry'
import { isFavorite, toggleFavorite } from '@/utils/favorites'
import { compareDrawerOpen } from '@/utils/compare'
import { preferencesOpen } from '@/utils/preferences'
import { clearAuthSession, hasActiveSession, resolveSafeReturn } from '@/router/inquiryReturn'
import { accountStorage } from '@/utils/session'

const router = useRouter()
const route = useRoute()

const authRevision = ref(0)
const isAdmin = computed(() => {
  authRevision.value
  return String(accountStorage.getItem('role') ?? '') === '1'
})
// 退出登录、切换账号或角色被降级时，立即离开管理员配置视图。
watch(isAdmin, admin => {
  if (!admin && activeView.value === 'config') activeView.value = 'chat'
})
const isOpen = ref(false)
const isWide = ref(false)
const activeView = ref('chat')
const inputText = ref('')
const sending = ref(false)
const incomingPrompt = ref('')
const favoriteRevision = ref(0)
const messagesRef = ref(null)
const composerInputRef = ref(null)
const speechState = ref('idle')
const speechButtonLabel = computed(() => speechState.value === 'idle' ? '开始语音输入' : '停止语音输入')
let speechRange = null
const composingDraft = ref(false)
let queuedTranscript = null

const canInsertPrompt = computed(() => !sending.value && speechState.value === 'idle' && !composingDraft.value)
const syncFavoriteCards = () => { favoriteRevision.value++; authRevision.value++ }
const isTourFavorite = id => {
  void favoriteRevision.value
  return isFavorite('tours', id)
}
const toggleTourFavorite = tour => toggleFavorite('tours', tour)

const speechInput = createSpeechInput({
  onState(state) {
    speechState.value = state
    if (state === 'idle' && queuedTranscript === null) speechRange = null
  },
  onTranscript({ text }) {
    if (composingDraft.value) queuedTranscript = text
    else updateSpeechDraft(text)
  },
  onError: message => Message.warning(message)
})

function updateSpeechDraft(text) {
  if (!speechRange) return
  const { start, end } = speechRange
  const previous = inputText.value
  const before = previous.slice(0, start)
  const segment = text && before && !/\s$/.test(before) ? ` ${text}` : text
  const updated = before + segment + previous.slice(end)
  const nextEnd = start + segment.length
  speechRange.end = nextEnd
  if (updated === previous) return

  const input = composerInputRef.value
  const selection = input && input === document.activeElement ? [input.selectionStart, input.selectionEnd, input.selectionDirection] : null
  inputText.value = updated
  if (selection) {
    const move = position => position >= end ? position + nextEnd - end : Math.min(position, nextEnd)
    nextTick(() => {
      if (input === document.activeElement && input.value === updated) {
        input.setSelectionRange(move(selection[0]), move(selection[1]), selection[2])
      }
    })
  }
}

const composerText = computed({
  get: () => inputText.value,
  set: (updated) => {
    const previous = inputText.value
    inputText.value = updated
    if (!speechRange || previous === updated) return

    // 根据前后公共文本找出手动修改范围，让后续识别只覆盖语音区间。
    let start = 0
    while (start < previous.length && start < updated.length && previous[start] === updated[start]) start++
    let end = previous.length
    let newEnd = updated.length
    while (end > start && newEnd > start && previous[end - 1] === updated[newEnd - 1]) {
      end--
      newEnd--
    }
    if (end <= speechRange.start) {
      speechRange.start += newEnd - end
      speechRange.end += newEnd - end
    } else if (start < speechRange.end) {
      // 用户直接改写了语音区间，停止识别并保留手动修改。
      stopSpeech()
    }
  }
})

function finishDraftComposition() {
  composingDraft.value = false
  nextTick(() => {
    const text = queuedTranscript
    queuedTranscript = null
    if (text !== null) updateSpeechDraft(text)
    if (speechState.value === 'idle') speechRange = null
  })
}

function stopSpeech() {
  speechRange = null
  queuedTranscript = null
  composingDraft.value = false
  speechInput.stop()
}

function toggleSpeech() {
  if (speechState.value !== 'idle') {
    stopSpeech()
    return
  }
  if (sending.value) return
  speechRange = { start: inputText.value.length, end: inputText.value.length }
  if (!speechInput.start()) speechRange = null
}

watch([isOpen, activeView], ([open, view]) => {
  if (!open || view !== 'chat') stopSpeech()
}, { flush: 'sync' })


const SESSION_KEY = 'gobeyond:ai:sessionId'
function storedAssistantSession() {
  try { return sessionStorage.getItem(SESSION_KEY) } catch { return null }
}
function persistAssistantSession(id) {
  try { sessionStorage.setItem(SESSION_KEY, id) } catch { /* 会话仍可在当前页面使用。 */ }
}
const sessionId = ref(storedAssistantSession() || `sess_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`)
persistAssistantSession(sessionId.value)

const messages = ref([])
let activeReply = null
const packingChecksById = new Map()

const latestAssistant = computed(() => messages.value.findLast(msg => msg.role === 'assistant'))
const latestSuggestions = computed(() => {
  const { followUps, pageLink } = latestAssistant.value?.metadata || {}
  const suggestions = (Array.isArray(followUps) ? followUps : []).map(item => {
    if (item?.pageLink) {
      const link = resolveAiPageLink(router, item.pageLink)
      return link && { ...link, label: item.label || link.label }
    }
    const prompt = typeof item === 'string' ? item : item?.prompt ?? item?.question ?? item?.text ?? item?.label
    return typeof prompt === 'string' && prompt.trim() ? { prompt, label: item?.label || prompt } : null
  })
  return [...suggestions, resolveAiPageLink(router, pageLink)].filter(Boolean)
})

const engineInfo = reactive({
  mode: 'local-fallback',
  model: '',
  isExternal: false
})

const engineBadgeText = computed(() => {
  if (engineInfo.mode === 'spring-ai' && engineInfo.model) {
    return `Spring AI · ${engineInfo.model}`
  }
  return '本地数据模式'
})

const starterPrompts = [
  '帮我规划一份 5 天川西行程并出打包清单',
  '预算 4000 左右，推荐 5 天左右的川西或云南线路',
  '帮我对比一下三亚和九寨沟的在售线路',
  '查一下我最近的订单和咨询进度',
  '帮我预订三亚 5 日纯玩游，2 个成人，下周五出发'
]

const PROVIDER_PRESETS = [
  { key: 'deepseek', label: 'DeepSeek', baseUrl: 'https://api.deepseek.com', model: 'deepseek-chat' },
  { key: 'qwen', label: '通义千问', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode', model: 'qwen-plus' },
  { key: 'openai', label: 'OpenAI', baseUrl: 'https://api.openai.com', model: 'gpt-4o-mini' },
  { key: 'zhipu', label: '智谱 GLM', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', model: 'glm-4-flash' },
  { key: 'kimi', label: 'Moonshot Kimi', baseUrl: 'https://api.moonshot.cn', model: 'moonshot-v1-8k' },
  { key: 'custom', label: '自定义', baseUrl: '', model: '' }
]

const selectedProvider = ref('custom')
const configForm = reactive({
  baseUrl: '',
  apiKey: '',
  model: '',
  temperature: 0.7,
  maxTokens: 2048
})
const configMeta = reactive({
  maskedApiKey: '',
  configured: false,
  baseUrl: ''
})
const configBusy = reactive({
  save: false,
  test: false,
  reset: false
})
const testResult = reactive({
  ok: true,
  text: ''
})

const anyConfigBusy = computed(() => configBusy.save || configBusy.test || configBusy.reset)

const scrollToBottom = async () => {
  await nextTick()
  if (messagesRef.value) {
    messagesRef.value.scrollTop = messagesRef.value.scrollHeight
  }
}

const normalizeCard = (rawCard) => {
  const normalized = normalizeAiCard(rawCard)
  if (!normalized) return null
  if (normalized.type === 'packing_checklist' && normalized.id) {
    if (!packingChecksById.has(normalized.id)) packingChecksById.set(normalized.id, normalized.checkedItems)
    normalized.checkedItems = packingChecksById.get(normalized.id)
  }
  if (normalized.type === 'order_draft' || normalized.type === 'inquiry_draft') {
    return reactive(normalized)
  }
  return normalized
}

const getCardTours = (payload) => {
  if (Array.isArray(payload)) return payload
  const list = payload?.tours || payload?.items || payload?.list || []
  return Array.isArray(list) ? list : []
}

const getCardOrders = (payload) => {
  const list = payload?.orders || []
  return Array.isArray(list) ? list : []
}

const getCardInquiries = (payload) => {
  const list = payload?.inquiries || []
  return Array.isArray(list) ? list : []
}

const computeDraftTotal = (card) => computeOrderDraftTotal(card)

const formatToolStep = (step) => {
  if (typeof step === 'string') return step
  return step?.summary || step?.label || step?.message || step?.text || step?.step || step?.name || '正在处理…'
}

const formatOrderStatus = (status) => {
  const map = { 0: '待支付', 1: '已支付', 2: '已确认', 3: '已完成', 4: '已取消', 5: '已退款' }
  return map[Number(status)] || '处理中'
}

const syncEngineFromResponse = (res) => {
  if (!res || typeof res !== 'object') return
  const mode = String(res.mode || '').toLowerCase()
  const model = res.model || ''
  if (mode === 'spring-ai' && model) {
    engineInfo.mode = 'spring-ai'
    engineInfo.model = model
    engineInfo.isExternal = true
  } else {
    engineInfo.mode = mode || 'local-fallback'
    engineInfo.model = ''
    engineInfo.isExternal = false
  }
}

const loadConfig = async () => {
  try {
    const res = await aiApi.getConfig()
    if (res && typeof res === 'object') {
      configForm.baseUrl = res.baseUrl || ''
      configMeta.baseUrl = configForm.baseUrl
      configForm.apiKey = ''
      configForm.model = res.model || ''
      configForm.temperature = res.temperature != null ? Number(res.temperature) : 0.7
      configForm.maxTokens = res.maxTokens != null ? Number(res.maxTokens) : 2048
      configMeta.maskedApiKey = res.maskedApiKey || res.apiKeyMasked || ''
      configMeta.configured = Boolean(res.configured || res.hasApiKey || configMeta.maskedApiKey)

      const matched = PROVIDER_PRESETS.find(p => p.baseUrl && configForm.baseUrl.startsWith(p.baseUrl))
      selectedProvider.value = matched ? matched.key : 'custom'

      const mode = String(res.mode || '').toLowerCase()
      const isSpringAi = mode === 'spring-ai' || (
        mode !== 'local-fallback' &&
        Boolean(res.activeExternal || (configMeta.configured && res.baseUrl && res.model && res.model !== 'local-db-engine'))
      )
      engineInfo.mode = isSpringAi ? 'spring-ai' : 'local-fallback'
      engineInfo.model = isSpringAi ? (res.model || '') : ''
      engineInfo.isExternal = isSpringAi && Boolean(res.model)
    }
  } catch {
    // 后端未开启或未配置时静默保持本地数据模式
  }
}

const openPanel = (view = 'chat') => {
  isOpen.value = true
  activeView.value = isAdmin.value && view === 'config' ? 'config' : 'chat'
  if (activeView.value === 'config') loadConfig()
  else scrollToBottom()
}

const toggleConfigView = () => {
  if (!isAdmin.value) return
  testResult.text = ''
  activeView.value = activeView.value === 'config' ? 'chat' : 'config'
  if (activeView.value === 'config') loadConfig()
}

const ensureConfigKey = () => {
  const baseUrl = configForm.baseUrl.trim()
  const key = configForm.apiKey.trim()
  if (baseUrl !== configMeta.baseUrl && !key) {
    testResult.ok = false
    testResult.text = '修改服务地址时请填写对应的新 API Key；地址未改时可留空保留已有 Key。'
    return false
  }
  return true
}

const applyProviderPreset = (preset) => {
  selectedProvider.value = preset.key
  if (preset.baseUrl) configForm.baseUrl = preset.baseUrl
  if (preset.model) configForm.model = preset.model
}

const buildConfigPayload = () => {
  const payload = {
    baseUrl: configForm.baseUrl.trim(),
    model: configForm.model.trim(),
    temperature: Number(configForm.temperature),
    maxTokens: Number(configForm.maxTokens)
  }
  const key = configForm.apiKey.trim()
  if (key) payload.apiKey = key
  return payload
}

const handleSaveConfig = async () => {
  if (anyConfigBusy.value || !ensureConfigKey()) return
  configBusy.save = true
  testResult.text = ''
  try {
    const res = await aiApi.saveConfig(buildConfigPayload())
    Message.success('模型配置已保存')
    configForm.apiKey = ''
    configMeta.baseUrl = configForm.baseUrl.trim()
    if (res && typeof res === 'object') {
      configMeta.maskedApiKey = res.maskedApiKey || res.apiKeyMasked || configMeta.maskedApiKey
      const mode = String(res.mode || '').toLowerCase()
      const hasModel = Boolean(res.model || configForm.model)
      const isSpringAi = mode === 'spring-ai' || (
        mode !== 'local-fallback' && Boolean(res.activeExternal ?? (configForm.baseUrl && hasModel))
      )
      engineInfo.mode = isSpringAi ? 'spring-ai' : 'local-fallback'
      engineInfo.model = isSpringAi ? (res.model || configForm.model) : ''
      engineInfo.isExternal = isSpringAi && hasModel
    } else {
      await loadConfig()
    }
  } catch (error) {
    if (isUnauthorized(error)) {
      // 受保护请求已由全局清理时直接回到登录；兜底防止旧路径遗漏清理。
      if (hasActiveSession()) {
        Message.warning('登录状态已过期，请重新登录')
        goToLogin()
      }
    } else {
      testResult.ok = false
      testResult.text = requestErrorMessage(error, '保存配置失败，请检查参数')
    }
  } finally {
    configBusy.save = false
  }
}

const handleTestConfig = async () => {
  if (anyConfigBusy.value || !ensureConfigKey()) return
  configBusy.test = true
  testResult.text = ''
  const started = Date.now()
  try {
    const res = await aiApi.testConfig(buildConfigPayload())
    if (res && typeof res === 'object' && res.ok === false) {
      testResult.ok = false
      testResult.text = '连通性测试未通过，请核对 Base URL、API Key 与 Model。'
      return
    }
    const latency = res?.latencyMs ?? res?.elapsedMs ?? (Date.now() - started)
    const modelName = res?.model || configForm.model || '当前模型'
    testResult.ok = true
    testResult.text = `连通成功（${modelName}，耗时 ${latency} ms）`
  } catch (error) {
    if (isUnauthorized(error)) {
      if (hasActiveSession()) {
        Message.warning('登录状态已过期，请重新登录')
        goToLogin()
      }
      return
    }
    testResult.ok = false
    testResult.text = requestErrorMessage(error, '连通性测试失败，请核对 Base URL、API Key 与 Model')
  } finally {
    configBusy.test = false
  }
}

const handleResetConfig = async () => {
  if (anyConfigBusy.value) return
  configBusy.reset = true
  testResult.text = ''
  try {
    await aiApi.resetConfig()
    Message.success('已恢复默认配置')
    await loadConfig()
  } catch (error) {
    if (isUnauthorized(error)) {
      if (hasActiveSession()) {
        Message.warning('登录状态已过期，请重新登录')
        goToLogin()
      }
      return
    }
    testResult.ok = false
    testResult.text = requestErrorMessage(error, '恢复默认失败')
  } finally {
    configBusy.reset = false
  }
}

const goToPath = (path) => {
  isOpen.value = false
  router.push(path)
}

const goToLogin = () => {
  clearAuthSession()
  const redirect = resolveSafeReturn(router, route.fullPath)
  isOpen.value = false
  router.push({ name: 'Login', query: redirect ? { redirect } : {} })
}

function handleComposerEnter(event) {
  if (event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  handleSubmitInput()
}

const handleSubmitInput = () => {
  const text = inputText.value.trim()
  if (!text || sending.value) return
  inputText.value = ''
  sendMessage(text)
}

const cancelReply = () => {
  if (!activeReply) return
  const { controller, message } = activeReply
  activeReply = null
  controller.abort()
  messages.value = messages.value.filter(item => item !== message)
  sending.value = false
}

const sendMessage = async (text) => {
  if (!text || sending.value) return
  stopSpeech()
  const stamp = `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`
  const message = reactive({
    id: `a_${stamp}`,
    role: 'assistant',
    content: '',
    pending: true,
    currentStep: '',
    displaySteps: [],
    cards: []
  })
  const controller = new AbortController()
  // 每轮 SSE 独立管理气泡和取消信号，旧轮次结束时无法清除新轮次状态。
  activeReply = { controller, message }
  sending.value = true
  messages.value.push({ id: `u_${stamp}`, role: 'user', content: text }, message)
  scrollToBottom()

  try {
    const res = await aiApi.chatStream({ sessionId: sessionId.value, message: text }, {
      signal: controller.signal,
      onStatus(step) {
        if (controller.signal.aborted) return
        const label = formatToolStep(step)
        message.currentStep = label
        if (message.displaySteps[message.displaySteps.length - 1] !== label) message.displaySteps.push(label)
        scrollToBottom()
      },
      onDelta(delta) {
        if (controller.signal.aborted) return
        message.content += delta
        scrollToBottom()
      },
      onFallback() {
        // 普通请求会返回完整答复，回退前清除流式接口留下的片段。
        message.content = ''
        message.displaySteps = []
        message.currentStep = ''
      }
    })
    if (controller.signal.aborted) return

    const { reply, cards, ...metadata } = res || {}
    if (metadata.sessionId) {
      sessionId.value = metadata.sessionId
      persistAssistantSession(metadata.sessionId)
    }
    syncEngineFromResponse(metadata)
    if (typeof reply === 'string' && reply) message.content = reply
    message.cards = Array.isArray(cards) ? cards.map(normalizeCard).filter(Boolean) : []
    message.metadata = metadata
    if (Array.isArray(metadata.toolSteps) && metadata.toolSteps.length) message.displaySteps = metadata.toolSteps
  } catch (error) {
    if (controller.signal.aborted || isCanceledRequest(error)) return
    if (isUnauthorized(error)) {
      cancelReply()
      Message.warning('登录状态已过期，请重新登录')
      goToLogin()
      return
    }
    if (requestErrorStatus(error) === 403) {
      // 会话归属变化或无权访问：保留当前消息供查看，立即生成新会话 ID 并提示重开。
      const next = createSessionId()
      sessionId.value = next
      persistAssistantSession(next)
      message.isError = true
      message.content = '当前对话已失效，已为你开启新会话，请重新发送问题。'
      return
    }
    message.isError = true
    message.content = requestErrorMessage(error, '请求超时或服务暂不可用，请稍后重试。')
  } finally {
    if (activeReply?.controller === controller) {
      activeReply = null
      message.pending = false
      sending.value = false
      await scrollToBottom()
    }
  }
}

const packingTotal = (card) => card.payload.groups.reduce((total, group) => total + group.items.length, 0)
const packingChecked = (card) => {
  const checked = new Set(card.checkedItems)
  return card.payload.groups.reduce((total, group) => total + group.items.filter(item => checked.has(item.key)).length, 0)
}

const togglePackingItem = (card, key, checked) => {
  const index = card.checkedItems.indexOf(key)
  if (checked && index === -1) card.checkedItems.push(key)
  if (!checked && index !== -1) card.checkedItems.splice(index, 1)
  savePackingChecks(card)
}

const copyItinerary = async (card) => {
  try {
    await navigator.clipboard.writeText(itineraryToText(card.payload))
    Message.success('行程已复制')
  } catch {
    Message.warning('未能复制行程，请检查浏览器的剪贴板权限')
  }
}

const openItineraryInquiry = async (msg, card) => {
  if (!card.inquiryDraft) {
    const { title, destination, peopleCount, totalBudget, travelDate } = card.payload
    const count = Number(peopleCount)
    const form = normalizeCard({
      type: 'inquiry_draft',
      payload: {
        inquiryType: 'custom',
        destination: String(destination || title).slice(0, 100),
        peopleCount: Number.isInteger(count) && count >= 1 && count <= 99 ? count : undefined,
        budget: formatItineraryBudget(totalBudget).slice(0, 50),
        travelDate,
        content: itineraryToText(card.payload).slice(0, 2000)
      }
    })
    card.inquiryDraft = form
    msg.cards.push(form)
  }
  const index = msg.cards.indexOf(card.inquiryDraft)
  await nextTick()
  const draft = document.getElementById(`inquiry-draft-${msg.id}-${index}`)
  draft?.scrollIntoView({ block: 'nearest' })
  draft?.querySelector('input')?.focus({ preventScroll: true })
}

const handleConfirmOrder = async (card) => {
  if (card.submitting || card.confirmed) return
  card.error = ''
  if (!card.form.departureDate) {
    card.error = '请选择出发日期'
    return
  }
  if (!card.form.contactName.trim() || !card.form.contactPhone.trim()) {
    card.error = '请填写联系人姓名与联系电话'
    return
  }
  if (!hasActiveSession()) {
    Message.warning('请先登录后再生成预订单')
    goToLogin()
    return
  }

  card.submitting = true
  try {
    const res = await aiApi.confirmOrder({
      sessionId: sessionId.value,
      tourId: card.form.tourId,
      departureDate: card.form.departureDate,
      adultCount: Number(card.form.adultCount) || 1,
      childCount: Number(card.form.childCount) || 0,
      contactName: card.form.contactName.trim(),
      contactPhone: card.form.contactPhone.trim(),
      remark: card.form.remark.trim()
    })
    card.confirmed = true
    const receiptCard = normalizeCard({
      type: 'order_receipt',
      payload: res?.card?.payload || res?.card?.data || res?.card || res
    })
    messages.value.push({
      id: `r_${Date.now()}`,
      role: 'assistant',
      content: res?.reply || '预订单已生成，可前往个人中心完成支付。',
      cards: receiptCard ? [receiptCard] : []
    })
    await scrollToBottom()
  } catch (error) {
    if (isUnauthorized(error)) {
      if (hasActiveSession()) {
        Message.warning('登录状态已过期，请重新登录')
        goToLogin()
      }
      return
    }
    card.error = requestErrorMessage(error, '生成预订单失败，请重试')
  } finally {
    card.submitting = false
  }
}

const handleConfirmInquiry = async (card) => {
  if (card.submitting || card.confirmed) return
  card.error = ''
  if (!card.form.name.trim() || !card.form.phone.trim() || !card.form.content.trim()) {
    card.error = '请补全联系人、电话与咨询内容'
    return
  }
  if (!hasActiveSession()) {
    Message.warning('请先登录后再提交咨询单')
    goToLogin()
    return
  }

  card.submitting = true
  try {
    const res = await aiApi.confirmInquiry({
      sessionId: sessionId.value,
      name: card.form.name.trim(),
      phone: card.form.phone.trim(),
      type: card.form.type,
      destination: card.form.destination.trim(),
      content: card.form.content.trim(),
      peopleCount: Number(card.form.peopleCount) || 1,
      ...(card.form.travelDate ? { travelDate: card.form.travelDate } : {}),
      ...(card.form.budget ? { budget: card.form.budget } : {})
    })
    card.confirmed = true
    const receiptCard = normalizeCard({
      type: 'inquiry_receipt',
      payload: res?.card?.payload || res?.card?.data || res?.card || res
    })
    messages.value.push({
      id: `ir_${Date.now()}`,
      role: 'assistant',
      content: res?.reply || '咨询单已提交，顾问会尽快回复。',
      cards: receiptCard ? [receiptCard] : []
    })
    await scrollToBottom()
  } catch (error) {
    if (isUnauthorized(error)) {
      if (hasActiveSession()) {
        Message.warning('登录状态已过期，请重新登录')
        goToLogin()
      }
      return
    }
    card.error = requestErrorMessage(error, '提交咨询单失败，请重试')
  } finally {
    card.submitting = false
  }
}

function createSessionId() {
  return `sess_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`
}

function resetAssistantSession(event) {
  stopSpeech()
  cancelReply()
  const oldId = sessionId.value
  const previousToken = typeof event?.detail?.previous === 'string' ? event.detail.previous : ''
  packingChecksById.clear()
  messages.value = []
  inputText.value = ''
  incomingPrompt.value = ''
  sessionId.value = createSessionId()
  try { sessionStorage.removeItem(SESSION_KEY) } catch { /* 存储受限时仍使用内存会话。 */ }
  persistAssistantSession(sessionId.value)
  activeView.value = 'chat'
  configForm.baseUrl = ''
  configForm.apiKey = ''
  configForm.model = ''
  configMeta.maskedApiKey = ''
  configMeta.configured = false
  configMeta.baseUrl = ''
  testResult.ok = true
  testResult.text = ''
  if (oldId) {
    // 用变化前的身份清理服务端旧会话；游客走 Servlet Cookie，登录用户走旧令牌。
    aiApi.clearSession(oldId, previousToken ? { authToken: previousToken } : { anonymous: true }).catch(() => {})
  }
}

let clearingSession = false
const handleClearSession = async () => {
  if (clearingSession) return
  clearingSession = true
  stopSpeech()
  cancelReply()
  const oldId = sessionId.value
  packingChecksById.clear()
  messages.value = []
  sessionId.value = createSessionId()
  persistAssistantSession(sessionId.value)
  try {
    await aiApi.clearSession(oldId)
    Message.success('对话已清空')
  } catch (error) {
    if (isCanceledRequest(error)) return
    if (requestErrorStatus(error) === 403) {
      Message.warning('当前对话已失效，已为你开启新对话')
    } else if (isUnauthorized(error)) {
      if (hasActiveSession()) {
        Message.warning('登录状态已过期，请重新登录')
        goToLogin()
      } else {
        Message.warning('当前对话已失效，已为你开启新对话')
      }
    } else {
      Message.info('本地对话已清空')
    }
  } finally {
    clearingSession = false
  }
}

const handleOpenEvent = (event) => {
  const prompt = typeof event?.detail?.prompt === 'string' ? event.detail.prompt.trim() : ''
  const view = prompt ? 'chat' : event?.detail?.view || 'chat'
  openPanel(view)
  if (prompt) incomingPrompt.value = prompt
}

const closeForModalDrawer = () => {
  if (isOpen.value) isOpen.value = false
}

watch(compareDrawerOpen, (open) => {
  if (open && isOpen.value) isOpen.value = false
})

function insertComparePrompt() {
  if (!incomingPrompt.value || !canInsertPrompt.value) return
  inputText.value = inputText.value.trim() ? inputText.value + '\n\n' + incomingPrompt.value : incomingPrompt.value
  incomingPrompt.value = ''
  nextTick(() => composerInputRef.value?.focus())
}

// 正在听写、输入中文或接收回复时先保留问题；草稿有内容时由用户决定是否插入。
watch([incomingPrompt, inputText, canInsertPrompt, isOpen, activeView], () => {
  if (isOpen.value && activeView.value === 'chat' && !inputText.value.trim()) insertComparePrompt()
})

onMounted(() => {
  window.addEventListener('open-ai-assistant', handleOpenEvent)
  window.addEventListener(preferencesOpen, closeForModalDrawer)
  window.addEventListener('favorites-changed', syncFavoriteCards)
  window.addEventListener('auth-changed', syncFavoriteCards)
  window.addEventListener('auth-cleared', resetAssistantSession)
})

onUnmounted(() => {
  stopSpeech()
  cancelReply()
  window.removeEventListener('open-ai-assistant', handleOpenEvent)
  window.removeEventListener(preferencesOpen, closeForModalDrawer)
  window.removeEventListener('favorites-changed', syncFavoriteCards)
  window.removeEventListener('auth-changed', syncFavoriteCards)
  window.removeEventListener('auth-cleared', resetAssistantSession)
})
</script>

<style scoped>
.ai-launcher {
  position: fixed;
  right: 28px;
  bottom: 28px;
  z-index: var(--z-ai-launcher, 970);
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 11px 18px;
  border-radius: 9999px;
  border: 1px solid #143326;
  background: #1b4332;
  color: #faf9f6;
  font-size: 0.9rem;
  font-weight: 600;
  cursor: pointer;
  box-shadow: 0 8px 22px rgba(27, 67, 50, 0.26);
  transition: background-color 0.16s ease, transform 0.16s ease;
}

.ai-launcher:hover {
  background: #2d6a4f;
  transform: translateY(-2px);
}

/* 抽屉主体：纯不透明纸感底色 + 最高层级 */
.ai-drawer {
  position: fixed;
  right: 24px;
  bottom: 24px;
  width: 420px;
  height: min(680px, calc(100vh - 96px));
  max-width: calc(100vw - 32px);
  background: #FAF9F6;
  opacity: 1;
  border: 1px solid #e6e2d8;
  border-radius: 12px;
  box-shadow: 0 18px 44px rgba(28, 27, 24, 0.18);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  z-index: var(--z-ai-drawer, 2810);
  transition: width 0.16s ease;
}

.ai-drawer.is-wide {
  width: 640px;
}

.drawer-slide-enter-active,
.drawer-slide-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}

.drawer-slide-enter-from,
.drawer-slide-leave-to {
  opacity: 0;
  transform: translateY(10px);
}

/* 顶栏 */
.drawer-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  background: #ffffff;
  border-bottom: 1px solid #e6e2d8;
  flex-shrink: 0;
}

.header-left {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.drawer-title {
  font-family: var(--font-serif);
  font-size: 1.05rem;
  font-weight: 600;
  color: #1c1b18;
  line-height: 1.2;
}

.engine-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 0.74rem;
  color: #6f6c64;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.engine-badge.external {
  color: #1b4332;
  font-weight: 500;
}

.engine-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #9a968c;
  flex-shrink: 0;
}

.engine-badge.external .engine-dot {
  background: #2d6a4f;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.icon-btn {
  width: 30px;
  height: 30px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: #4a4842;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.icon-btn:hover,
.icon-btn.active {
  background: #f3f1eb;
  border-color: #e6e2d8;
  color: #1b4332;
}

/* 对话滚动区 */
.chat-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 18px 16px;
}

.welcome-box {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 18px;
}

.welcome-lead {
  font-size: 0.9rem;
  color: #4a4842;
  line-height: 1.7;
  margin-bottom: 14px;
}

.starter-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.starter-btn {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  text-align: left;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid #e6e2d8;
  background: #faf9f6;
  color: #1c1b18;
  font-size: 0.85rem;
  cursor: pointer;
  transition: border-color 0.2s, background-color 0.2s;
}

.starter-btn:hover {
  border-color: #1b4332;
  background: #eef5f0;
}

/* 消息流 */
.message-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.msg-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.msg-row.role-user {
  align-items: flex-end;
}

.msg-row.role-assistant {
  align-items: flex-start;
}

.ai-live-step,
.ai-step-details {
  max-width: 100%;
  color: #355746;
  font-size: 0.78rem;
  overflow-wrap: anywhere;
}

.ai-live-step {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 2px 0;
}

.ai-live-step .typing-dot {
  flex: none;
}

.ai-step-details {
  border: 1px solid #d9e3da;
  border-radius: 6px;
  background: #f1f5ef;
}

.ai-step-details summary {
  padding: 5px 9px;
  cursor: pointer;
}

.ai-step-details ol {
  margin: 0 10px 8px 24px;
  padding: 0;
}

.msg-bubble {
  max-width: 90%;
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 0.89rem;
  line-height: 1.65;
}

.role-user .msg-bubble {
  background: #1b4332;
  color: #faf9f6;
  border-bottom-right-radius: 3px;
}

.role-assistant .msg-bubble {
  background: #ffffff;
  color: #1c1b18;
  border: 1px solid #e6e2d8;
  border-bottom-left-radius: 3px;
}

.msg-bubble.is-error {
  background: #fef2f2;
  border-color: #fecaca;
  color: #b91c1c;
}

.msg-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.ai-markdown {
  min-width: 0;
  overflow-wrap: anywhere;
  line-height: 1.72;
}

.ai-markdown :deep(> :first-child) { margin-top: 0; }
.ai-markdown :deep(> :last-child) { margin-bottom: 0; }

.ai-markdown :deep(h1),
.ai-markdown :deep(h2),
.ai-markdown :deep(h3),
.ai-markdown :deep(h4),
.ai-markdown :deep(h5),
.ai-markdown :deep(h6) {
  color: #1b4332;
  font-family: Georgia, "Songti SC", "Noto Serif SC", "STSong", serif;
  line-height: 1.4;
  margin: 1em 0 0.3em;
  font-weight: 700;
}

.ai-markdown :deep(h1) { font-size: 1.42em; }
.ai-markdown :deep(h2) { font-size: 1.25em; }
.ai-markdown :deep(h3) { font-size: 1.12em; }
.ai-markdown :deep(h4),
.ai-markdown :deep(h5),
.ai-markdown :deep(h6) { font-size: 1em; }

.ai-markdown :deep(p),
.ai-markdown :deep(ul),
.ai-markdown :deep(ol),
.ai-markdown :deep(.ai-table-scroll),
.ai-markdown :deep(pre) { margin: 0.65em 0; }

.ai-markdown :deep(strong) { color: #163a2b; }
.ai-markdown :deep(em) { color: #355746; }

.ai-markdown :deep(ul),
.ai-markdown :deep(ol) {
  padding-inline-start: 1.45em;
  list-style-position: outside;
}

.ai-markdown :deep(ul) { list-style-type: disc; }
.ai-markdown :deep(ol) { list-style-type: decimal; }
.ai-markdown :deep(li + li) { margin-top: 0.2em; }

.ai-markdown :deep(blockquote) {
  margin: 0.75em 0;
  padding: 0.25em 0.75em;
  border-inline-start: 2px solid #2d6a4f;
  background: #f3f5ef;
  color: #355746;
}

.ai-markdown :deep(blockquote > p) { margin: 0; }
.ai-markdown :deep(blockquote > p + p) { margin-top: 0.5em; }

.ai-markdown :deep(a) {
  color: #1b4332;
  text-decoration: underline;
  text-underline-offset: 0.2em;
}

.ai-markdown :deep(hr) {
  margin: 1em 0;
  border: 0;
  border-top: 1px solid #e2ded3;
}

.ai-markdown :deep(code),
.ai-markdown :deep(pre) { background: #f1eee7; }

.ai-markdown :deep(code) {
  padding: 0.08em 0.3em;
  border-radius: 3px;
  font-size: 0.9em;
}

.ai-markdown :deep(pre) {
  padding: 0.55em 0.75em;
  white-space: pre-wrap;
}

.ai-markdown :deep(pre code) { padding: 0; }

.ai-markdown :deep(.ai-table-scroll) {
  max-width: 100%;
  overflow-x: auto;
}

.ai-markdown :deep(table) {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.86em;
}

.ai-markdown :deep(th),
.ai-markdown :deep(td) {
  min-width: 3.2em;
  padding: 0.32em 0.55em;
  border-bottom: 1px solid #e2ded3;
  text-align: left;
  vertical-align: top;
}

.ai-markdown :deep(th) {
  background: #f3f5ef;
  color: #1b4332;
}

.typing-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2d6a4f;
  animation: pulse 1.2s infinite ease-in-out;
}

@media (prefers-reduced-motion: reduce) {
  .typing-dot { animation: none; }
}

@keyframes pulse {
  0%, 80%, 100% { opacity: 0.25; }
  40% { opacity: 1; }
}

/* 富卡片 */
.cards-stack {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rich-card {
  width: 100%;
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 14px;
}

.rich-card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
  font-size: 0.88rem;
  color: #1c1b18;
}

.rich-meta {
  font-size: 0.76rem;
  color: #6f6c64;
}

/* 推荐线路列表卡片（tour_list） */
.mini-tour-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mini-tour-item {
  display: flex;
  gap: 10px;
  padding-bottom: 10px;
  border-bottom: 1px solid #efece4;
}

.mini-tour-item:last-child {
  padding-bottom: 0;
  border-bottom: none;
}

.mini-tour-img {
  width: 82px;
  height: 64px;
  border-radius: 6px;
  object-fit: cover;
  flex-shrink: 0;
}

.mini-tour-info {
  flex: 1;
  min-width: 0;
}

.mini-tour-info h4 {
  font-size: 0.88rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 4px;
  line-height: 1.35;
}

.mini-tour-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 0.76rem;
  color: #6f6c64;
  margin-bottom: 7px;
}

.mini-price {
  color: #b86b35;
  font-size: 0.84rem;
  margin-left: auto;
}

.mini-tour-actions {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.mini-match-tags { display: flex; flex-wrap: wrap; gap: 4px; margin-bottom: 4px; }
.mini-match-tags span { padding: 0 6px; border-radius: var(--radius-pill); background: var(--bg-subtle); color: var(--text-secondary); font-size: 11px; }
.mini-tour-favorite { display: grid; place-items: center; border: 0; background: transparent; color: var(--text-secondary); cursor: pointer; padding: 4px 6px; }
.mini-tour-favorite[aria-pressed="true"] { color: var(--brand-primary); }
.pending-compare-prompt { grid-column: 1 / -1; font-size: 12px; }
.pending-compare-prompt button:disabled { opacity: .6; cursor: default; }

.mini-btn {
  padding: 4px 10px;
  border-radius: 5px;
  font-size: 0.76rem;
  font-weight: 500;
  cursor: pointer;
}

.mini-btn.outline {
  background: #ffffff;
  border: 1px solid #d8d3c8;
  color: #4a4842;
}

.mini-btn.outline:hover {
  border-color: #1b4332;
  color: #1b4332;
}

.mini-btn.primary {
  background: #1b4332;
  border: 1px solid #1b4332;
  color: #faf9f6;
}

.mini-btn.primary:hover {
  background: #2d6a4f;
}

/* 线路对比表格卡片（tour_compare） */
.compare-table-wrap {
  overflow-x: auto;
}

.compare-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.8rem;
}

.compare-table th {
  text-align: left;
  padding: 6px 8px;
  border-bottom: 1px solid #e6e2d8;
  color: #6f6c64;
  font-weight: 600;
  white-space: nowrap;
}

.compare-table td {
  padding: 8px;
  border-bottom: 1px solid #efece4;
  color: #1c1b18;
}

.compare-row {
  cursor: pointer;
}

.compare-row:hover {
  background: #faf9f6;
}

.compare-title {
  font-weight: 600;
  color: #1b4332;
}

.compare-price {
  color: #b86b35;
  font-weight: 700;
  white-space: nowrap;
}

/* 订单与咨询草稿表单卡片（order_draft & inquiry_draft） */
.draft-card {
  background: #faf9f6;
}

.draft-title {
  font-weight: 600;
  font-size: 0.9rem;
  color: #1c1b18;
  margin-bottom: 10px;
}

.done-tag {
  font-size: 0.74rem;
  padding: 2px 8px;
  border-radius: 4px;
  background: #eef5f0;
  color: #1b4332;
  font-weight: 600;
}

.draft-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 10px;
}

.draft-grid label {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 0.76rem;
  color: #4a4842;
  font-weight: 500;
}

.draft-grid label.full {
  grid-column: 1 / -1;
}

.draft-date {
  --date-trigger-height: 32px;
  display: grid;
  gap: 4px;
  min-width: 0;
  font-size: 0.82rem;
}

.draft-grid input,
.draft-grid select,
.draft-grid textarea {
  width: 100%;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  padding: 6px 8px;
  font: inherit;
  font-size: 0.82rem;
  color: #1c1b18;
  background: #ffffff;
  outline: none;
}

.draft-grid input:focus,
.draft-grid select:focus,
.draft-grid textarea:focus {
  border-color: #1b4332;
}

.inline-pair {
  display: flex;
  align-items: center;
  gap: 4px;
}

.inline-pair input {
  width: 50px;
  text-align: center;
}

.inline-pair span {
  font-size: 0.74rem;
  color: #6f6c64;
}

.draft-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #e6e2d8;
}

.draft-total span {
  font-size: 0.76rem;
  color: #6f6c64;
  margin-right: 6px;
}

.draft-total strong {
  font-size: 1.08rem;
  color: #b86b35;
}

.draft-hint {
  font-size: 0.74rem;
  color: #6f6c64;
}

.card-error {
  margin-top: 8px;
  font-size: 0.78rem;
  color: #b91c1c;
}

/* 回执卡片 */
.receipt-card {
  background: #eef5f0;
  border-color: #c6ddd0;
}

.receipt-head {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #1b4332;
  margin-bottom: 8px;
  font-size: 0.9rem;
}

.receipt-rows {
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 0.82rem;
  margin-bottom: 10px;
}

.receipt-rows div {
  display: flex;
  justify-content: space-between;
  gap: 10px;
}

.receipt-rows span { color: #4a4842; }
.receipt-rows strong { color: #1c1b18; }
.receipt-price { color: #b86b35 !important; }

.receipt-link,
.link-mini {
  border: none;
  background: transparent;
  color: #1b4332;
  font-size: 0.8rem;
  font-weight: 600;
  cursor: pointer;
  padding: 0;
  text-decoration: underline;
  white-space: nowrap;
  flex-shrink: 0;
}

/* 个人记录与登录引导卡片（my_records & auth_required） */
.record-section {
  margin-top: 8px;
}

.record-subhead {
  display: block;
  font-size: 0.74rem;
  color: #6f6c64;
  margin-bottom: 6px;
}

.record-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  padding: 7px 8px;
  border-radius: 6px;
  background: #faf9f6;
  margin-bottom: 6px;
  cursor: pointer;
}

.record-row:hover {
  background: #f3f1eb;
}

.record-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.record-main strong {
  font-size: 0.82rem;
  color: #1c1b18;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.record-main span {
  font-size: 0.74rem;
  color: #6f6c64;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.record-status {
  font-size: 0.74rem;
  color: #1b4332;
  font-weight: 600;
  flex-shrink: 0;
}

.empty-inline {
  font-size: 0.82rem;
  color: #6f6c64;
}

.auth-card {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 0.84rem;
  color: #4a4842;
}

/* 底部输入栏 */
.chat-composer {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: flex-end;
  gap: 8px;
  padding: 12px 14px;
  background: #ffffff;
  border-top: 1px solid #e6e2d8;
  flex-shrink: 0;
}

.chat-composer textarea {
  min-width: 0;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  padding: 9px 11px;
  font: inherit;
  font-size: 0.88rem;
  color: #1c1b18;
  background: #faf9f6;
  outline: none;
  resize: none;
  max-height: 96px;
}

.chat-composer textarea:focus {
  border-color: #1b4332;
  background: #ffffff;
}

.speech-status {
  grid-column: 1 / -1;
  margin: 0;
  color: #874923;
  font-size: 0.78rem;
}

.speech-btn {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  padding: 0;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  background: #faf9f6;
  color: #1b4332;
  cursor: pointer;
}

.speech-btn:hover:not(:disabled) { border-color: #1b4332; }
.speech-btn:focus-visible { outline: 2px solid #2d6a4f; outline-offset: 2px; }
.speech-btn:disabled { opacity: 0.5; cursor: not-allowed; }

.speech-btn.is-listening {
  border-color: #b86b35;
  background: #f8ebe0;
  color: #874923;
  animation: speech-breath 1.7s ease-in-out infinite;
}

@keyframes speech-breath {
  0%, 100% { box-shadow: 0 0 0 0 rgb(184 107 53 / 0.4); }
  65% { box-shadow: 0 0 0 4px rgb(184 107 53 / 0); }
}

@media (prefers-reduced-motion: reduce) {
  .speech-btn.is-listening { animation: none; }
}

.send-btn {
  height: 38px;
  padding: 0 16px;
  border: none;
  border-radius: 6px;
  background: #1b4332;
  color: #faf9f6;
  font-size: 0.86rem;
  font-weight: 600;
  cursor: pointer;
  flex-shrink: 0;
}

.send-btn:hover:not(:disabled) {
  background: #2d6a4f;
}

.send-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* 外部模型配置视图 */
.config-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 18px 18px 22px;
}

.config-head-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 16px;
}

.config-head-row h3 {
  font-family: var(--font-serif);
  font-size: 1.12rem;
  color: #1c1b18;
  margin-bottom: 4px;
}

.config-head-row p {
  font-size: 0.82rem;
  color: #6f6c64;
  line-height: 1.6;
}

.preset-block {
  margin-bottom: 16px;
}

.field-title {
  display: block;
  font-size: 0.8rem;
  font-weight: 600;
  color: #4a4842;
  margin-bottom: 8px;
}

.provider-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
}

.provider-btn {
  padding: 7px 8px;
  border-radius: 6px;
  border: 1px solid #d8d3c8;
  background: #ffffff;
  color: #4a4842;
  font-size: 0.8rem;
  font-weight: 500;
  cursor: pointer;
}

.provider-btn.active {
  background: #1b4332;
  border-color: #1b4332;
  color: #faf9f6;
}

.config-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.cfg-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 0.8rem;
  font-weight: 600;
  color: #4a4842;
}

.cfg-field input[type="url"],
.cfg-field input[type="password"],
.cfg-field input[type="text"],
.cfg-field input[type="number"] {
  width: 100%;
  height: 38px;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  padding: 0 10px;
  font: inherit;
  font-size: 0.86rem;
  font-weight: 400;
  color: #1c1b18;
  background: #ffffff;
  outline: none;
}

.cfg-field input:focus {
  border-color: #1b4332;
}

.cfg-row-2 {
  display: grid;
  grid-template-columns: 1.3fr 0.7fr;
  gap: 12px;
}

.slider-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.slider-row input[type="range"] {
  flex: 1;
  accent-color: #1b4332;
}

.num-mini {
  width: 60px !important;
  text-align: center;
}

.test-banner {
  padding: 9px 12px;
  border-radius: 6px;
  font-size: 0.82rem;
  line-height: 1.5;
}

.test-banner.ok {
  background: #eef5f0;
  border: 1px solid #c6ddd0;
  color: #1b4332;
}

.test-banner.fail {
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
}

.config-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}

.plan-card,
.packing-card {
  overflow-wrap: anywhere;
}

.plan-title,
.packing-card h3 {
  margin: 0;
  color: #1b4332;
  font-family: Georgia, "Songti SC", "Noto Serif SC", "STSong", serif;
  font-size: 1.04rem;
  line-height: 1.45;
}

.plan-overview {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 18px;
  margin: 10px 0 0;
}

.plan-card dt {
  color: #5d5b52;
  font-size: 0.77rem;
}

.plan-card dd {
  margin: 0;
  color: #1b4332;
  font-size: 0.86rem;
}

.plan-overview dd { font-weight: 700; }

.plan-budget {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 115px), 1fr));
  gap: 4px 14px;
  margin: 12px 0;
  padding-block: 8px;
  border-block: 1px solid #e6e2d8;
}

.plan-budget div {
  display: flex;
  justify-content: space-between;
  gap: 6px;
}

.plan-day {
  margin-top: 6px;
  border-bottom: 1px solid #e6e2d8;
}

.plan-day summary {
  padding: 7px 2px;
  color: #1b4332;
  font-size: 0.81rem;
  cursor: pointer;
}

.plan-day summary strong { margin-inline-start: 8px; }

.plan-activities {
  margin: 0 0 9px;
  padding-inline-start: 11px;
}

.plan-activities div {
  display: grid;
  grid-template-columns: 2.8em minmax(0, 1fr);
  gap: 8px;
  padding: 3px 0;
}

.plan-activities dd { color: #282a23; }

.plan-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 12px;
}

.packing-card progress {
  display: block;
  width: 100%;
  height: 6px;
  border: 0;
  border-radius: 6px;
  accent-color: #2d6a4f;
}

.packing-group {
  min-width: 0;
  margin: 12px 0 0;
  padding: 4px 0 0;
  border: 0;
  border-top: 1px solid #e6e2d8;
}

.packing-group legend {
  padding-inline-end: 8px;
  color: #1b4332;
  font-size: 0.8rem;
  font-weight: 600;
}

.packing-item {
  display: flex;
  gap: 8px;
  align-items: baseline;
  min-height: 29px;
  padding: 4px 0;
  font-size: 0.86rem;
  cursor: pointer;
}

.packing-item input {
  flex: none;
  margin: 0;
  accent-color: #1b4332;
}

.packing-item input:checked + span {
  color: #5d5b52;
  text-decoration: line-through;
}

.follow-up-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  max-width: 100%;
  margin-top: 4px;
}

.follow-up {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  padding: 5px 10px;
  border: 1px solid #cbd9ce;
  border-radius: 16px;
  background: #f3f6ef;
  color: #1b4332;
  font: inherit;
  font-size: 0.8rem;
  text-align: left;
  text-decoration: none;
  overflow-wrap: anywhere;
  cursor: pointer;
}

.follow-up:hover { background: #e8f0e8; }

.stop-btn {
  border: 1px solid #9eb4a5;
  background: #f1f5ef;
  color: #1b4332;
}

.stop-btn:hover { background: #e1ece2; }

.follow-up:focus-visible,
.plan-card summary:focus-visible,
.ai-step-details summary:focus-visible,
.ai-markdown :deep(a:focus-visible),
.ai-markdown :deep(.ai-table-scroll:focus-visible) {
  outline: 2px solid #2d6a4f;
  outline-offset: 2px;
}

@media (max-width: 680px) {
  .ai-launcher {
    right: 16px;
    bottom: 18px;
  }
  .ai-drawer,
  .ai-drawer.is-wide {
    inset: 0;
    width: 100vw;
    height: 100vh;
    height: 100dvh;
    max-width: 100vw;
    border-radius: 0;
    border: none;
  }
  .desktop-only {
    display: none;
  }
  .draft-grid,
  .cfg-row-2 {
    grid-template-columns: 1fr;
  }
}
</style>
