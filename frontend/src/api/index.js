import { accountStorage } from '../utils/session.js'
import request, { getVisitorId } from './request'
import { sendChatWithStream } from '../utils/chatStream.js'
import { readStored } from '../utils/travelStorage.js'
import { preferenceTag } from '../utils/preferences.js'
import { serializeTravelParams } from '../utils/recommendations.js'

const quietTravelRequest = { silent: true, timeout: 4500 }

// URL 上的多值参数统一用逗号分隔，供服务端查询绑定。
const travelParams = serializeTravelParams

/**
 * 获取推荐区数据，接口暂不可用时静默拒绝，便于区分空结果。
 * @param {object} [params] 场景、月份、数量、排除 ID 和旅行偏好。
 * @returns {Promise<object|Array>} 推荐结果和个性化说明。
 */
export function getPersonalizedRecommendations(params = {}) {
  return request.get('/recommendations/personalized', { ...quietTravelRequest, params: travelParams(params) })
}

/**
 * 获取相似线路，失败时静默拒绝供详情页降级。
 * @param {number|string} id 线路 ID。
 * @param {number} [limit=3] 返回条数。
 * @returns {Promise<object|Array>} 相似线路及可选理由。
 */
export function getSimilarTours(id, limit = 3) {
  return request.get(`/recommendations/similar/${encodeURIComponent(id)}`, { ...quietTravelRequest, params: { limit } })
}

/**
 * 获取相似目的地，失败时静默拒绝供详情页降级。
 * @param {number|string} id 目的地 ID。
 * @param {number} [limit=3] 返回条数。
 * @returns {Promise<object|Array>} 相似目的地。
 */
export function getSimilarDestinations(id, limit = 3) {
  return request.get(`/recommendations/similar-destinations/${encodeURIComponent(id)}`, { ...quietTravelRequest, params: { limit } })
}

/**
 * 上报浏览、推荐点击和加入对比，失败不阻断用户操作。
 * @param {{targetType:string,targetId:number|string,actionType:string,sourceScene:string,metadata?:object}} event 行为与来源。
 * @returns {Promise<*>} 服务端结果，失败返回空值。
 */
export function reportRecommendationEvent(event) {
  return request.post('/recommendations/events', event, quietTravelRequest).catch(() => null)
}

/**
 * 读取登录用户的旅行偏好，失败时调用方继续使用本地缓存。
 * @returns {Promise<object>} 服务端偏好。
 */
export function getTravelPreferences() {
  return request.get('/recommendations/preferences', { ...quietTravelRequest, protectedRequest: true })
}

/**
 * 保存登录用户的旅行偏好，失败时保留本地待同步版本。
 * @param {object} preferences 当前保存的偏好。
 * @returns {Promise<object>} 服务端偏好。
 */
export function updateTravelPreferences(preferences) {
  const { tags, preferredTags, travelStyles, ...fields } = preferences
  return request.put('/recommendations/preferences', {
    ...fields,
    preferredTags: (preferredTags ?? tags)?.map(preferenceTag),
    travelStyles: travelStyles?.map(preferenceTag)
  }, { ...quietTravelRequest, protectedRequest: true })
}

/**
 * 读取账号收藏，失败时拒绝，缓存不会被空列表覆盖。
 * @param {string} [targetType] 收藏类型，省略时返回全部。
 * @returns {Promise<object|Array>} 收藏记录。
 */
export function getFavorites(targetType) {
  return request.get('/favorites', { ...quietTravelRequest, params: { targetType }, protectedRequest: true })
}

/**
 * 切换账号收藏状态，失败时由调用方保留待同步操作。
 * @param {{targetType:string,targetId:number|string}} payload 收藏类型和目标。
 * @returns {Promise<object>} 切换后的状态。
 */
export function toggleFavoriteApi(payload) {
  return request.post('/favorites/toggle', payload, { ...quietTravelRequest, protectedRequest: true })
}

/**
 * 将游客收藏并入账号，失败时拒绝，以便下次重试。
 * @param {Array<{targetType:string,targetId:number|string}>} items 本地收藏记录。
 * @returns {Promise<object>} 服务端同步结果。
 */
export function syncFavoritesApi(items) {
  return request.post('/favorites/sync', { items }, { ...quietTravelRequest, protectedRequest: true })
}

// 目的地相关接口
export const destinationApi = {
  /**
   * 分页读取目的地。
   * @param {object} [params] 筛选或分页条件。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。接口错误交由列表页处理。
   */
  getDestinations: (params = {}, config = {}) => {
    return request.get('/destinations', { params, ...config })
  },

  /**
   * 读取单个目的地详情。
   * @param {string|number} id 目标记录 ID。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。失败时拒绝，由详情页展示状态。
   */
  getDestinationDetail: (id, config = {}) => {
    return request.get(`/destinations/${id}`, config)
  },

  /**
   * 搜索与关键词相关的目的地。
   * @param {string} keyword 搜索关键词。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  searchDestinations: (keyword, config = {}) => {
    return request.get('/destinations/search', { params: { keyword }, ...config })
  },

  /**
   * 读取指定目的地的标签。
   * @param {string|number} id 目标记录 ID。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  getDestinationTags: (id) => {
    return request.get(`/destinations/${id}/tags`)
  },

  /**
   * 读取热门目的地。
   * @param {number} [limit] 返回条数。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。入口可在失败时改用通用列表。
   */
  getHotDestinations: (limit = 6, config = {}) => {
    return request.get('/destinations/hot', { params: { limit }, ...config })
  }
}

