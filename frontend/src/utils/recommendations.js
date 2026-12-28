import { extractListAndTotal } from './normalize.js'

/**
 * 将推荐与筛选参数格式化为查询对象，过滤空值并把多值数组转为逗号分隔文本。
 * @param {object} [params] 原始查询参数。
 * @returns {object} 可直接传给请求客户端的参数对象。
 */
export function serializeTravelParams(params = {}) {
  return Object.fromEntries(Object.entries(params)
    .filter(([, value]) => value != null && value !== '' && (!Array.isArray(value) || value.length))
    .map(([key, value]) => [key, Array.isArray(value) ? value.join(',') : value]))
}

/**
 * 提取推荐眉批，兼容推荐条目对象与旧版纯文本字段。
 * @param {object|string} [reason] 推荐理由。
 * @param {string} [tone] 外层语气字段。
 * @returns {{text:string,tone:string}} 文案缺失时返回空文本。
 */
export function recommendationReason(reason, tone) {
  const raw = typeof reason === 'string' ? reason : reason?.reasonText ?? reason?.text
  return {
    text: typeof raw === 'string' ? raw.trim().replace(/\s+/g, ' ') : '',
    tone: (reason?.reasonTone ?? reason?.tone ?? tone) === 'accent' ? 'accent' : 'primary'
  }
}

/**
 * 将推荐结果整理为画册卡片，保留服务端提供的副标题和真实空列表。
 * @param {object|Array} data 推荐接口的响应。
 * @param {Function} normalize 线路或目的地标准化函数。
 * @returns {{items:Array,subtitle:string,isPersonalized:boolean}} 响应无列表结构时抛出异常，交给页面降级。
 */
export function normalizeRecommendations(data, normalize) {
  const payload = data?.recommendations ?? data?.tours ?? data?.destinations ?? data
  const isList = [payload, payload?.items, payload?.records, payload?.list, payload?.content, payload?.rows, payload?.data].some(Array.isArray)
  if (!isList) throw new TypeError('无法读取推荐列表')
  const { list } = extractListAndTotal(payload)
  return {
    items: list.map(item => {
      const target = item?.tour ?? item?.destination ?? item?.target
      return normalize({
        ...item,
        ...target,
        recommendReason: item?.recommendReason ?? item?.reason ?? item?.reasonText ?? target?.recommendReason,
        reasonTone: item?.reasonTone ?? target?.reasonTone,
        matchTags: item?.matchTags ?? target?.matchTags
      })
    }).filter(item => item.id != null),
    subtitle: typeof data?.subtitle === 'string' ? data.subtitle.trim() : '',
    isPersonalized: data?.isPersonalized === true || data?.personalized === true
  }
}


/**
 * 让同一组推荐卡片展示互不重复的副标题（推荐理由），优先沿用主理由，重复时回退到备用理由。
 * @param {Array} items 已标准化的推荐卡片。
 * @param {string} [subtitle] 区块副标题，与卡片副标题完全相同时跳过。
 * @returns {Array} 返回副本，recommendReason 为去重后的文案（无可用文案时为空字符串）。
 */
export function dedupeRecommendationReasons(items = [], subtitle = '') {
  const used = new Set()
  const blocked = new Set()
  const sectionSubtitle = typeof subtitle === 'string' ? subtitle.trim() : ''
  if (sectionSubtitle) blocked.add(sectionSubtitle)
  return (Array.isArray(items) ? items : []).map(item => {
    const candidates = [item?.recommendReason, ...(Array.isArray(item?.reasons) ? item.reasons : [])]
      .map(value => (typeof value === 'string' ? value.trim() : ''))
      .filter(Boolean)
    const picked = candidates.find(text => !used.has(text) && !blocked.has(text)) || ''
    if (picked) used.add(picked)
    return { ...item, recommendReason: picked }
  })
}
