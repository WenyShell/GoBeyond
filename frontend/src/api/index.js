import request from './request'
import { sendChatWithStream } from '../utils/chatStream.js'

// 目的地相关接口
export const destinationApi = {
  getDestinations: (params = {}, config = {}) => {
    return request.get('/destinations', { params, ...config })
  },

  getDestinationDetail: (id, config = {}) => {
    return request.get(`/destinations/${id}`, config)
  },

  searchDestinations: (keyword, config = {}) => {
    return request.get('/destinations/search', { params: { keyword }, ...config })
  },

  getDestinationTags: (id) => {
    return request.get(`/destinations/${id}/tags`)
  },

  getHotDestinations: (limit = 6, config = {}) => {
    return request.get('/destinations/hot', { params: { limit }, ...config })
  }
}

// 旅游产品相关接口
export const tourApi = {
  getTours: (params = {}, config = {}) => {
    return request.get('/tours', { params, ...config })
  },

  getTourDetail: (id, config = {}) => {
    return request.get(`/tours/${id}`, config)
  },

  searchTours: (keyword, config = {}) => {
    return request.get('/tours/search', { params: { keyword }, ...config })
  },

  getTourItinerary: (id, config = {}) => {
    return request.get(`/tours/${id}/itinerary`, { silent: true, ...config })
  },

  getFeaturedTours: (limit = 6, config = {}) => {
    return request.get('/tours/featured', { params: { limit }, ...config })
  }
}

// 用户相关接口
export const userApi = {
  login: (data) => {
    return request.post('/users/login', data)
  },

  register: (data) => {
    return request.post('/users/register', data)
  },

  getUserInfo: (config = {}) => {
    return request.get('/users/profile', config)
  },

  updateUserInfo: (data, config = {}) => {
    return request.put('/users/profile', data, config)
  },

  changePassword: (data) => {
    return request.put('/users/password', data)
  },

  sendResetPasswordCode: (email) => {
    return request.post('/users/forgot-password/send-code', { email })
  },

  resetPassword: (data) => {
    return request.post('/users/forgot-password/reset', data)
  }
}

// 订单相关接口
export const orderApi = {
  createOrder: (data, config = {}) => {
    return request.post('/orders', data, config)
  },

  getMyOrders: async (params = {}, config = {}) => {
    try {
      return await request.get('/orders/mine', { params, silent: true, ...config })
    } catch (error) {
      if (error?.response?.status === 404) {
        return request.get('/orders', { params, ...config })
      }
      throw error
    }
  },

  getOrders: (params = {}, config = {}) => {
    return request.get('/orders', { params, ...config })
  },

  getOrderDetail: (id) => {
    return request.get(`/orders/${id}`)
  },

  payOrder: (id, config = {}) => {
    return request.post(`/orders/${id}/pay`, {}, config)
  },

  cancelOrder: (id, config = {}) => {
    return request.post(`/orders/${id}/cancel`, {}, config)
  }
}

// Banner相关接口
export const bannerApi = {
  getBanners: (config = {}) => {
    return request.get('/banners', { silent: true, ...config })
  }
}

// 咨询相关接口
export const inquiryApi = {
  // 保持 preserveResult: true，严禁破坏首轮已验收的 InquiryForm 状态机
  submitInquiry: (data) => {
    return request.post('/inquiries', data, { preserveResult: true })
  },

  getMyInquiries: (params = {}, config = {}) => {
    return request.get('/inquiries/mine', { params, ...config })
  }
}

// 标签相关接口
export const tagApi = {
  getTags: (config = {}) => {
    return request.get('/tags', { silent: true, ...config })
  }
}

// Spring AI 旅行智能助理与外部模型配置接口
export const aiApi = {
  chat: (data, config = {}) => {
    return request.post('/ai/chat', data, { timeout: 60000, silent: true, ...config })
  },

  chatStream: (payload, handlers = {}) => {
    return sendChatWithStream(payload, handlers, {
      url: request.getUri({ url: '/ai/chat/stream' }),
      token: localStorage.getItem('token'),
      chat: aiApi.chat
    })
  },

  confirmOrder: (data, config = {}) => {
    return request.post('/ai/actions/confirm-order', data, { timeout: 30000, silent: true, ...config })
  },

  confirmInquiry: (data, config = {}) => {
    return request.post('/ai/actions/confirm-inquiry', data, { timeout: 30000, silent: true, ...config })
  },

  getConfig: (config = {}) => {
    return request.get('/ai/config', { timeout: 15000, silent: true, ...config })
  },

  saveConfig: (data, config = {}) => {
    return request.put('/ai/config', data, { timeout: 20000, silent: true, ...config })
  },

  testConfig: (data = {}, config = {}) => {
    return request.post('/ai/config/test', data, { timeout: 30000, silent: true, ...config })
  },

  resetConfig: (config = {}) => {
    return request.post('/ai/config/reset', {}, { timeout: 15000, silent: true, ...config })
  },

  clearSession: (sessionId, config = {}) => {
    return request.delete(`/ai/sessions/${encodeURIComponent(sessionId)}`, { silent: true, ...config })
  }
}
