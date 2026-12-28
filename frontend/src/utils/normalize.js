import { resolveImageUrl } from './media.js'

/**
 * 读取多种分页响应中的列表和总数。
 * @param {*} data 原始接口响应。
 * @returns {list:Array,total:number} 没有有效列表时返回空数组，总数缺失时按列表长度计算。
 */
export function extractListAndTotal(data) {
  if (Array.isArray(data)) {
    return { list: data, total: data.length }
  }
  if (!data || typeof data !== 'object') {
    return { list: [], total: 0 }
  }
  const candidates = [data.list, data.records, data.items, data.content, data.rows, data.data]
  const list = candidates.find(Array.isArray) || []
  const rawTotal = data.total ?? data.totalElements ?? data.totalCount ?? data.count
  const total = typeof rawTotal === 'number' && Number.isFinite(rawTotal) ? rawTotal : list.length
  return { list, total }
}

/**
 * 读取数组、带名称的对象列表、JSON 或分行文本。
 * @param {*} value 原始列表。
 * @returns {string[]} 无法识别时返回空数组，坏 JSON 按原文分段。
 */
export function parseStringList(value) {
  if (!value) return []
  if (Array.isArray(value)) {
    return value
      .map(item => (typeof item === 'string' ? item : item?.name || item?.title || item?.label || ''))
      .map(s => String(s).trim())
      .filter(Boolean)
  }
  if (typeof value === 'string') {
    const trimmed = value.trim()
    if (!trimmed) return []
    if ((trimmed.startsWith('[') && trimmed.endsWith(']')) || (trimmed.startsWith('{') && trimmed.endsWith('}'))) {
      try {
        const parsed = JSON.parse(trimmed)
        if (Array.isArray(parsed)) {
          return parseStringList(parsed)
        }
      } catch {
        // 无法解析时继续按分隔符读取原文。
      }
    }
    return trimmed
      .split(/\r?\n|[；;]+/)
      .map(item => item.replace(/^[-•*·\d.、\s]+/, '').trim())
      .filter(Boolean)
  }
  return []
}

/**
 * 将标签对象或文本整理为非空标签。
 * @param {*} tags 原始标签。
 * @returns {string[]} 无标签时返回空数组。
 */
export function normalizeTags(tags) {
  if (!tags) return []
  if (typeof tags === 'string') {
    return parseStringList(tags)
  }
  if (Array.isArray(tags)) {
    return tags
      .map(tag => (typeof tag === 'string' ? tag.trim() : String(tag?.name || tag?.label || '').trim()))
      .filter(Boolean)
  }
  return []
}

/**
 * 把餐食字段转成可读的中文描述。
 * @param {*} raw 餐食对象、JSON 或原始文字。
 * @returns {string} 未提供时返回空文本，无法解析的文本原样显示。
 */
export function formatMeals(raw) {
  if (!raw) return ''
  let parsed = raw
  if (typeof raw === 'string') {
    const trimmed = raw.trim()
    if (!trimmed) return ''
    if (trimmed.startsWith('{') && trimmed.endsWith('}')) {
      try {
        parsed = JSON.parse(trimmed)
      } catch {
        return trimmed
      }
    } else {
      return trimmed
    }
  }
  if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
    const hasMealKeys =
      Object.prototype.hasOwnProperty.call(parsed, 'breakfast') ||
      Object.prototype.hasOwnProperty.call(parsed, 'lunch') ||
      Object.prototype.hasOwnProperty.call(parsed, 'dinner')
    if (hasMealKeys) {
      const b = Boolean(parsed.breakfast)
      const l = Boolean(parsed.lunch)
      const d = Boolean(parsed.dinner)
      if (b && l && d) return '含早、午、晚餐'
      if (!b && !l && !d) return '餐饮自理'
      const parts = []
      if (b) parts.push('早餐')
      if (l) parts.push('午餐')
      if (d) parts.push('晚餐')
      return `含${parts.join('、')}`
    }
  }
  return typeof raw === 'string' ? raw.trim() : ''
}

/**
 * 为纯数字或区间人数补充团型后缀。
 * @param {*} raw 团型或人数。
 * @param {string} [suffix] 团型后缀。
 * @returns {string} 缺失时显示默认人数区间。
 */
export function formatGroupSize(raw, suffix = '人精品团') {
  const text = String(raw ?? '').trim()
  if (!text) return `2-12${suffix}`
  if (/[人团]/.test(text)) return text
  return `${text}${suffix}`
}

/**
 * 根据成人价估算儿童参考价，保留到分。
 * @param {number|string} price 成人价。
 * @returns {number} 无有效成人价时以零计算。
 */
export function calcChildPrice(price) {
  const p = Number(price) || 0
  return Math.round(p * 50) / 100
}

/**
 * 统一每日行程的天数、标题、正文和餐宿字段。
 * @param {*} raw 行程数组或文本。
 * @returns {Array<object>} 无行程时返回空数组，不可解析的文本按行组织。
 */
