import { calcChildPrice, formatMeals as formatItineraryMeals } from './normalize.js'
import { inquiryTypes } from './inquiry.js'

export function unwrapCardPayload(rawCard) {
  if (!rawCard || typeof rawCard !== 'object') return {}
  const inner =
    (rawCard.payload && typeof rawCard.payload === 'object' ? rawCard.payload : null) ||
    (rawCard.data && typeof rawCard.data === 'object' ? rawCard.data : null)

  if (inner) {
    if (Array.isArray(inner)) {
      return {
        ...(rawCard.title ? { title: rawCard.title } : {}),
        items: inner,
        tours: inner
      }
    }
    return {
      ...(rawCard.title && !inner.title ? { title: rawCard.title } : {}),
      ...inner
    }
  }
  return rawCard
}

export function normalizeAiCard(rawCard) {
  if (!rawCard || typeof rawCard !== 'object') return null
  const type = rawCard.type || rawCard.cardType || ''
  const payload = unwrapCardPayload(rawCard)

  if (type === 'custom_itinerary') {
    return {
      type,
      payload: {
        ...payload,
        title: cardText(payload.title) || '定制行程',
        days: payload.days ?? payload.durationDays,
        peopleCount: payload.peopleCount ?? payload.travelers,
        totalBudget: payload.totalBudget ?? payload.budget,
        budgetBreakdown: normalizeBudget(payload.budgetBreakdown),
        dailyPlan: normalizeDays(payload.dailyPlan)
      },
      inquiryDraft: null
    }
  }

  if (type === 'packing_checklist') {
    const id = cardText(rawCard.id ?? rawCard.cardId ?? payload.id ?? payload.cardId)
    const groups = normalizePackingGroups(payload.categories ?? payload.groups ?? payload.items)
    return {
      type,
      id,
      payload: { ...payload, groups },
      checkedItems: readPackingChecks(id)
    }
  }

  if (type === 'order_draft') {
    const unitPrice = Number(payload.adultPrice ?? payload.adult_price ?? payload.unitPrice ?? payload.price ?? 0) || 0
    const childPrice = Number(payload.childPrice ?? payload.child_price) || (unitPrice > 0 ? calcChildPrice(unitPrice) : 0)
    const initialAdultCount = Number(payload.adultCount ?? payload.adult_count ?? 1) || 1
    const initialChildCount = Number(payload.childCount ?? payload.child_count ?? 0) || 0
    return {
      type,
      payload,
      confirmed: false,
      submitting: false,
      error: '',
      unitPrice,
      childPrice,
      initialAdultCount,
      initialChildCount,
      form: {
        tourId: payload.tourId ?? payload.tour_id ?? null,
        tourTitle: payload.tourTitle || payload.tour_title || payload.title || '精选旅游线路',
        departureDate: payload.departureDate || payload.departure_date || '',
        adultCount: initialAdultCount,
        childCount: initialChildCount,
        contactName: payload.contactName || payload.contact_name || '',
        contactPhone: payload.contactPhone || payload.contact_phone || '',
        remark: payload.remark || ''
      }
    }
  }

  if (type === 'inquiry_draft') {
    const rawType = payload.inquiryType || payload.type
    const validType = Object.prototype.hasOwnProperty.call(inquiryTypes, rawType) ? rawType : 'custom'
    return {
      type,
      payload,
      confirmed: false,
      submitting: false,
      error: '',
      form: {
        destination: payload.destination || payload.tourTitle || '',
        type: validType,
        name: payload.name || payload.contactName || '',
        phone: payload.phone || payload.contactPhone || '',
        travelDate: payload.travelDate || '',
        peopleCount: Number(payload.peopleCount ?? 2) || 2,
        budget: payload.budget || '',
        content: payload.content || payload.message || ''
      }
    }
  }

  return { type, payload }
}

export function computeOrderDraftTotal(card) {
  if (!card || !card.form) return 0
  const adults = Math.max(1, Number(card.form.adultCount) || 1)
  const children = Math.max(0, Number(card.form.childCount) || 0)
  const serverTotal = Number(card.payload?.totalAmount ?? card.payload?.totalPrice ?? 0) || 0
  const unchanged = adults === card.initialAdultCount && children === card.initialChildCount
  if (unchanged && serverTotal > 0) {
    return Number(serverTotal.toFixed(2))
  }
  if (card.unitPrice > 0) {
    return Number((adults * card.unitPrice + children * card.childPrice).toFixed(2))
  }
  return serverTotal
}

function cardText(value) {
  if (typeof value === 'string') return value.trim()
  if (typeof value === 'number' && Number.isFinite(value)) return String(value)
  return ''
}