// 旅游产品相关接口
export const tourApi = {
  /**
   * 读取线路列表，支持筛选、偏好排序和分页。
   * @param {object} [params] 筛选或分页条件。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。旧服务拒绝匹配排序时由调用方回退。
   */
  getTours: (params = {}, config = {}) => {
    return request.get('/tours', { params: travelParams(params), ...config })
  },

  /**
   * 读取单条线路的详情。
   * @param {string|number} id 目标记录 ID。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。失败时拒绝，对比仍可展示快照。
   */
  getTourDetail: (id, config = {}) => {
    return request.get(`/tours/${id}`, config)
  },

  /**
   * 搜索与关键词相关的线路。
   * @param {string} keyword 搜索关键词。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  searchTours: (keyword, config = {}) => {
    return request.get('/tours/search', { params: { keyword }, ...config })
  },

  /**
   * 读取线路的独立行程明细。
   * @param {string|number} id 目标记录 ID。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，详情页可继续显示线路摘要。
   */
  getTourItinerary: (id, config = {}) => {
    return request.get(`/tours/${id}/itinerary`, { silent: true, ...config })
  },

  /**
   * 读取首页精选线路。
   * @param {number} [limit] 返回条数。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。入口可在失败时改用通用列表。
   */
  getFeaturedTours: (limit = 6, config = {}) => {
    return request.get('/tours/featured', { params: { limit }, ...config })
  }
}

// 用户相关接口
export const userApi = {
  /**
   * 提交登录凭证。
   * @param {object} data 接口表单。
   * @returns {Promise<*>} 异步响应。失败时拒绝，保留服务端错误。
   */
  login: (data) => {
    return request.post('/users/login', data, { anonymous: true, silent: true })
  },

  getCaptcha: (config = {}) => {
    return request.get('/users/captcha', { params: { t: Date.now() }, anonymous: true, silent: true, ...config })
  },

  /**
   * 提交注册表单。
   * @param {object} data 接口表单。
   * @returns {Promise<*>} 异步响应。失败时拒绝，保留服务端错误。
   */
  register: (data) => {
    return request.post('/users/register', data, { anonymous: true, silent: true })
  },

  /**
   * 读取当前登录用户资料。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。登录过期或接口错误向上传递。
   */
  getUserInfo: (config = {}) => {
    return request.get('/users/profile', { ...config, protectedRequest: true })
  },

  /**
   * 更新当前登录用户资料。
   * @param {object} data 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  updateUserInfo: (data, config = {}) => {
    return request.put('/users/profile', data, { ...config, protectedRequest: true })
  },

  /**
   * 提交当前账号的密码变更。
   * @param {object} data 接口表单。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  changePassword: (data) => {
    return request.put('/users/password', data, { protectedRequest: true, silent: true })
  },

  /**
   * 向指定账户邮箱发送重置验证码。
   * @param {string} email 账号邮箱。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  sendResetPasswordCode: (email) => {
    return request.post('/users/forgot-password/send-code', { email }, { anonymous: true, silent: true })
  },

  /**
   * 使用验证码重置账号密码。
   * @param {object} data 接口表单。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  resetPassword: (data) => {
    return request.post('/users/forgot-password/reset', data, { anonymous: true, silent: true })
  }
}

// 订单相关接口
export const orderApi = {
  /**
   * 提交预订订单。
   * @param {object} data 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。失败时拒绝，交由预订流程处理。
   */
  createOrder: (data, config = {}) => {
    return request.post('/orders', data, { ...config, protectedRequest: true })
  },

  /**
   * 分页读取当前账号的订单。
   * @param {object} [params] 筛选或分页条件。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。旧版接口返回 404 时回退到通用订单接口。
   */
  getMyOrders: async (params = {}, config = {}) => {
    try {
      return await request.get('/orders/mine', { params, silent: true, ...config, protectedRequest: true })
    } catch (error) {
      if (error?.response?.status === 404) {
        return request.get('/orders', { params, ...config, protectedRequest: true })
      }
      throw error
    }
  },

  /**
   * 读取订单列表。
   * @param {object} [params] 筛选或分页条件。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  getOrders: (params = {}, config = {}) => {
    return request.get('/orders', { params, ...config, protectedRequest: true })
  },

  /**
   * 读取指定订单。
   * @param {string|number} id 目标记录 ID。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  getOrderDetail: (id) => {
    return request.get(`/orders/${id}`, { protectedRequest: true })
  },

  /**
   * 发起订单支付。
   * @param {string|number} id 目标记录 ID。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  payOrder: (id, config = {}) => {
    return request.post(`/orders/${id}/pay`, {}, { ...config, protectedRequest: true })
  },

  /**
   * 取消指定订单。
   * @param {string|number} id 目标记录 ID。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  cancelOrder: (id, config = {}) => {
    return request.post(`/orders/${id}/cancel`, {}, { ...config, protectedRequest: true })
  }
}

// Banner相关接口
export const bannerApi = {
  /**
   * 读取首页封面轮播。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，首页可使用本地封面。
   */
  getBanners: (config = {}) => {
    return request.get('/banners', { silent: true, ...config })
  }
}

