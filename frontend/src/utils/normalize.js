import { resolveImageUrl } from './media.js'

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
        // Fall through to text split
      }
    }
    return trimmed
      .split(/\r?\n|[；;]+/)
      .map(item => item.replace(/^[-•*·\d.、\s]+/, '').trim())
      .filter(Boolean)
  }
  return []
}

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

export function formatGroupSize(raw, suffix = '人精品团') {
  const text = String(raw ?? '').trim()
  if (!text) return `2-12${suffix}`
  if (/[人团]/.test(text)) return text
  return `${text}${suffix}`
}

export function calcChildPrice(price) {
  const p = Number(price) || 0
  return Math.round(p * 50) / 100
}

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

export function extractDays(tour) {
  const numeric = Number(tour?.days ?? tour?.durationDays ?? tour?.duration_days)
  if (Number.isFinite(numeric) && numeric > 0) return numeric
  const match = String(tour?.duration || '').match(/\d+/)
  return match ? Number(match[0]) : 0
}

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
    highlights: parseStringList(d.highlights)
  }
}

export function normalizeTour(t = {}) {
  const days = extractDays(t)
  const price = Number(t.price ?? t.adultPrice ?? t.minPrice ?? 0) || 0
  return {
    ...t,
    id: t.id,
    destinationId: t.destinationId ?? t.destination_id ?? null,
    title: t.title || t.name || '精选旅游线路',
    description: t.description || t.summary || t.subtitle || '',
    image: resolveImageUrl(t.image || t.coverImage || t.cover_image || t.imageUrl),
    price,
    childPrice: Number(t.childPrice ?? t.child_price) || calcChildPrice(price),
    originalPrice: Number(t.originalPrice ?? t.original_price) || 0,
    days,
    duration: t.duration || (days ? `${days}天${Math.max(days - 1, 1)}晚` : '多日游'),
    groupSize: t.groupSize ?? t.group_size ?? t.maxGroupSize ?? '2-12',
    rating: Number(t.rating ?? t.score ?? 4.9) || 4.9,
    sales: Number(t.sales ?? t.salesCount ?? t.sales_count ?? t.soldCount ?? 0) || 0,
    tags: normalizeTags(t.tags),
    highlights: parseStringList(t.highlights),
    includes: parseStringList(t.includes ?? t.costIncludes ?? t.cost_includes ?? t.priceIncludes),
    excludes: parseStringList(t.excludes ?? t.costExcludes ?? t.cost_excludes ?? t.priceExcludes),
    itinerary: normalizeItinerary(t.itinerary ?? t.itineraries ?? t.schedule)
  }
}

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