export function normalizeItinerary(raw) {
  if (!raw) return []
  let list = raw
  if (typeof raw === 'string') {
    try {
      list = JSON.parse(raw)
    } catch {
      return parseStringList(raw).map((line, idx) => ({
        dayNumber: idx + 1,
        day: `第 ${idx + 1} 天`,
        title: `第 ${idx + 1} 天行程`,
        content: line
      }))
    }
  }
  if (!Array.isArray(list)) return []
  return list.map((item, idx) => {
    if (typeof item === 'string') {
      return {
        dayNumber: idx + 1,
        day: `第 ${idx + 1} 天`,
        title: `第 ${idx + 1} 天行程`,
        content: item
      }
    }
    const dayNumber = Number(item.dayNumber ?? item.day_number ?? item.dayIndex ?? idx + 1) || idx + 1
    const rawDay = item.day || `第 ${dayNumber} 天`
    return {
      dayNumber,
      day: typeof rawDay === 'number' ? `第 ${rawDay} 天` : String(rawDay),
      title: item.title || item.heading || item.route || (typeof rawDay === 'string' ? rawDay : `第 ${dayNumber} 天`),
      content: item.content || item.description || item.details || item.activities || '',
      meals: formatMeals(item.meals ?? item.meal),
      accommodation: item.accommodation || item.hotel || ''
    }
  })
}

/**
 * 从结构化字段或行程时长文字中提取天数。
 * @param {object} tour 原始线路。
 * @returns {number} 解析不到天数时为零。
 */
export function extractDays(tour) {
  const numeric = Number(tour?.days ?? tour?.durationDays ?? tour?.duration_days)
  if (Number.isFinite(numeric) && numeric > 0) return numeric
  const match = String(tour?.duration || '').match(/\d+/)
  return match ? Number(match[0]) : 0
}

/**
 * 统一新旧目的地字段，生成卡片和详情使用的数据。
 * @param {object} [d] 原始目的地。
 * @returns {object} 图片、档期和标题缺失时使用基础展示值。
 */
export function normalizeDestination(d = {}) {
  return {
    ...d,
    id: d.id,
    name: d.name || d.title || '精选目的地',
    location: d.location || d.region || d.province || d.country || '',
    description: d.description || d.summary || d.intro || '',
    image: resolveImageUrl(d.image || d.coverImage || d.cover_image || d.imageUrl),
    price: Number(d.price ?? d.minPrice ?? d.startingPrice ?? 0) || 0,
    rating: Number(d.rating ?? d.score ?? 4.8) || 4.8,
    bestTime: d.bestTime || d.best_time || d.bestSeason || '四季皆宜',
    duration: d.duration || d.suggestedDays || '3-5天',
    tags: normalizeTags(d.tags),
    recommendReason: d.recommendReason ?? d.recommend_reason ?? d.reasonText,
    reasonTone: d.reasonTone ?? d.reason_tone,
    matchTags: normalizeTags(d.matchTags ?? d.match_tags),
    highlights: parseStringList(d.highlights)
  }
}

/**
 * 兼容当前和旧版统计字段，保留预订量是否有来源，供比较表区分零值与未知。
 * @param {object} [tour] 原始线路。
 * @returns {{bookingCount:number,viewCount:number,reviewCount:number,hasBookings:boolean}} 缺失的计数按零处理。
 */
export function resolveTourCounts(tour = {}) {
  const bookings = tour.bookingCount ?? tour.booking_count ?? tour.sales ?? tour.salesCount ?? tour.sales_count ?? tour.soldCount
  return {
    bookingCount: Number(bookings) || 0,
    viewCount: Number(tour.viewCount ?? tour.view_count ?? tour.views ?? tour.viewsCount) || 0,
    reviewCount: Number(tour.reviewCount ?? tour.review_count ?? tour.reviewsCount ?? tour.commentsCount) || 0,
    hasBookings: tour.hasBookings ?? (bookings != null)
  }
}

/**
 * 统一线路简介、价格、统计、推荐和行程字段。
 * @param {object} [t] 原始线路。
 * @returns {object} 兼容旧接口，缺失的儿童价用成人参考价估算。
 */