// 咨询相关接口
export const inquiryApi = {
  // 保持 preserveResult: true，严禁破坏首轮已验收的 InquiryForm 状态机
  /**
   * 提交咨询并保留 HTTP 与业务层响应。
   * @param {object} data 接口表单。
   * @returns {Promise<object>} 异步响应。调用方依据原始状态判断是否落库。
   */
  submitInquiry: (data) => {
    return request.post('/inquiries', data, { preserveResult: true, silent: true })
  },

  /**
   * 读取当前账号的咨询列表。
   * @param {object} [params] 筛选或分页条件。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留错误。
   */
  getMyInquiries: (params = {}, config = {}) => {
    return request.get('/inquiries/mine', { params, ...config, protectedRequest: true })
  }
}

// 标签相关接口
export const tagApi = {
  /**
   * 读取公共线路与目的地标签。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，筛选仍可用。
   */
  getTags: (config = {}) => {
    return request.get('/tags', { silent: true, ...config })
  }
}

function isCrossOrigin() {
  const url = request.getUri()
  return new URL(url, window.location.href).origin !== window.location.origin
}

// Spring AI 旅行智能助理与外部模型配置接口
export const aiApi = {
  /**
   * 通过普通请求获取整轮回复。
   * @param {object} data 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，返回错误供对话面板展示。
   */
  chat: (data, config = {}) => {
    return request.post('/ai/chat', data, { timeout: 60000, silent: true, withCredentials: isCrossOrigin(), ...config })
  },

  /**
   * 优先按 SSE 接收助理回复。
   * @param {object} payload 会话 ID 和消息内容。
   * @param {object} [handlers] 流式回调与取消信号。
   * @returns {Promise<*>} 异步响应。流不可用时回到普通请求。
   */
  chatStream: (payload, handlers = {}) => {
    return sendChatWithStream(payload, handlers, {
      url: request.getUri({ url: '/ai/chat/stream' }),
      token: accountStorage.getItem('token'),
      visitorId: getVisitorId(),
      crossOrigin: isCrossOrigin(),
      chat: aiApi.chat
    })
  },

  /**
   * 确认助理生成的订单草稿。
   * @param {object} data 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，草稿可继续编辑。
   */
  confirmOrder: (data, config = {}) => {
    return request.post('/ai/actions/confirm-order', data, { timeout: 30000, silent: true, ...config, protectedRequest: true })
  },

  /**
   * 确认助理生成的咨询草稿。
   * @param {object} data 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，草稿可继续编辑。
   */
  confirmInquiry: (data, config = {}) => {
    return request.post('/ai/actions/confirm-inquiry', data, { timeout: 30000, silent: true, ...config, protectedRequest: true })
  },

  /**
   * 读取助理的模型配置。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，助理可继续使用本站数据。
   */
  getConfig: (config = {}) => {
    return request.get('/ai/config', { timeout: 15000, silent: true, ...config, protectedRequest: true })
  },

  /**
   * 保存助理的模型配置。
   * @param {object} data 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，表单保留当前输入。
   */
  saveConfig: (data, config = {}) => {
    return request.put('/ai/config', data, { timeout: 20000, silent: true, ...config, protectedRequest: true })
  },

  /**
   * 测试助理模型连接。
   * @param {object} [data] 接口表单。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，交给面板展示错误。
   */
  testConfig: (data = {}, config = {}) => {
    return request.post('/ai/config/test', data, { timeout: 30000, silent: true, ...config, protectedRequest: true })
  },

  /**
   * 重置助理的模型配置。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。请求失败时保留面板的配置状态。
   */
  resetConfig: (config = {}) => {
    return request.post('/ai/config/reset', {}, { timeout: 15000, silent: true, ...config, protectedRequest: true })
  },

  /**
   * 清除指定服务端对话会话。
   * @param {string} sessionId 对话会话 ID。
   * @param {object} [config] Axios 请求配置。
   * @returns {Promise<*>} 异步响应。静默拒绝，面板仍可清空本地记录。
   */
  clearSession: (sessionId, config = {}) => {
    return request.delete(`/ai/sessions/${encodeURIComponent(sessionId)}`, { silent: true, withCredentials: isCrossOrigin(), ...config })
  }
}
