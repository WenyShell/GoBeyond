/**
 * 基于线路当前价格生成近 6 个月季节价格与人气走势，并标出性价比低谷与旺季高点
 */
export function buildTourPriceTrend(basePrice, rating = 4.8, nowDate = new Date()) {
  const price = Math.max(200, Number(basePrice) || 2999)
  const basePop = Math.min(96, Math.max(68, Math.round(Number(rating || 4.8) * 18)))

  // 季节系数（围绕当前基准价合理浮动，形成低谷与旺季波峰）
  const priceMultipliers = [0.92, 0.88, 0.96, 1.04, 1.12, 1.0]
  const popOffsets = [-10, -14, -2, 6, 12, 4]

  const labels = []
  const prices = []
  const popularity = []

  const curYear = nowDate.getFullYear()
  const curMonth = nowDate.getMonth() // 0-11

  for (let i = 5; i >= 0; i--) {
    const d = new Date(curYear, curMonth - i, 1)
    const idx = 5 - i
    labels.push(`${d.getMonth() + 1}月`)
    prices.push(Math.round(price * priceMultipliers[idx]))
    popularity.push(Math.min(99, Math.max(45, basePop + popOffsets[idx])))
  }

  let lowIdx = 0
  let highIdx = 0
  prices.forEach((p, idx) => {
    if (p < prices[lowIdx]) lowIdx = idx
    if (p > prices[highIdx]) highIdx = idx
  })

  return {
    labels,
    prices,
    popularity,
    lowIdx,
    highIdx,
    lowLabel: `${labels[lowIdx]} ¥${prices[lowIdx]}`,
    highLabel: `${labels[highIdx]} ¥${prices[highIdx]}`
  }
}

/**
 * 基于真实用户订单列表动态聚合近 6 个月消费金额与订单数量
 */
export function aggregateUserOrderTrend(orders = [], nowDate = new Date()) {
  const curYear = nowDate.getFullYear()
  const curMonth = nowDate.getMonth()

  const buckets = []
  const bucketMap = new Map()

  for (let i = 5; i >= 0; i--) {
    const d = new Date(curYear, curMonth - i, 1)
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
    const bucket = {
      key,
      label: `${d.getMonth() + 1}月`,
      spend: 0,
      count: 0
    }
    buckets.push(bucket)
    bucketMap.set(key, bucket)
  }

  let totalSpend = 0
  let totalCount = 0

  for (const order of Array.isArray(orders) ? orders : []) {
    if (!order) continue
    totalCount += 1
    const status = Number(order.status)
    const amount = Number(order.totalAmount ?? order.total_amount ?? order.totalPrice ?? order.amount ?? 0) || 0
    // 已取消(4)或已退款(5)不计入有效消费额
    const isEffectiveSpend = status !== 4 && status !== 5
    if (isEffectiveSpend) {
      totalSpend = Number((totalSpend + amount).toFixed(2))
    }

    const rawTime = order.createTime || order.create_time || order.createdAt || order.departureDate
    if (!rawTime) continue
    const parsed = new Date(rawTime)
    if (Number.isNaN(parsed.getTime())) continue
    const key = `${parsed.getFullYear()}-${String(parsed.getMonth() + 1).padStart(2, '0')}`
    const target = bucketMap.get(key)
    if (target) {
      target.count += 1
      if (isEffectiveSpend) {
        target.spend = Number((target.spend + amount).toFixed(2))
      }
    }
  }

  return {
    labels: buckets.map(b => b.label),
    spendSeries: buckets.map(b => b.spend),
    countSeries: buckets.map(b => b.count),
    totalSpend,
    totalCount,
    hasOrders: totalCount > 0
  }
}