export function normalizeTour(t = {}) {
  const days = extractDays(t)
  const price = Number(t.price ?? t.adultPrice ?? t.minPrice ?? 0) || 0
  const { bookingCount, viewCount, reviewCount, hasBookings } = resolveTourCounts(t)
  const childPrice = t.childPrice ?? t.child_price
  return {
    ...t,
    id: t.id,
    destinationId: t.destinationId ?? t.destination_id ?? null,
    title: t.title || t.name || '精选旅游线路',
    description: t.description || t.summary || t.subtitle || '',
    image: resolveImageUrl(t.image || t.coverImage || t.cover_image || t.imageUrl),
    price,
    childPrice: childPrice == null || !Number.isFinite(Number(childPrice)) ? calcChildPrice(price) : Number(childPrice),
    originalPrice: Number(t.originalPrice ?? t.original_price) || 0,
    days,
    duration: t.duration || (days ? `${days}天${t.nights ?? t.durationNights ?? Math.max(days - 1, 0)}晚` : '多日游'),
    groupSize: t.groupSize ?? t.group_size ?? t.maxGroupSize ?? '2-12',
    rating: Number(t.rating ?? t.score ?? 4.9) || 4.9,
    sales: bookingCount,
    bookingCount,
    viewCount,
    reviewCount,
    hasBookings,
    recommendReason: t.recommendReason ?? t.recommend_reason ?? t.reasonText,
    reasonTone: t.reasonTone ?? t.reason_tone,
    matchTags: normalizeTags(t.matchTags ?? t.match_tags),
    tags: normalizeTags(t.tags),
    highlights: parseStringList(t.highlights),
    includes: parseStringList(t.includes ?? t.costIncludes ?? t.cost_includes ?? t.priceIncludes),
    excludes: parseStringList(t.excludes ?? t.costExcludes ?? t.cost_excludes ?? t.priceExcludes),
    itinerary: normalizeItinerary(t.itinerary ?? t.itineraries ?? t.schedule)
  }
}

/**
 * 将订单状态数字和旧接口状态名称映射到统一编号。
 * @param {number|string} status 原始状态。
 * @returns {number} 无法识别时按待支付处理。
 */
export function normalizeOrderStatus(status) {
  if (typeof status === 'number') return status
  const s = String(status || '').toUpperCase()
  const map = {
    PENDING: 0,
    UNPAID: 0,
    WAIT_PAY: 0,
    PAID: 1,
    CONFIRMED: 2,
    COMPLETED: 3,
    FINISHED: 3,
    CANCELLED: 4,
    CANCELED: 4,
    REFUNDED: 5
  }
  if (Object.prototype.hasOwnProperty.call(map, s)) return map[s]
  const n = Number(status)
  return Number.isFinite(n) ? n : 0
}

/**
 * 统一订单标题、金额、联系人与状态等字段。
 * @param {object} [o] 原始订单。
 * @returns {object} 兼容下划线和驼峰命名，缺字段时填基础展示值。
 */
export function normalizeOrder(o = {}) {
  return {
    ...o,
    id: o.id,
    orderNo: o.orderNo || o.order_no || `#${o.id || ''}`,
    tourId: o.tourId ?? o.tour_id ?? null,
    tourTitle: o.tourTitle || o.tour_title || o.tourName || o.productTitle || '精选旅游线路',
    tourImage: resolveImageUrl(o.tourImage || o.tour_image || o.image || o.coverImage),
    departureDate: o.departureDate || o.departure_date || '-',
    duration: o.duration || '',
    adultCount: Number(o.adultCount ?? o.adult_count ?? 1) || 1,
    childCount: Number(o.childCount ?? o.child_count ?? 0) || 0,
    contactName: o.contactName || o.contact_name || '',
    contactPhone: o.contactPhone || o.contact_phone || '',
    remark: o.remark || '',
    totalAmount: Number(o.totalAmount ?? o.total_amount ?? o.totalPrice ?? o.amount ?? 0) || 0,
    status: normalizeOrderStatus(o.status),
    createTime: o.createTime || o.create_time || o.createdAt || o.created_at || ''
  }
}

/**
 * 统一咨询单号、正文、状态及回复字段。
 * @param {object} [inq] 原始咨询。
 * @returns {object} 缺少回复时返回空文本，缺状态时为待处理。
 */
export function normalizeInquiry(inq = {}) {
  return {
    ...inq,
    id: inq.id,
    inquiryNo: inq.inquiryNo || inq.inquiry_no || `#${inq.id || ''}`,
    type: inq.type || 'other',
    name: inq.name || '',
    phone: inq.phone || '',
    destination: inq.destination || '',
    travelDate: inq.travelDate || inq.travel_date || '',
    peopleCount: inq.peopleCount ?? inq.people_count ?? 1,
    budget: inq.budget || '',
    content: inq.content || '',
    status: inq.status ?? 'pending',
    reply: inq.replyContent || inq.reply_content || inq.reply || '',
    replyContent: inq.replyContent || inq.reply_content || inq.reply || '',
    replyTime: inq.replyTime || inq.reply_time || inq.repliedAt || '',
    createTime: inq.createTime || inq.create_time || inq.createdAt || inq.created_at || ''
  }
}

/**
 * 按中文格式展示日期与时间。
 * @param {string|number|Date} value 原始日期。
 * @returns {string} 空值显示短横线，无法解析时保留原文。
 */
export function formatDateTime(value) {
  if (!value) return '-'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return String(value)
  return d.toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  })
}