function activityText(value) {
  if (Array.isArray(value)) return value.map(activityText).filter(Boolean).join('、')
  const text = cardText(value)
  if (!text.startsWith('{') || !/\b(?:breakfast|lunch|dinner)\b/i.test(text)) return text
  try {
    const meals = JSON.parse(text)
    const options = ['breakfast', 'lunch', 'dinner'].filter(key => Object.hasOwn(meals, key))
    return options.length && options.every(key => typeof meals[key] === 'boolean') ? formatItineraryMeals(meals) : ''
  } catch {
    return ''
  }
}

function normalizeBudget(value) {
  if (Array.isArray(value)) {
    return value.map(item => ({
      label: cardText(item?.label ?? item?.category ?? item?.name),
      amount: cardText(item?.amount ?? item?.cost ?? item?.value)
    })).filter(item => item.label && item.amount)
  }
  if (value && typeof value === 'object') {
    const labels = { transport: '交通', accommodation: '住宿', lodging: '住宿', meals: '餐饮', food: '餐饮', tickets: '门票', other: '其他' }
    return Object.entries(value).map(([key, amount]) => ({
      label: Object.hasOwn(labels, key) ? labels[key] : key,
      amount: cardText(amount?.amount ?? amount?.cost ?? amount)
    })).filter(item => item.label && item.amount)
  }
  return []
}

function normalizeDays(days) {
  if (!Array.isArray(days)) return []
  return days.filter(day => day && typeof day === 'object').map((day, index) => ({
    day: cardText(day.day ?? day.dayNumber) || String(index + 1),
    title: cardText(day.title ?? day.route),
    activities: [
      ['早上', day.morning],
      ['中午', day.noon ?? day.midday ?? day.lunch],
      ['下午', day.afternoon],
      ['晚上', day.evening ?? day.night],
      ['住宿', day.accommodation ?? day.lodging ?? day.hotel],
      ['提示', day.tip]
    ].map(([label, value]) => ({ label, text: activityText(value) })).filter(activity => activity.text)
  }))
}

export function formatItineraryBudget(amount) {
  const text = cardText(amount)
  return /^\d+(?:\.\d+)?$/.test(text) ? `¥${text}` : text
}

export function itineraryToText({ title, days, peopleCount, totalBudget, budgetBreakdown, dailyPlan }) {
  const overview = [
    days && `${days} 天`,
    peopleCount && `${peopleCount} 人`,
    totalBudget != null && `总预算：${formatItineraryBudget(totalBudget)}`
  ].filter(Boolean).join(' / ')
  const budget = budgetBreakdown.map(item => `${item.label}：${formatItineraryBudget(item.amount)}`)
  const plan = dailyPlan.map(day => [
    `第 ${day.day} 天${day.title ? ` · ${day.title}` : ''}`,
    ...day.activities.map(activity => `${activity.label}：${activity.text}`)
  ].join('\n'))
  return [[title, overview].filter(Boolean).join('\n'), budget.join('\n'), ...plan].filter(Boolean).join('\n\n')
}

function normalizePackingGroups(value) {
  let groups = value
  if (Array.isArray(value) && !value.some(group => Array.isArray(group?.items))) {
    const categories = new Map()
    for (const item of value) {
      const category = cardText(item?.category) || '随身物品'
      if (!categories.has(category)) categories.set(category, [])
      categories.get(category).push(item)
    }
    groups = [...categories].map(([name, items]) => ({ name, items }))
  } else if (!Array.isArray(value)) {
    groups = Object.entries(value || {}).map(([name, items]) => ({ name, items }))
  }
  const occurrences = new Map()
  return groups.map(group => {
    const label = cardText(group?.category ?? group?.label ?? group?.name ?? group?.title) || '随身物品'
    const items = Array.isArray(group?.items) ? group.items : []
    return {
      label,
      items: items.map(item => {
        const text = cardText(item?.label ?? item?.name ?? item?.text ?? item?.title ?? item)
        if (!text) return null
        const identity = JSON.stringify([group?.id ?? label, item?.id ?? text])
        const occurrence = occurrences.get(identity) || 0
        occurrences.set(identity, occurrence + 1)
        return { text, key: `${identity}:${occurrence}` }
      }).filter(Boolean)
    }
  }).filter(group => group.items.length)
}

function packingStorageKey(id) {
  return `gobeyond:ai:packing:${id}`
}

function readPackingChecks(id) {
  if (!id) return []
  try {
    const saved = JSON.parse(localStorage.getItem(packingStorageKey(id)))
    return Array.isArray(saved) ? saved.filter(key => typeof key === 'string') : []
  } catch {
    return []
  }
}

export function savePackingChecks({ id, checkedItems }) {
  if (!id) return
  try {
    localStorage.setItem(packingStorageKey(id), JSON.stringify(checkedItems))
  } catch {
    // The current checklist still works when storage is unavailable.
  }
}
